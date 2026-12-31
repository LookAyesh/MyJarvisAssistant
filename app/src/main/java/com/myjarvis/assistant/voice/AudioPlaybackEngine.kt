package com.myjarvis.assistant.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SafeLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * 24 kHz mono PCM16 streaming AudioTrack playback engine.
 * Supports immediate barge-in interruption via generation gating and AudioTrack flush().
 */
class AudioPlaybackEngine(
    private val sampleRate: Int = AppConstants.AUDIO_OUTPUT_SAMPLE_RATE
) {
    private data class AudioFrame(val generation: Int, val pcm: ByteArray)

    private var audioTrack: AudioTrack? = null
    private var writerJob: Job? = null
    private var queue: Channel<AudioFrame> = Channel(capacity = Channel.UNLIMITED)
    private val generation = AtomicInteger(0)
    private val rmsMeter = RmsMeter(attackFactor = 0.5f, decayFactor = 0.18f, noiseFloor = 0.01f, gain = 4.6f)

    @Volatile
    var isStarted: Boolean = false
        private set

    @Volatile
    var lastPlaybackTimeMs: Long = 0L
        private set

    fun start(scope: CoroutineScope, onOutputRms: (Float) -> Unit) {
        if (isStarted) return
        val channelConfig = AudioFormat.CHANNEL_OUT_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, channelConfig, encoding)
        if (minBuf <= 0) {
            SafeLogger.e("AudioOut", "Invalid AudioTrack minBufferSize=$minBuf")
            return
        }
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(encoding)
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelConfig)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf * 2, sampleRate / 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (t: Throwable) {
            SafeLogger.e("AudioOut", "Failed to build AudioTrack: ${t.javaClass.simpleName}")
            return
        }

        audioTrack = track
        queue = Channel(capacity = Channel.UNLIMITED)
        rmsMeter.reset()
        isStarted = true
        runCatching { track.play() }

        writerJob = scope.launch(Dispatchers.IO) {
            while (isActive && isStarted) {
                val frame = queue.receiveCatching().getOrNull() ?: break
                if (frame.generation != generation.get()) continue
                val currentTrack = audioTrack ?: break
                val rms = rmsMeter.processPcm16(frame.pcm, frame.pcm.size)
                onOutputRms(rms)
                lastPlaybackTimeMs = System.currentTimeMillis()
                try {
                    currentTrack.write(frame.pcm, 0, frame.pcm.size, AudioTrack.WRITE_BLOCKING)
                } catch (t: Throwable) {
                    SafeLogger.w("AudioOut", "AudioTrack write error: ${t.javaClass.simpleName}")
                }
            }
        }
    }

    fun enqueue(pcmBytes: ByteArray) {
        if (!isStarted || pcmBytes.isEmpty()) return
        queue.trySend(AudioFrame(generation.get(), pcmBytes))
    }

    /**
     * Immediately cuts audio output, discards queued chunks, and resets AudioTrack buffer for barge-in.
     */
    fun flushAndInterrupt() {
        generation.incrementAndGet()
        while (queue.tryReceive().isSuccess) {
            // Drain pending stale audio frames
        }
        rmsMeter.reset()
        val track = audioTrack ?: return
        try {
            track.pause()
            track.flush()
            if (isStarted) {
                track.play()
            }
        } catch (t: Throwable) {
            SafeLogger.w("AudioOut", "Flush error: ${t.javaClass.simpleName}")
        }
    }

    fun stop() {
        isStarted = false
        generation.incrementAndGet()
        queue.close()
        writerJob?.cancel()
        writerJob = null
        rmsMeter.reset()
        val track = audioTrack
        audioTrack = null
        if (track != null) {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}
