package com.myjarvis.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.util.Base64
import android.view.Display
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SafeLogger
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * Manual-trigger and Live Eye screenshot helper.
 * Uses AccessibilityService.takeScreenshot() on API 30+, returning null gracefully on API 26-29.
 */
object ScreenshotHelper {
    private val executor = Executors.newSingleThreadExecutor()

    suspend fun captureDownscaledJpegBase64(
        service: AccessibilityService,
        maxLongEdgePx: Int = AppConstants.SCREENSHOT_MAX_LONG_EDGE_PX,
        jpegQuality: Int = AppConstants.SCREENSHOT_JPEG_QUALITY
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return null
        }
        return suspendCancellableCoroutine { cont ->
            try {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    executor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            val encoded = encodeScreenshot(screenshot, maxLongEdgePx, jpegQuality)
                            if (cont.isActive) cont.resume(encoded)
                        }

                        override fun onFailure(errorCode: Int) {
                            SafeLogger.w("Screenshot", "takeScreenshot failed code=$errorCode")
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            } catch (t: Throwable) {
                SafeLogger.w("Screenshot", "takeScreenshot threw ${t.javaClass.simpleName}")
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun encodeScreenshot(
        screenshot: AccessibilityService.ScreenshotResult,
        maxLongEdgePx: Int,
        jpegQuality: Int
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val hwBuffer = screenshot.hardwareBuffer
        var wrapped: Bitmap? = null
        var software: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            wrapped = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace) ?: return null
            software = wrapped.copy(Bitmap.Config.ARGB_8888, false) ?: return null
            val maxEdge = max(software.width, software.height)
            val targetBitmap = if (maxEdge > maxLongEdgePx) {
                val scale = maxLongEdgePx.toFloat() / maxEdge.toFloat()
                val newW = (software.width * scale).toInt().coerceAtLeast(1)
                val newH = (software.height * scale).toInt().coerceAtLeast(1)
                scaled = Bitmap.createScaledBitmap(software, newW, newH, true)
                scaled
            } else {
                software
            }
            val out = ByteArrayOutputStream()
            targetBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(30, 95), out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (t: Throwable) {
            SafeLogger.w("Screenshot", "Failed encoding screenshot: ${t.javaClass.simpleName}")
            null
        } finally {
            runCatching { scaled?.takeIf { it !== software }?.recycle() }
            runCatching { software?.recycle() }
            runCatching { wrapped?.recycle() }
            runCatching { hwBuffer.close() }
        }
    }
}
