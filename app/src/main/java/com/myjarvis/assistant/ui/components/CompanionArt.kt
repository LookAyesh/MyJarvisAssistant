package com.myjarvis.assistant.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myjarvis.assistant.core.CompanionStyle
import com.myjarvis.assistant.ui.theme.LocalJarvisExtras
import com.myjarvis.assistant.ui.theme.MotionSpecs
import com.myjarvis.assistant.voice.VoiceSessionState
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 100% original calm, rock-steady 60/120 fps companion renderer.
 * Only the glowing halo ring and live RMS mouth/equalizer bar animate smoothly with damped lerp —
 * never jittery whole-body shaking.
 */
@Composable
fun CompanionAvatar(
    companionStyle: CompanionStyle,
    state: VoiceSessionState,
    rmsLevel: Float,
    glowIntensity: Float,
    customCompanionPath: String = "",
    size: Dp = 216.dp,
    modifier: Modifier = Modifier
) {
    val extras = LocalJarvisExtras.current
    val basePrimary = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error

    val targetColor = when (state) {
        VoiceSessionState.IDLE -> basePrimary.copy(alpha = 0.85f)
        VoiceSessionState.CONNECTING -> Color(0xFFA78BFA)
        VoiceSessionState.LISTENING -> basePrimary
        VoiceSessionState.THINKING -> Color(0xFFFBBF24)
        VoiceSessionState.SPEAKING -> Color(0xFF34D399)
        VoiceSessionState.ERROR -> errorColor
    }
    val glowColor by animateColorAsState(targetColor, MotionSpecs.snappySpring(), label = "companionGlow")

    var phase by remember { mutableFloatStateOf(0f) }
    var smoothedRms by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(extras.reduceMotion, state) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val speed = when (state) {
                        VoiceSessionState.IDLE -> 0.7f
                        VoiceSessionState.CONNECTING -> 2.1f
                        VoiceSessionState.LISTENING -> 1.8f
                        VoiceSessionState.THINKING -> 2.8f
                        VoiceSessionState.SPEAKING -> 2.4f
                        VoiceSessionState.ERROR -> 0.9f
                    }
                    if (!extras.reduceMotion) phase += dt * speed
                    val targetRms = when (state) {
                        VoiceSessionState.IDLE -> 0.04f
                        VoiceSessionState.CONNECTING -> 0.22f
                        VoiceSessionState.THINKING -> 0.30f
                        VoiceSessionState.ERROR -> 0.08f
                        VoiceSessionState.LISTENING, VoiceSessionState.SPEAKING -> rmsLevel.coerceIn(0f, 1f)
                    }
                    val lerp = if (extras.reduceMotion) 0.2f else (dt * 9.5f).coerceIn(0.05f, 0.35f)
                    smoothedRms += (targetRms - smoothedRms) * lerp
                }
                lastNanos = frameNanos
            }
        }
    }

    val customBitmap = remember(customCompanionPath) {
        if (customCompanionPath.isBlank()) null
        else runCatching {
            val f = File(customCompanionPath)
            if (f.exists() && f.length() > 0L) {
                val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
                BitmapFactory.decodeFile(f.absolutePath, opts)?.asImageBitmap()
            } else null
        }.getOrNull()
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { clip = false },
        contentAlignment = Alignment.Center
    ) {
        // Outer calm glowing halo ring (animates strictly via glow alpha & gentle radius lerp)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawHaloRing(glowColor, smoothedRms, phase, glowIntensity.coerceIn(0f, 1f))
        }

        when (companionStyle) {
            CompanionStyle.CUSTOM -> {
                if (customBitmap != null) {
                    Image(
                        bitmap = customBitmap,
                        contentDescription = "Custom Companion",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(size * 0.62f)
                            .clip(CircleShape)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = "Pick custom image",
                        tint = glowColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(size * 0.26f)
                    )
                }
                // Live RMS bar below custom portrait
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRmsBar(
                        centerX = this.size.width / 2f,
                        centerY = this.size.height * 0.86f,
                        width = this.size.minDimension * 0.28f,
                        rms = smoothedRms,
                        color = glowColor
                    )
                }
            }
            else -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    when (companionStyle) {
                        CompanionStyle.CYBER_ORB -> drawCyberOrb(glowColor, smoothedRms, phase)
                        CompanionStyle.DOG_3D -> drawDogCompanion(glowColor, smoothedRms)
                        CompanionStyle.CAT_3D -> drawCatCompanion(glowColor, smoothedRms)
                        CompanionStyle.VISOR_BOT -> drawVisorBotCompanion(glowColor, smoothedRms)
                        CompanionStyle.AUDIO_WAVE -> drawAudioWaveCompanion(glowColor, smoothedRms, phase)
                        CompanionStyle.CUSTOM -> Unit
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawHaloRing(
    color: Color,
    rms: Float,
    phase: Float,
    glow: Float
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val minDim = size.minDimension
    val haloRadius = minDim * (0.41f + rms * 0.06f)

    if (glow > 0.02f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    color.copy(alpha = (0.34f + rms * 0.22f) * glow),
                    color.copy(alpha = 0.09f * glow),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = minDim * 0.50f
            ),
            radius = minDim * 0.50f,
            center = Offset(cx, cy)
        )
    }

    // Precision outer glassmorphic ring
    drawCircle(
        color = color.copy(alpha = 0.30f + rms * 0.45f),
        radius = haloRadius,
        center = Offset(cx, cy),
        style = Stroke(width = (2.2f + rms * 2.4f).dp.toPx())
    )

    // Subtle orbiting light arc (never shakes the companion)
    val arcStart = (phase * 48f) % 360f
    drawArc(
        color = Color.White.copy(alpha = 0.55f),
        startAngle = arcStart,
        sweepAngle = 52f,
        useCenter = false,
        topLeft = Offset(cx - haloRadius, cy - haloRadius),
        size = Size(haloRadius * 2f, haloRadius * 2f),
        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawCyberOrb(color: Color, rms: Float, phase: Float) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = size.minDimension * 0.27f

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.92f),
                color,
                Color(0xFF0A1428)
            ),
            center = Offset(cx - r * 0.22f, cy - r * 0.24f),
            radius = r * 1.35f
        ),
        radius = r,
        center = Offset(cx, cy)
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.35f),
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = 1.5.dp.toPx())
    )
    // Inner plasma ring
    val innerR = r * (0.58f + rms * 0.16f)
    drawArc(
        color = Color.White.copy(alpha = 0.72f),
        startAngle = (-phase * 70f) % 360f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(cx - innerR, cy - innerR),
        size = Size(innerR * 2f, innerR * 2f),
        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
    )
    drawRmsBar(cx, cy + r * 0.62f, r * 0.85f, rms, Color.White)
}

private fun DrawScope.drawDogCompanion(accent: Color, rms: Float) {
    val cx = size.width / 2f
    val cy = size.height * 0.50f
    val u = size.minDimension * 0.01f // scaled unit

    // Floppy 3D-shaded ears (behind head)
    val leftEar = Path().apply {
        moveTo(cx - 18 * u, cy - 12 * u)
        cubicTo(cx - 32 * u, cy - 8 * u, cx - 34 * u, cy + 16 * u, cx - 20 * u, cy + 14 * u)
        cubicTo(cx - 14 * u, cy + 8 * u, cx - 15 * u, cy - 4 * u, cx - 18 * u, cy - 12 * u)
        close()
    }
    val rightEar = Path().apply {
        moveTo(cx + 18 * u, cy - 12 * u)
        cubicTo(cx + 32 * u, cy - 8 * u, cx + 34 * u, cy + 16 * u, cx + 20 * u, cy + 14 * u)
        cubicTo(cx + 14 * u, cy + 8 * u, cx + 15 * u, cy - 4 * u, cx + 18 * u, cy - 12 * u)
        close()
    }
    drawPath(leftEar, Brush.linearGradient(listOf(Color(0xFF9E6B43), Color(0xFF5D3A21))))
    drawPath(rightEar, Brush.linearGradient(listOf(Color(0xFF9E6B43), Color(0xFF5D3A21))))

    // Collar glow
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx - 15 * u, cy + 18 * u),
        size = Size(30 * u, 6.5f * u),
        cornerRadius = CornerRadius(4 * u, 4 * u)
    )
    drawCircle(Color(0xFFFDE68A), radius = 3.2f * u, center = Offset(cx, cy + 23 * u))

    // Layered 3D-shaded head
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFF7D5B1), Color(0xFFD19A66), Color(0xFF9B683B)),
            center = Offset(cx - 7 * u, cy - 10 * u),
            radius = 30 * u
        ),
        radius = 23 * u,
        center = Offset(cx, cy - 2 * u)
    )

    // Snout highlight
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFF3E4), Color(0xFFE7C29E)),
            center = Offset(cx, cy + 5 * u),
            radius = 14 * u
        ),
        topLeft = Offset(cx - 11.5f * u, cy - 0.5f * u),
        size = Size(23 * u, 15.5f * u)
    )

    // Glossy eyes
    listOf(-8.5f, 8.5f).forEach { ox ->
        drawCircle(Color(0xFF141824), radius = 3.8f * u, center = Offset(cx + ox * u, cy - 6.5f * u))
        drawCircle(Color.White, radius = 1.4f * u, center = Offset(cx + (ox - 1.2f) * u, cy - 7.8f * u))
    }

    // Nose
    drawOval(
        color = Color(0xFF1F2430),
        topLeft = Offset(cx - 4.2f * u, cy + 1.2f * u),
        size = Size(8.4f * u, 5.4f * u)
    )
    drawCircle(Color.White.copy(alpha = 0.55f), radius = 1.1f * u, center = Offset(cx - 1.5f * u, cy + 2.6f * u))

    // Calm animated RMS mouth
    val mouthH = (1.6f + rms * 5.4f) * u
    drawRoundRect(
        color = Color(0xFFFB7185),
        topLeft = Offset(cx - 5.2f * u, cy + 8.6f * u),
        size = Size(10.4f * u, mouthH),
        cornerRadius = CornerRadius(3 * u, 3 * u)
    )
}

private fun DrawScope.drawCatCompanion(accent: Color, rms: Float) {
    val cx = size.width / 2f
    val cy = size.height * 0.51f
    val u = size.minDimension * 0.01f

    // Pointed ears
    val leftEar = Path().apply {
        moveTo(cx - 21 * u, cy - 6 * u)
        lineTo(cx - 18 * u, cy - 29 * u)
        lineTo(cx - 4 * u, cy - 17 * u)
        close()
    }
    val rightEar = Path().apply {
        moveTo(cx + 21 * u, cy - 6 * u)
        lineTo(cx + 18 * u, cy - 29 * u)
        lineTo(cx + 4 * u, cy - 17 * u)
        close()
    }
    drawPath(leftEar, Brush.linearGradient(listOf(Color(0xFF475569), Color(0xFF1E293B))))
    drawPath(rightEar, Brush.linearGradient(listOf(Color(0xFF475569), Color(0xFF1E293B))))

    // Inner glowing ears
    val leftInner = Path().apply {
        moveTo(cx - 17 * u, cy - 10 * u)
        lineTo(cx - 15.5f * u, cy - 23 * u)
        lineTo(cx - 8 * u, cy - 15 * u)
        close()
    }
    val rightInner = Path().apply {
        moveTo(cx + 17 * u, cy - 10 * u)
        lineTo(cx + 15.5f * u, cy - 23 * u)
        lineTo(cx + 8 * u, cy - 15 * u)
        close()
    }
    drawPath(leftInner, accent.copy(alpha = 0.72f))
    drawPath(rightInner, accent.copy(alpha = 0.72f))

    // Layered 3D-shaded head
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF64748B), Color(0xFF28344B), Color(0xFF0F172A)),
            center = Offset(cx - 6 * u, cy - 12 * u),
            radius = 32 * u
        ),
        topLeft = Offset(cx - 24 * u, cy - 20 * u),
        size = Size(48 * u, 40 * u)
    )

    // Forehead gem
    drawCircle(accent, radius = 2.6f * u, center = Offset(cx, cy - 11.5f * u))

    // Bright glowing eyes
    listOf(-9.5f, 9.5f).forEach { ox ->
        drawOval(
            color = accent.copy(alpha = 0.95f),
            topLeft = Offset(cx + (ox - 4.2f) * u, cy - 5.5f * u),
            size = Size(8.4f * u, 6.2f * u)
        )
        drawCircle(Color(0xFF0A0F1A), radius = 2.1f * u, center = Offset(cx + ox * u, cy - 2.4f * u))
        drawCircle(Color.White, radius = 1.0f * u, center = Offset(cx + (ox - 1.4f) * u, cy - 3.6f * u))
    }

    // Whiskers
    val whiskerColor = Color.White.copy(alpha = 0.45f)
    listOf(-1f, 1f).forEach { side ->
        drawLine(whiskerColor, Offset(cx + side * 12 * u, cy + 5 * u), Offset(cx + side * 26 * u, cy + 2 * u), 1.3.dp.toPx())
        drawLine(whiskerColor, Offset(cx + side * 12 * u, cy + 8 * u), Offset(cx + side * 26 * u, cy + 9 * u), 1.3.dp.toPx())
    }

    // Nose & RMS mouth
    val nose = Path().apply {
        moveTo(cx - 2.8f * u, cy + 3.2f * u)
        lineTo(cx + 2.8f * u, cy + 3.2f * u)
        lineTo(cx, cy + 6.0f * u)
        close()
    }
    drawPath(nose, Color(0xFFFB7185))
    drawRmsBar(cx, cy + 11 * u, 18 * u, rms, accent)
}

private fun DrawScope.drawVisorBotCompanion(accent: Color, rms: Float) {
    val cx = size.width / 2f
    val cy = size.height * 0.50f
    val u = size.minDimension * 0.01f

    // Side ear-pods
    drawRoundRect(
        color = accent.copy(alpha = 0.85f),
        topLeft = Offset(cx - 31 * u, cy - 8 * u),
        size = Size(6.5f * u, 16 * u),
        cornerRadius = CornerRadius(3 * u, 3 * u)
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.85f),
        topLeft = Offset(cx + 24.5f * u, cy - 8 * u),
        size = Size(6.5f * u, 16 * u),
        cornerRadius = CornerRadius(3 * u, 3 * u)
    )

    // Helmet shell (layered 3D shading)
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF334155), Color(0xFF141B2D), Color(0xFF0A0E19)),
            startY = cy - 23 * u,
            endY = cy + 23 * u
        ),
        topLeft = Offset(cx - 26 * u, cy - 22 * u),
        size = Size(52 * u, 44 * u),
        cornerRadius = CornerRadius(18 * u, 18 * u)
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.18f),
        topLeft = Offset(cx - 26 * u, cy - 22 * u),
        size = Size(52 * u, 44 * u),
        cornerRadius = CornerRadius(18 * u, 18 * u),
        style = Stroke(width = 1.5.dp.toPx())
    )

    // Curved obsidian visor glass
    drawRoundRect(
        color = Color(0xFF03060D),
        topLeft = Offset(cx - 20 * u, cy - 13 * u),
        size = Size(40 * u, 26 * u),
        cornerRadius = CornerRadius(11 * u, 11 * u)
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.55f),
        topLeft = Offset(cx - 20 * u, cy - 13 * u),
        size = Size(40 * u, 26 * u),
        cornerRadius = CornerRadius(11 * u, 11 * u),
        style = Stroke(width = 1.2.dp.toPx())
    )

    // Glowing LED eyes inside visor
    listOf(-9f, 9f).forEach { ox ->
        drawRoundRect(
            color = accent,
            topLeft = Offset(cx + (ox - 4.2f) * u, cy - 6.5f * u),
            size = Size(8.4f * u, 5.2f * u),
            cornerRadius = CornerRadius(2.6f * u, 2.6f * u)
        )
    }

    // Live RMS equalizer mouth inside visor
    drawRmsBar(cx, cy + 5.8f * u, 24 * u, rms, accent)
}

private fun DrawScope.drawAudioWaveCompanion(accent: Color, rms: Float, phase: Float) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val minDim = size.minDimension
    val barCount = 24
    val baseR = minDim * 0.21f

    for (i in 0 until barCount) {
        val angle = (i.toFloat() / barCount) * (2f * PI.toFloat())
        val wave = (sin(angle * 3f + phase * 2.2f) * 0.5f + 0.5f)
        val barLen = minDim * (0.03f + (0.04f + rms * 0.13f) * wave)
        val start = Offset(cx + cos(angle) * baseR, cy + sin(angle) * baseR)
        val end = Offset(cx + cos(angle) * (baseR + barLen), cy + sin(angle) * (baseR + barLen))
        drawLine(
            color = accent.copy(alpha = (0.55f + wave * 0.45f).coerceIn(0f, 1f)),
            start = start,
            end = end,
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
    drawCircle(
        color = accent.copy(alpha = 0.24f),
        radius = baseR * 0.85f,
        center = Offset(cx, cy)
    )
    drawRmsBar(cx, cy, baseR * 1.15f, rms, Color.White)
}

private fun DrawScope.drawRmsBar(
    centerX: Float,
    centerY: Float,
    width: Float,
    rms: Float,
    color: Color
) {
    val bars = 7
    val gap = width / bars
    val maxH = width * 0.34f
    val weights = floatArrayOf(0.45f, 0.72f, 0.92f, 1.0f, 0.92f, 0.72f, 0.45f)
    for (i in 0 until bars) {
        val h = (maxH * (0.14f + rms * 0.86f) * weights[i]).coerceAtLeast(3.dp.toPx())
        val x = centerX - width / 2f + i * gap + gap * 0.22f
        drawRoundRect(
            color = color.copy(alpha = 0.85f),
            topLeft = Offset(x, centerY - h / 2f),
            size = Size(gap * 0.56f, h),
            cornerRadius = CornerRadius(gap * 0.28f, gap * 0.28f)
        )
    }
}
