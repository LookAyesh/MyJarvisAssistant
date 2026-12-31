package com.myjarvis.assistant.overlay

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.myjarvis.assistant.core.CompanionStyle
import java.io.File

/**
 * Lightweight Android Canvas renderer producing crisp circular floating companion bitmaps
 * matching the selected Home companion (including Custom gallery images) with live RMS glow ring.
 */
object CompanionBitmapRenderer {

    fun renderCircular(
        sizePx: Int,
        style: CompanionStyle,
        accentColor: Int,
        rms: Float,
        customPath: String
    ): Bitmap {
        val s = sizePx.coerceAtLeast(64)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = s / 2f
        val cy = s / 2f
        val u = s / 100f

        // Obsidian backing circle
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(9, 13, 24)
        }
        c.drawCircle(cx, cy, s * 0.44f, bgPaint)

        // Glowing RMS ring
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            color = accentColor
            strokeWidth = (2.8f + rms.coerceIn(0f, 1f) * 3.8f) * u
            alpha = (165 + (rms.coerceIn(0f, 1f) * 90).toInt()).coerceIn(0, 255)
        }
        c.drawCircle(cx, cy, s * 0.45f, glowPaint)

        when (style) {
            CompanionStyle.CUSTOM -> {
                val src = loadCustomBitmap(customPath)
                if (src != null) {
                    val targetR = s * 0.39f
                    val scaled = Bitmap.createScaledBitmap(src, (targetR * 2).toInt(), (targetR * 2).toInt(), true)
                    val shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
                    c.save()
                    c.translate(cx - targetR, cy - targetR)
                    c.drawCircle(targetR, targetR, targetR, p)
                    c.restore()
                    if (scaled !== src) scaled.recycle()
                    src.recycle()
                } else {
                    drawOrb(c, cx, cy, u, accentColor)
                }
            }
            CompanionStyle.DOG_3D -> drawMiniDog(c, cx, cy, u, accentColor, rms)
            CompanionStyle.CAT_3D -> drawMiniCat(c, cx, cy, u, accentColor, rms)
            CompanionStyle.VISOR_BOT -> drawMiniBot(c, cx, cy, u, accentColor, rms)
            CompanionStyle.AUDIO_WAVE -> drawMiniWave(c, cx, cy, u, accentColor, rms)
            CompanionStyle.CYBER_ORB -> drawOrb(c, cx, cy, u, accentColor)
        }
        return bmp
    }

    private fun drawOrb(c: Canvas, cx: Float, cy: Float, u: Float, accent: Int) {
        val r = 27f * u
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx - r * 0.25f, cy - r * 0.25f, r * 1.3f, Color.WHITE, accent, Shader.TileMode.CLAMP)
        }
        c.drawCircle(cx, cy, r, p)
    }

    private fun drawMiniDog(c: Canvas, cx: Float, cy: Float, u: Float, accent: Int, rms: Float) {
        val earPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(122, 78, 45) }
        c.drawOval(RectF(cx - 32 * u, cy - 12 * u, cx - 14 * u, cy + 18 * u), earPaint)
        c.drawOval(RectF(cx + 14 * u, cy - 12 * u, cx + 32 * u, cy + 18 * u), earPaint)

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx - 6 * u, cy - 8 * u, 28 * u, Color.rgb(247, 213, 177), Color.rgb(168, 114, 65), Shader.TileMode.CLAMP)
        }
        c.drawCircle(cx, cy, 22 * u, headPaint)

        val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 24, 36) }
        c.drawCircle(cx - 8 * u, cy - 4 * u, 3.6f * u, eyePaint)
        c.drawCircle(cx + 8 * u, cy - 4 * u, 3.6f * u, eyePaint)
        val mouthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        c.drawRoundRect(RectF(cx - 6 * u, cy + 6 * u, cx + 6 * u, cy + (9 + rms * 5) * u), 3 * u, 3 * u, mouthPaint)
    }

    private fun drawMiniCat(c: Canvas, cx: Float, cy: Float, u: Float, accent: Int, rms: Float) {
        val earPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(51, 65, 85) }
        val lEar = Path().apply { moveTo(cx - 21 * u, cy - 4 * u); lineTo(cx - 17 * u, cy - 28 * u); lineTo(cx - 4 * u, cy - 15 * u); close() }
        val rEar = Path().apply { moveTo(cx + 21 * u, cy - 4 * u); lineTo(cx + 17 * u, cy - 28 * u); lineTo(cx + 4 * u, cy - 15 * u); close() }
        c.drawPath(lEar, earPaint)
        c.drawPath(rEar, earPaint)

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(cx, cy - 20 * u, cx, cy + 20 * u, Color.rgb(71, 85, 105), Color.rgb(15, 23, 42), Shader.TileMode.CLAMP)
        }
        c.drawOval(RectF(cx - 23 * u, cy - 18 * u, cx + 23 * u, cy + 20 * u), headPaint)

        val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        c.drawOval(RectF(cx - 13 * u, cy - 5 * u, cx - 5 * u, cy + 2 * u), eyePaint)
        c.drawOval(RectF(cx + 5 * u, cy - 5 * u, cx + 13 * u, cy + 2 * u), eyePaint)
        c.drawRoundRect(RectF(cx - 7 * u, cy + 9 * u, cx + 7 * u, cy + (11.5f + rms * 4f) * u), 2 * u, 2 * u, eyePaint)
    }

    private fun drawMiniBot(c: Canvas, cx: Float, cy: Float, u: Float, accent: Int, rms: Float) {
        val shellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 41, 59) }
        c.drawRoundRect(RectF(cx - 25 * u, cy - 20 * u, cx + 25 * u, cy + 20 * u), 14 * u, 14 * u, shellPaint)
        val visorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(3, 6, 13) }
        c.drawRoundRect(RectF(cx - 19 * u, cy - 11 * u, cx + 19 * u, cy + 11 * u), 9 * u, 9 * u, visorPaint)
        val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        c.drawRoundRect(RectF(cx - 12 * u, cy - 5 * u, cx - 4 * u, cy), 2.5f * u, 2.5f * u, ledPaint)
        c.drawRoundRect(RectF(cx + 4 * u, cy - 5 * u, cx + 12 * u, cy), 2.5f * u, 2.5f * u, ledPaint)
        c.drawRoundRect(RectF(cx - 9 * u, cy + 4 * u, cx + 9 * u, cy + (6.5f + rms * 3.5f) * u), 2 * u, 2 * u, ledPaint)
    }

    private fun drawMiniWave(c: Canvas, cx: Float, cy: Float, u: Float, accent: Int, rms: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 4.2f * u
        }
        val heights = floatArrayOf(10f, 18f, 26f, 18f, 10f)
        for (i in heights.indices) {
            val x = cx - 20 * u + i * 10 * u
            val h = heights[i] * (0.45f + rms * 0.7f) * u
            c.drawLine(x, cy - h / 2f, x, cy + h / 2f, p)
        }
    }

    private fun loadCustomBitmap(path: String): Bitmap? {
        if (path.isBlank()) return null
        return runCatching {
            val f = File(path)
            if (f.exists() && f.length() > 0L) BitmapFactory.decodeFile(f.absolutePath) else null
        }.getOrNull()
    }
}
