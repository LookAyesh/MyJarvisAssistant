package com.myjarvis.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.myjarvis.assistant.core.VisualizerStyle
import com.myjarvis.assistant.ui.theme.LocalJarvisExtras
import com.myjarvis.assistant.ui.theme.MotionSpecs
import com.myjarvis.assistant.voice.VoiceSessionState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * GPU-friendly 60/120 fps Canvas voice visualizer reacting to smoothed RMS amplitude.
 * Respects user visualizer style, glow intensity, size scale, and Reduce Motion.
 */
@Composable
fun VoiceVisualizer(
    state: VoiceSessionState,
    rmsLevel: Float,
    style: VisualizerStyle,
    glowIntensity: Float,
    sizeScale: Float,
    modifier: Modifier = Modifier
) {
    val extras = LocalJarvisExtras.current
    val basePrimary = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error

    val targetColor = when (state) {
        VoiceSessionState.IDLE -> basePrimary.copy(alpha = 0.72f)
        VoiceSessionState.CONNECTING -> Color(0xFFA78BFA)
        VoiceSessionState.LISTENING -> basePrimary
        VoiceSessionState.THINKING -> Color(0xFFFBBF24)
        VoiceSessionState.SPEAKING -> Color(0xFF34D399)
        VoiceSessionState.ERROR -> errorColor
    }

    val coreColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = MotionSpecs.snappySpring(),
        label = "visualizerColor"
    )

    val scale by animateFloatAsState(
        targetValue = sizeScale.coerceIn(0.6f, 1.4f),
        animationSpec = MotionSpecs.mediumSpring(),
        label = "visualizerScale"
    )

    var phase by remember { mutableFloatStateOf(0f) }
    var smoothedRms by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(extras.reduceMotion, state) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val speed = when (state) {
                        VoiceSessionState.IDLE -> 0.8f
                        VoiceSessionState.CONNECTING -> 2.4f
                        VoiceSessionState.LISTENING -> 2.0f
                        VoiceSessionState.THINKING -> 3.6f
                        VoiceSessionState.SPEAKING -> 3.1f
                        VoiceSessionState.ERROR -> 1.1f
                    }
                    if (!extras.reduceMotion) {
                        phase += dt * speed
                    }
                    val targetRms = when (state) {
                        VoiceSessionState.IDLE -> if (extras.reduceMotion) 0f else 0.06f
                        VoiceSessionState.CONNECTING -> 0.24f
                        VoiceSessionState.THINKING -> 0.34f
                        VoiceSessionState.ERROR -> 0.08f
                        VoiceSessionState.LISTENING, VoiceSessionState.SPEAKING -> rmsLevel.coerceIn(0f, 1f)
                    }
                    val lerpFactor = if (extras.reduceMotion) 0.25f else (dt * 11f).coerceIn(0.05f, 0.4f)
                    smoothedRms += (targetRms - smoothedRms) * lerpFactor
                }
                lastNanos = frameNanos
            }
        }
    }

    val canvasSize = 230.dp
    Canvas(
        modifier = modifier
            .size(canvasSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        val level = smoothedRms
        val glow = glowIntensity.coerceIn(0f, 1f)
        when (style) {
            VisualizerStyle.ORB -> drawOrb(coreColor, level, phase, glow, extras.reduceMotion)
            VisualizerStyle.WAVEFORM -> drawWaveform(coreColor, level, phase, glow)
            VisualizerStyle.RINGS -> drawRings(coreColor, level, phase, glow)
            VisualizerStyle.DOT -> drawMinimalDot(coreColor, level, phase, glow)
        }
    }
}

private fun DrawScope.drawOrb(
    color: Color,
    level: Float,
    phase: Float,
    glow: Float,
    reduceMotion: Boolean
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val minDim = size.minDimension
    val baseRadius = minDim * (0.24f + level * 0.09f)

    // Outer soft radial glow
    if (glow > 0.02f) {
        val glowRadius = minDim * (0.40f + level * 0.14f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.45f * glow), Color.Transparent),
                center = Offset(cx, cy),
                radius = glowRadius
            ),
            radius = glowRadius,
            center = Offset(cx, cy)
        )
    }

    // Organic harmonic contour
    val path = Path()
    val steps = 72
    val wobbleAmp = if (reduceMotion) 0f else (minDim * (0.014f + level * 0.042f))
    for (i in 0..steps) {
        val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
        val wave = sin(theta * 3f + phase * 1.4f) * 0.55f + cos(theta * 5f - phase * 1.9f) * 0.45f
        val r = baseRadius + wave * wobbleAmp
        val x = cx + cos(theta) * r
        val y = cy + sin(theta) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()

    drawPath(
        path = path,
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.85f),
                color.copy(alpha = 0.92f),
                color.copy(alpha = 0.35f)
            ),
            center = Offset(cx - baseRadius * 0.18f, cy - baseRadius * 0.18f),
            radius = baseRadius * 1.35f
        )
    )
    drawPath(
        path = path,
        color = Color.White.copy(alpha = 0.28f),
        style = Stroke(width = 2.dp.toPx())
    )
}

private fun DrawScope.drawWaveform(
    color: Color,
    level: Float,
    phase: Float,
    glow: Float
) {
    val w = size.width
    val h = size.height
    val cy = h / 2f
    if (glow > 0.02f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.28f * glow), Color.Transparent),
                center = Offset(w / 2f, cy),
                radius = w * 0.44f
            ),
            radius = w * 0.44f,
            center = Offset(w / 2f, cy)
        )
    }

    val layers = listOf(
        Triple(1.0f, 0f, 1.0f),
        Triple(0.72f, 1.3f, 0.65f),
        Triple(0.48f, 2.5f, 0.4f)
    )
    val maxAmp = h * (0.09f + level * 0.28f)
    val samples = 64

    layers.forEach { (ampScale, phaseOffset, alpha) ->
        val path = Path()
        for (i in 0..samples) {
            val t = i.toFloat() / samples
            val x = t * w
            val envelope = sin(t * PI).toFloat()
            val y = cy + sin(t * 2.5f * 2f * PI.toFloat() + phase * 1.8f + phaseOffset) *
                maxAmp * ampScale * envelope
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color.copy(alpha = alpha),
            style = Stroke(width = (3.8f * alpha + 1.2f).dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawRings(
    color: Color,
    level: Float,
    phase: Float,
    glow: Float
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val minDim = size.minDimension

    if (glow > 0.02f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.30f * glow), Color.Transparent),
                center = Offset(cx, cy),
                radius = minDim * 0.46f
            ),
            radius = minDim * 0.46f,
            center = Offset(cx, cy)
        )
    }

    val ringCount = 4
    for (i in 0 until ringCount) {
        val progress = ((phase * 0.35f + i.toFloat() / ringCount) % 1f)
        val radius = minDim * (0.14f + progress * (0.28f + level * 0.12f))
        val alpha = (1f - progress) * (0.45f + level * 0.45f)
        drawCircle(
            color = color.copy(alpha = alpha.coerceIn(0f, 1f)),
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = (2.2f + (1f - progress) * 2.2f).dp.toPx())
        )
    }

    drawCircle(
        color = color,
        radius = minDim * (0.12f + level * 0.035f),
        center = Offset(cx, cy)
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.72f),
        radius = minDim * (0.048f + level * 0.015f),
        center = Offset(cx - minDim * 0.02f, cy - minDim * 0.02f)
    )
}

private fun DrawScope.drawMinimalDot(
    color: Color,
    level: Float,
    phase: Float,
    glow: Float
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val breathe = sin(phase * 1.3f) * 0.018f
    val radius = size.minDimension * (0.16f + level * 0.09f + breathe)
    if (glow > 0.02f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.36f * glow), Color.Transparent),
                center = Offset(cx, cy),
                radius = radius * 2.2f
            ),
            radius = radius * 2.2f,
            center = Offset(cx, cy)
        )
    }
    drawCircle(
        color = color,
        radius = radius,
        center = Offset(cx, cy)
    )
}
