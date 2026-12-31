package com.myjarvis.assistant.accessibility

import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import com.myjarvis.assistant.MainActivity
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SettingsRepository
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

/**
 * Executes model-requested screen tools safely with:
 * - Fail-closed privacy blocklist checks
 * - Per-session action counter limit (max 10 consecutive actions)
 * - Per-step timeout (5 seconds)
 * - Mandatory human confirmation gate for destructive / financial labels
 * - Structured JSON result reporting for verification
 */
class SafeToolExecutor(
    private val context: Context,
    private val bridge: AccessibilityBridge,
    private val confirmationGate: ConfirmationGate,
    private val settingsRepository: SettingsRepository,
    private val onManualSnapshot: (ScreenSnapshot) -> Unit = {}
) {
    private val consecutiveActions = AtomicInteger(0)

    fun resetActionBudget() {
        consecutiveActions.set(0)
    }

    suspend fun execute(name: String, args: JSONObject): JSONObject {
        val result = withTimeoutOrNull(AppConstants.TOOL_STEP_TIMEOUT_MS) {
            executeInternal(name, args)
        }
        return result ?: jsonResult(
            status = "error",
            reason = "Tool '$name' timed out after ${AppConstants.TOOL_STEP_TIMEOUT_MS}ms."
        )
    }

    private suspend fun executeInternal(name: String, args: JSONObject): JSONObject {
        if (!com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) {
            return jsonResult("blocked", "Screen control is disabled in VoiceLite mode.")
        }
        // read_screen does not mutate UI and resets budget only on user turn externally.
        if (name == "read_screen") {
            val service = bridge.getService()
                ?: return jsonResult("error", "Accessibility Service is not enabled.")
            val snapshot = service.captureManualSnapshot(includeScreenshot = true)
            if (snapshot.blockedReason != null) {
                return jsonResult("blocked", snapshot.blockedReason)
            }
            onManualSnapshot(snapshot)
            return jsonResult("ok", "Screen read successfully.")
                .put("app", snapshot.packageName)
                .put("element_count", snapshot.nodes.size)
                .put("has_screenshot", snapshot.screenshotJpegBase64 != null)
                .put("screen_text", snapshot.wrappedText)
        }

        if (name == "open_app") {
            if (!consumeActionSlot()) return budgetExceededResult()
            val appName = args.optString("name").trim()
            if (appName.isEmpty()) return jsonResult("error", "Missing app name.")
            return when (val res = IntentFallbacks.openAppByName(context, appName)) {
                is AppMatchResult.Matched -> jsonResult("ok", "Launched '${res.app.label}'.")
                    .put("package", res.app.packageName)
                is AppMatchResult.NotFoundOrAmbiguous -> {
                    val suggestionsArr = org.json.JSONArray()
                    res.suggestions.forEach { suggestionsArr.put(it) }
                    jsonResult("error", res.reason).put("suggestions", suggestionsArr)
                }
            }
        }

        val service = bridge.getService()
            ?: return jsonResult("error", "Accessibility Service is not enabled.")

        val activePkg = service.getActivePackageName()
        val blockedReason = PrivacyBlocklist.getBlockedReason(
            activePkg,
            settingsRepository.current.customBlockedPackages
        )
        if (blockedReason != null) {
            return jsonResult("blocked", blockedReason)
        }

        return when (name) {
            "go_back" -> {
                if (!consumeActionSlot()) return budgetExceededResult()
                val ok = service.performGlobalBack()
                jsonResult(if (ok) "ok" else "error", if (ok) "Navigated back." else "Back action failed.")
            }

            "go_home" -> {
                if (!consumeActionSlot()) return budgetExceededResult()
                val ok = service.performGlobalHome()
                jsonResult(if (ok) "ok" else "error", if (ok) "Returned to Home screen." else "Home action failed.")
            }

            "scroll" -> {
                if (!consumeActionSlot()) return budgetExceededResult()
                val direction = args.optString("direction", "down").lowercase()
                val metrics = context.resources.displayMetrics
                val ok = GestureExecutor.scroll(service, direction, metrics.widthPixels, metrics.heightPixels)
                jsonResult(if (ok) "ok" else "error", if (ok) "Scrolled $direction." else "Scroll $direction failed.")
            }

            "tap_node" -> {
                if (!consumeActionSlot()) return budgetExceededResult()
                val nodeId = args.optInt("id", -1)
                val meta = service.getCachedNodes().firstOrNull { it.id == nodeId }
                val ref = service.getCachedNodeInfo(nodeId)
                if (meta == null || ref == null) {
                    return jsonResult("error", "Node #$nodeId not found. Call read_screen first.")
                }
                val label = meta.label.ifBlank { meta.className.substringAfterLast('.') }
                if (confirmationGate.requiresConfirmation(label, "tap")) {
                    val kw = confirmationGate.matchedKeyword(label, "tap") ?: "sensitive"
                    return requestUserApproval(
                        actionName = "Tap '$label'",
                        targetLabel = label,
                        reason = "Matched guarded action keyword '$kw'. Human confirmation required."
                    ) {
                        val clicked = performClickOrFallback(ref, meta)
                        if (clicked) "Tapped '$label'." else "Failed to tap '$label'."
                    }
                }
                val clicked = performClickOrFallback(ref, meta)
                jsonResult(if (clicked) "ok" else "error", if (clicked) "Tapped node #$nodeId ($label)." else "Failed to tap node #$nodeId.")
            }

            "tap_coordinates" -> {
                if (!consumeActionSlot()) return budgetExceededResult()
                val x = args.optInt("x", -1)
                val y = args.optInt("y", -1)
                if (x < 0 || y < 0) return jsonResult("error", "Coordinates must be non-negative integers.")
                val matchedNode = service.findMatchingNodeAt(x, y)
                val label = matchedNode?.label?.ifBlank { "($x, $y)" } ?: "($x, $y)"
                if (matchedNode != null && confirmationGate.requiresConfirmation(label, "tap")) {
                    val kw = confirmationGate.matchedKeyword(label, "tap") ?: "sensitive"
                    return requestUserApproval(
                        actionName = "Tap at ($x, $y)",
                        targetLabel = label,
                        reason = "Target element matches guarded keyword '$kw'. Human confirmation required."
                    ) {
                        val cx = matchedNode.bounds.centerX()
                        val cy = matchedNode.bounds.centerY()
                        "Queued tap confirmation at ($cx, $cy) — please perform directly if needed."
                    }
                }
                val ok = GestureExecutor.tapCoordinates(service, x.toFloat(), y.toFloat())
                jsonResult(if (ok) "ok" else "error", if (ok) "Tapped ($x, $y)." else "Tap gesture at ($x, $y) failed.")
            }

            "type_text" -> {
                if (!consumeActionSlot()) return budgetExceededResult()
                val text = args.optString("text")
                if (text.isEmpty()) return jsonResult("error", "Text cannot be empty.")
                val nodeId = if (args.has("node_id")) args.optInt("node_id", -1) else -1
                val targetNode = if (nodeId > 0) {
                    service.getCachedNodeInfo(nodeId)
                } else {
                    service.findFocusedEditable()
                }
                if (targetNode == null) {
                    return jsonResult("error", "No editable non-password field found. Call read_screen first.")
                }
                if (targetNode.isPassword || SensitiveTextMasker.isPasswordInputType(targetNode.inputType)) {
                    return jsonResult("blocked", "Refused to type into a password or PIN field.")
                }
                val ok = GestureExecutor.setNodeText(targetNode, text)
                jsonResult(
                    if (ok) "ok" else "error",
                    if (ok) "Entered text using ACTION_SET_TEXT (clipboard untouched)." else "Could not set text on target field."
                )
            }

            else -> jsonResult("error", "Unknown tool '$name'.")
        }
    }

    private fun performClickOrFallback(node: AccessibilityNodeInfo, meta: ScreenNode): Boolean {
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        val parent = node.parent
        if (parent != null && parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        return false
    }

    private fun requestUserApproval(
        actionName: String,
        targetLabel: String,
        reason: String,
        action: () -> String
    ): JSONObject {
        confirmationGate.requestConfirmation(
            actionName = actionName,
            targetLabel = targetLabel,
            reason = reason,
            execute = action
        )
        // Bring companion Activity forward so user sees Cancel / Confirm dialog clearly.
        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("show_confirmation", true)
            }
            context.startActivity(intent)
        }
        return jsonResult("awaiting_confirmation", reason)
            .put("target", targetLabel)
    }

    private fun consumeActionSlot(): Boolean {
        val count = consecutiveActions.incrementAndGet()
        return count <= AppConstants.MAX_CONSECUTIVE_ACTIONS
    }

    private fun budgetExceededResult(): JSONObject {
        return jsonResult(
            "blocked",
            "Per-session limit of ${AppConstants.MAX_CONSECUTIVE_ACTIONS} consecutive actions reached. Wait for the user to confirm next step."
        )
    }

    private fun jsonResult(status: String, reason: String): JSONObject {
        val remaining = (AppConstants.MAX_CONSECUTIVE_ACTIONS - consecutiveActions.get()).coerceAtLeast(0)
        return JSONObject()
            .put("status", status)
            .put("reason", reason)
            .put("actions_remaining", remaining)
    }
}
