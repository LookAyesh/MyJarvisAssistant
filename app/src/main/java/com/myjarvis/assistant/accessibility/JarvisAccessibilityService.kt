package com.myjarvis.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SafeLogger
import com.myjarvis.assistant.core.ServiceLocator

/**
 * Privacy-first AccessibilityService.
 * Does NOT continuously scrape screen text in the background.
 * Monitors foreground package changes solely to enforce the fail-closed banking/UPI/password blocklist.
 * Reuses cached pruned UI tree if < 1.5s old during fast-path taps to avoid redundant Binder IPC scans.
 */
class JarvisAccessibilityService : AccessibilityService() {

    @Volatile
    private var lastNodes: List<ScreenNode> = emptyList()

    @Volatile
    private var lastNodeRefs: Map<Int, AccessibilityNodeInfo> = emptyMap()

    @Volatile
    private var lastTreeTimestampMs: Long = 0L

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
        lastTreeTimestampMs = 0L
    }

    fun getCachedNodes(): List<ScreenNode> = lastNodes

    fun getCachedNodeInfo(nodeId: Int): AccessibilityNodeInfo? = lastNodeRefs[nodeId]

    /**
     * Reuses cached Accessibility tree if fresh (< 1.5s old) to keep FastVoiceRouter instant.
     */
    fun getFreshOrScannedNodes(maxAgeMs: Long = AppConstants.TREE_CACHE_TTL_MS): List<ScreenNode> {
        val activePkg = getActivePackageName()
        val customBlocked = ServiceLocator.settingsRepository.current.customBlockedPackages
        if (PrivacyBlocklist.isBlocked(activePkg, customBlocked)) {
            clearSnapshotCache()
            return emptyList()
        }
        val now = System.currentTimeMillis()
        if (lastNodes.isNotEmpty() && now - lastTreeTimestampMs < maxAgeMs) {
            return lastNodes
        }
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val pruned = ScreenTreePruner.prune(root, activePkg.orEmpty())
        lastNodes = pruned.nodes
        lastNodeRefs = pruned.nodeRefs
        lastTreeTimestampMs = now
        return pruned.nodes
    }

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
        lastTreeTimestampMs = System.currentTimeMillis()

        val jpegBase64 = if (includeScreenshot) {
            ScreenshotHelper.captureDownscaledJpegBase64(
                service = this,
                maxLongEdgePx = AppConstants.SCREENSHOT_MAX_LONG_EDGE_PX,
                jpegQuality = AppConstants.SCREENSHOT_JPEG_QUALITY
            )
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

    /**
     * Captures a compact frame (max 640px, 55% quality) strictly for user-enabled Live Eye mode.
     * Refuses capture whenever a blocklisted banking/UPI/password app is in the foreground.
     */
    suspend fun captureLiveEyeFrame(): String? {
        val activePkg = getActivePackageName()
        val customBlocked = ServiceLocator.settingsRepository.current.customBlockedPackages
        if (PrivacyBlocklist.isBlocked(activePkg, customBlocked)) {
            return null
        }
        return ScreenshotHelper.captureDownscaledJpegBase64(
            service = this,
            maxLongEdgePx = AppConstants.LIVE_EYE_MAX_EDGE_PX,
            jpegQuality = AppConstants.LIVE_EYE_JPEG_QUALITY
        )
    }

    /**
     * Used by 1-tap Banking Mode (Pause) so banking/UPI apps open cleanly without Accessibility active.
     */
    fun disableForBankingMode() {
        clearSnapshotCache()
        ServiceLocator.confirmationGate.clearAll()
        ServiceLocator.accessibilityBridge.detach(this)
        runCatching { disableSelf() }
    }

    fun clickNodeById(nodeId: Int): Boolean {
        val node = lastNodeRefs[nodeId] ?: return false
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        val parent = node.parent
        return parent != null && parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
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
