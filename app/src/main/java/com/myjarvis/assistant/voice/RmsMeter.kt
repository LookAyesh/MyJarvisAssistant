package com.myjarvis.assistant.voice

import kotlin.math.sqrt

/**
 * Computes normalized RMS audio amplitude [0f, 1f] from PCM16 little-endian audio buffers
 * with smooth exponential smoothing to prevent visualizer jitter.
 */
class RmsMeter(
    private val attackFactor: Float = 0.45f,
    private val decayFactor: Float = 0.16f,
    private val noiseFloor: Float = 0.015f,
    private val gain: Float = 4.2f
) {
    @Volatile
    private var smoothedLevel: Float = 0f

    fun processPcm16(bytes: ByteArray, length: Int = bytes.size): Float {
        if (length < 2) return smoothedLevel
        val sampleCount = length / 2
        var sumSquares = 0.0
        var i = 0
        while (i + 1 < length) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
            i += 2
        }
        val rawRms = sqrt(sumSquares / sampleCount).toFloat()
        val gated = ((rawRms - noiseFloor).coerceAtLeast(0f) * gain).coerceIn(0f, 1f)
        val alpha = if (gated > smoothedLevel) attackFactor else decayFactor
        smoothedLevel += (gated - smoothedLevel) * alpha
        return smoothedLevel
    }

    fun decayToZero(): Float {
        smoothedLevel *= (1f - decayFactor)
        if (smoothedLevel < 0.002f) smoothedLevel = 0f
        return smoothedLevel
    }

    fun reset() {
        smoothedLevel = 0f
    }

    val current: Float
        get() = smoothedLevel
}
