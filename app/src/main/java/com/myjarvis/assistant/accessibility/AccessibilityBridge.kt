package com.myjarvis.assistant.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Lightweight state bridge tracking whether JarvisAccessibilityService is connected
 * and which foreground package is active (for fail-closed privacy blocklist enforcement).
 */
class AccessibilityBridge {
    @Volatile
    private var serviceRef: WeakReference<JarvisAccessibilityService>? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _foregroundPackage = MutableStateFlow<String?>(null)
    val foregroundPackage: StateFlow<String?> = _foregroundPackage.asStateFlow()

    private val _isCurrentAppBlocked = MutableStateFlow(false)
    val isCurrentAppBlocked: StateFlow<Boolean> = _isCurrentAppBlocked.asStateFlow()

    fun attach(service: JarvisAccessibilityService) {
        serviceRef = WeakReference(service)
        _isConnected.value = true
    }

    fun detach(service: JarvisAccessibilityService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
            _isConnected.value = false
            _foregroundPackage.value = null
            _isCurrentAppBlocked.value = false
        }
    }

    fun getService(): JarvisAccessibilityService? = serviceRef?.get()

    fun updateForegroundPackage(packageName: String?, blocked: Boolean) {
        _foregroundPackage.value = packageName
        _isCurrentAppBlocked.value = blocked
    }
}
