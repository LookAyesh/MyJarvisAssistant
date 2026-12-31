package com.myjarvis.assistant.voice

import android.content.Context
import android.media.AudioManager
import android.os.Build
import com.myjarvis.assistant.core.AudioOutputMode
import com.myjarvis.assistant.core.SafeLogger

/**
 * Manages voice-call audio routing so Gemini Live defaults to the main loudspeaker
 * (or connected Bluetooth/wired headset) instead of the quiet earpiece.
 * Pure selection logic is isolated in [selectDeviceType] for JVM unit testing.
 */
class AudioRoutingManager(context: Context) {

    private val audioManager: AudioManager? =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    private var previousMode: Int? = null

    @Volatile
    private var activeSession: Boolean = false

    fun applyForSessionStart(mode: AudioOutputMode) {
        val am = audioManager ?: return
        if (!activeSession) {
            previousMode = runCatching { am.mode }.getOrNull()
            activeSession = true
        }
        runCatching { am.mode = AudioManager.MODE_IN_COMMUNICATION }
            .onFailure { SafeLogger.w("AudioRoute", "Failed setting MODE_IN_COMMUNICATION: ${it.javaClass.simpleName}") }
        applyMode(mode)
    }

    /**
     * Switches output route live without restarting the voice session.
     */
    fun applyMode(mode: AudioOutputMode) {
        val am = audioManager ?: return
        if (!activeSession) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val devices = am.availableCommunicationDevices
                val targetType = selectDeviceType(mode, devices.map { it.type })
                val target = if (targetType != null) {
                    devices.firstOrNull { it.type == targetType }
                } else {
                    null
                }
                if (target != null) {
                    val ok = am.setCommunicationDevice(target)
                    SafeLogger.i("AudioRoute", "API31+ routed to type=${target.type} ok=$ok mode=$mode")
                } else {
                    am.clearCommunicationDevice()
                    SafeLogger.i("AudioRoute", "API31+ cleared communication device for mode=$mode")
                }
            } catch (t: Throwable) {
                SafeLogger.w("AudioRoute", "API31+ routing failed: ${t.javaClass.simpleName}")
            }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = shouldEnableLegacySpeakerphone(mode)
            }.onFailure {
                SafeLogger.w("AudioRoute", "Legacy speakerphone toggle failed: ${it.javaClass.simpleName}")
            }
        }
    }

    fun restoreDefault() {
        val am = audioManager ?: return
        activeSession = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { am.clearCommunicationDevice() }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
        }
        val restoreMode = previousMode ?: AudioManager.MODE_NORMAL
        previousMode = null
        runCatching { am.mode = restoreMode }
            .onFailure { runCatching { am.mode = AudioManager.MODE_NORMAL } }
    }

    companion object {
        // Android AudioDeviceInfo integer constants replicated for pure JVM unit testing.
        const val TYPE_BUILTIN_EARPIECE = 1
        const val TYPE_BUILTIN_SPEAKER = 2
        const val TYPE_WIRED_HEADSET = 3
        const val TYPE_WIRED_HEADPHONES = 4
        const val TYPE_BLUETOOTH_SCO = 7
        const val TYPE_USB_HEADSET = 22
        const val TYPE_BLE_HEADSET = 26

        private val HEADSET_PRIORITY = listOf(
            TYPE_BLE_HEADSET,
            TYPE_BLUETOOTH_SCO,
            TYPE_USB_HEADSET,
            TYPE_WIRED_HEADSET,
            TYPE_WIRED_HEADPHONES
        )

        /**
         * Determines the preferred communication device type on API 31+.
         * - SPEAKER: prefer connected headset/BT if present, otherwise built-in loudspeaker.
         * - EARPIECE: strictly prefer built-in earpiece.
         * - AUTO_BLUETOOTH: prefer connected headset/BT if present, otherwise built-in speaker.
         */
        fun selectDeviceType(mode: AudioOutputMode, availableTypes: List<Int>): Int? {
            if (availableTypes.isEmpty()) return null
            val connectedHeadset = HEADSET_PRIORITY.firstOrNull { availableTypes.contains(it) }
            return when (mode) {
                AudioOutputMode.EARPIECE -> {
                    when {
                        availableTypes.contains(TYPE_BUILTIN_EARPIECE) -> TYPE_BUILTIN_EARPIECE
                        availableTypes.contains(TYPE_BUILTIN_SPEAKER) -> TYPE_BUILTIN_SPEAKER
                        else -> availableTypes.first()
                    }
                }
                AudioOutputMode.SPEAKER, AudioOutputMode.AUTO_BLUETOOTH -> {
                    connectedHeadset ?: when {
                        availableTypes.contains(TYPE_BUILTIN_SPEAKER) -> TYPE_BUILTIN_SPEAKER
                        availableTypes.contains(TYPE_BUILTIN_EARPIECE) -> TYPE_BUILTIN_EARPIECE
                        else -> availableTypes.first()
                    }
                }
            }
        }

        fun shouldEnableLegacySpeakerphone(mode: AudioOutputMode): Boolean {
            return mode == AudioOutputMode.SPEAKER
        }
    }
}
