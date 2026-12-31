package com.myjarvis.assistant.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SafeLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 16 kHz mono PCM16 AudioRecord capture engine.
 * Safely attaches AcousticEchoCanceler, NoiseSuppressor, and AutomaticGainControl only when available.
 */
class AudioCaptureEngine(
    private val sampleRate: Int = AppConstants.AUDIO_INPUT_SAMPLE_RATE,
    private val chunkDurationMs: Int = AppConstants.AUDIO_CHUNK_MS
) {
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var gainControl: AutomaticGainControl? = null
    private var captureJob: Job? = null
    private val rmsMeter = RmsMeter()

    @Volatile
    var isMuted: Boolean = false

    @Volatile
    var isRunning: Boolean = false
        private set

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        onPcmChunk: (pcm: ByteArray, length: Int, rms: Float) -> Unit,
        onError: (Throwable) -> Unit
    ): Boolean {
        if (isRunning) return true
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBufSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding)
        if (minBufSize <= 0) {
            onError(IllegalStateException("AudioRecord unavailable on this device (minBufferSize=$minBufSize)"))
            return false
        }
        val chunkBytes = (sampleRate * 2 * chunkDurationMs) / 1000
        val bufferSize = maxOf(minBufSize * 2, chunkBytes * 2)

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                channelConfig,
                encoding,
                bufferSize
            )
        } catch (t: Throwable) {
            SafeLogger.e("AudioIn", "Failed to create AudioRecord: ${t.javaClass.simpleName}")
            onError(t)
            return false
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            onError(IllegalStateException("Microphone could not be initialized. Is another app using it?"))
            return false
        }

        attachAudioEffects(record.audioSessionId)
        audioRecord = record
        rmsMeter.reset()

        return try {
            record.startRecording()
            isRunning = true
            captureJob = scope.launch(Dispatchers.IO) {
                val readBuffer = ByteArray(chunkBytes)
                val silenceBuffer = ByteArray(chunkBytes)
                while (isActive && isRunning) {
                    val read = record.read(readBuffer, 0, readBuffer.size)
                    if (read > 0) {
                        if (isMuted) {
                            onPcmChunk(silenceBuffer, read, rmsMeter.decayToZero())
                        } else {
                            val rms = rmsMeter.processPcm16(readBuffer, read)
                            onPcmChunk(readBuffer.copyOf(read), read, rms)
                        }
                    } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_DEAD_OBJECT) {
                        onError(IllegalStateException("Microphone stream lost (code=$read)"))
                        break
                    }
                }
            }
            true
        } catch (t: Throwable) {
            SafeLogger.e("AudioIn", "Failed to start recording: ${t.javaClass.simpleName}")
            stop()
            onError(t)
            false
        }
    }

    private fun attachAudioEffects(sessionId: Int) {
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
        } catch (t: Throwable) {
            SafeLogger.w("AudioIn", "AEC unavailable: ${t.javaClass.simpleName}")
        }
        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
        } catch (t: Throwable) {
            SafeLogger.w("AudioIn", "NS unavailable: ${t.javaClass.simpleName}")
        }
        try {
            if (AutomaticGainControl.isAvailable()) {
                gainControl = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }
        } catch (t: Throwable) {
            SafeLogger.w("AudioIn", "AGC unavailable: ${t.javaClass.simpleName}")
        }
    }

    fun stop() {
        isRunning = false
        captureJob?.cancel()
        captureJob = null
        rmsMeter.reset()

        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { gainControl?.release() }
        gainControl = null

        val record = audioRecord
        audioRecord = null
        if (record != null) {
            runCatching {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            }
            runCatching { record.release() }
        }
    }
}
