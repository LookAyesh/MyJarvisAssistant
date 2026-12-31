package com.myjarvis.assistant.overlay

import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import com.myjarvis.assistant.core.PillEdgeSnap
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Velocity-aware damped spring physics for snapping the floating overlay pill smoothly
 * to the left or right screen edge without jittery recomposition loops.
 */
object PillPhysics {

    fun chooseTargetX(
        currentX: Int,
        velocityX: Float,
        pillWidth: Int,
        screenWidth: Int,
        edgeMarginPx: Int,
        snapPreference: PillEdgeSnap
    ): Int {
        val leftX = edgeMarginPx
        val rightX = max(edgeMarginPx, screenWidth - pillWidth - edgeMarginPx)
        return when (snapPreference) {
            PillEdgeSnap.LEFT -> leftX
            PillEdgeSnap.RIGHT -> rightX
            PillEdgeSnap.NEAREST -> {
                // Project ahead using fling velocity so brisk flicks cross the screen smoothly.
                val projectedCenter = currentX + pillWidth / 2f + velocityX * 0.14f
                if (projectedCenter < screenWidth / 2f) leftX else rightX
            }
        }
    }

    fun animateSpringTo(
        startX: Int,
        targetX: Int,
        initialVelocityPxPerSec: Float,
        reduceMotion: Boolean,
        onUpdate: (Int) -> Unit
    ): ValueAnimator {
        if (reduceMotion || startX == targetX) {
            onUpdate(targetX)
            return ValueAnimator.ofInt(targetX, targetX).apply { duration = 0L }
        }

        // Critically/slightly underdamped spring response sampled into a smooth ValueAnimator.
        val stiffness = 260f
        val dampingRatio = 0.76f
        val omega = sqrt(stiffness)
        val distance = (startX - targetX).toFloat()
        val durationMs = 460L

        return ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator(0.1f)
            addUpdateListener { anim ->
                val t = anim.currentPlayTime / 1000f
                val envelope = exp(-dampingRatio * omega * t)
                val omegaD = omega * sqrt(1f - dampingRatio * dampingRatio)
                val a = distance
                val b = (dampingRatio * omega * distance + initialVelocityPxPerSec) / omegaD
                val offset = envelope * (a * kotlin.math.cos(omegaD * t) + b * kotlin.math.sin(omegaD * t))
                val x = if (anim.animatedFraction >= 0.99f || abs(offset) < 0.75f) {
                    targetX
                } else {
                    (targetX + offset).toInt()
                }
                onUpdate(x)
            }
            start()
        }
    }
}
