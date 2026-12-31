package com.myjarvis.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Low-level Accessibility gesture and action helper.
 * Prefers ACTION_SET_TEXT for typing so the user's clipboard is never overwritten.
 */
object GestureExecutor {

    suspend fun tapCoordinates(
        service: AccessibilityService,
        x: Float,
        y: Float
    ): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(service, gesture)
    }

    suspend fun scroll(
        service: AccessibilityService,
        direction: String,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        val cx = screenWidth * 0.5f
        val cy = screenHeight * 0.5f
        val dx = screenWidth * 0.34f
        val dy = screenHeight * 0.28f

        val (startX, startY, endX, endY) = when (direction.lowercase()) {
            "down" -> arrayOf(cx, cy + dy, cx, cy - dy)
            "up" -> arrayOf(cx, cy - dy, cx, cy + dy)
            "left" -> arrayOf(cx - dx, cy, cx + dx, cy)
            "right" -> arrayOf(cx + dx, cy, cx - dx, cy)
            else -> return false
        }

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 320L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(service, gesture)
    }

    fun setNodeText(node: AccessibilityNodeInfo, text: String): Boolean {
        if (node.isPassword || SensitiveTextMasker.isPasswordInputType(node.inputType)) {
            return false
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private suspend fun dispatchGesture(
        service: AccessibilityService,
        gesture: GestureDescription
    ): Boolean = suspendCancellableCoroutine { cont ->
        val started = service.dispatchGesture(
            gesture,
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            },
            null
        )
        if (!started && cont.isActive) {
            cont.resume(false)
        }
    }
}
