package com.myjarvis.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.myjarvis.assistant.core.SafeLogger
import com.myjarvis.assistant.core.ServiceLocator

/**
 * Privacy-first AccessibilityService.
 * Does NOT continuously scrape screen text in the background.
 * Only monitors foreground package changes to enforce the fail-closed banking/UPI/password blocklist,
 * and captures UI tree/screenshot strictly when explicitly triggered by the user.
 */
class JarvisAccessibilityService : AccessibilityService() {

    @Volatile
    private var lastNodes: List<ScreenNode> = emptyList()

    @Volatile
    private var lastNodeRefs: Map<Int, AccessibilityNodeInfo> = emptyMap()

    @Volatile
    private var lastPackageName: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        ServiceLocator.init(applicationContext)
        ServiceLocator.accessibilityBridge.attach(this)
        SafeLogger.i("A11y", "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrBlank() && pkg != lastPackageName) {
                lastPackageName = pkg
                val blocked = PrivacyBlocklist.isBlocked(
                    pkg,
                    ServiceLocator.settingsRepository.current.customBlockedPackages
                )
                ServiceLocator.accessibilityBridge.updateForegroundPackage(pkg, blocked)
                // Clear cached node handles whenever the user switches apps.
                clearSnapshotCache()
                if (blocked) {
                    ServiceLocator.confirmationGate.clearAll()
                }
            }
        }
    }

    override fun onInterrupt() {
        clearSnapshotCache()
    }

    override fun onDestroy() {
        clearSnapshotCache()
        ServiceLocator.accessibilityBridge.detach(this)
        super.onDestroy()
    }

    fun getActivePackageName(): String? {
        val rootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        return rootPkg?.takeIf { it.isNotBlank() } ?: lastPackageName
    }

    fun clearSnapshotCache() {
        lastNodes = emptyList()
        lastNodeRefs = emptyMap()
    }

    fun getCachedNodes(): List<ScreenNode> = lastNodes

    fun getCachedNodeInfo(nodeId: Int): AccessibilityNodeInfo? = lastNodeRefs[nodeId]

    suspend fun captureManualSnapshot(includeScreenshot: Boolean): ScreenSnapshot {
        val activePkg = getActivePackageName()
        val customBlocked = ServiceLocator.settingsRepository.current.customBlockedPackages
        val blockedReason = PrivacyBlocklist.getBlockedReason(activePkg, customBlocked)
        if (blockedReason != null) {
            clearSnapshotCache()
            return ScreenSnapshot(
                packageName = activePkg.orEmpty(),
                nodes = emptyList(),
                wrappedText = PromptInjectionGuard.wrap("Screen access refused: $blockedReason"),
                screenshotJpegBase64 = null,
                blockedReason = blockedReason
            )
        }

        val root = runCatching { rootInActiveWindow }.getOrNull()
        val pruned = ScreenTreePruner.prune(root, activePkg.orEmpty())
        lastNodes = pruned.nodes
        lastNodeRefs = pruned.nodeRefs

        val jpegBase64 = if (includeScreenshot) {
            ScreenshotHelper.captureDownscaledJpegBase64(this)
        } else {
            null
        }

        return ScreenSnapshot(
            packageName = activePkg.orEmpty(),
            nodes = pruned.nodes,
            wrappedText = pruned.wrappedText,
            screenshotJpegBase64 = jpegBase64,
            blockedReason = null
        )
    }

    fun performGlobalBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun performGlobalHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun findFocusedEditable(): AccessibilityNodeInfo? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && !focused.isPassword &&
            !SensitiveTextMasker.isPasswordInputType(focused.inputType)
        ) {
            return focused
        }
        return lastNodeRefs.values.firstOrNull {
            it.isEditable && it.isVisibleToUser && !it.isPassword &&
                !SensitiveTextMasker.isPasswordInputType(it.inputType)
        }
    }

    fun findMatchingNodeAt(x: Int, y: Int): ScreenNode? {
        return lastNodes
            .filter { it.bounds.contains(x, y) }
            .minByOrNull { it.bounds.width().toLong() * it.bounds.height().toLong() }
    }
}
