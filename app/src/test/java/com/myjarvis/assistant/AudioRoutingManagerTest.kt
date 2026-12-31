package com.myjarvis.assistant

import com.myjarvis.assistant.core.AudioOutputMode
import com.myjarvis.assistant.voice.AudioRoutingManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioRoutingManagerTest {

    @Test
    fun speakerModeUsesSpeakerWhenNoHeadsetAndPrefersBluetoothWhenConnected() {
        val phoneOnly = listOf(
            AudioRoutingManager.TYPE_BUILTIN_EARPIECE,
            AudioRoutingManager.TYPE_BUILTIN_SPEAKER
        )
        assertEquals(
            AudioRoutingManager.TYPE_BUILTIN_SPEAKER,
            AudioRoutingManager.selectDeviceType(AudioOutputMode.SPEAKER, phoneOnly)
        )

        val withBt = phoneOnly + AudioRoutingManager.TYPE_BLUETOOTH_SCO
        assertEquals(
            AudioRoutingManager.TYPE_BLUETOOTH_SCO,
            AudioRoutingManager.selectDeviceType(AudioOutputMode.SPEAKER, withBt)
        )
    }

    @Test
    fun earpieceModeStrictlyPrefersEarpieceEvenWithHeadset() {
        val all = listOf(
            AudioRoutingManager.TYPE_BUILTIN_EARPIECE,
            AudioRoutingManager.TYPE_BUILTIN_SPEAKER,
            AudioRoutingManager.TYPE_BLUETOOTH_SCO
        )
        assertEquals(
            AudioRoutingManager.TYPE_BUILTIN_EARPIECE,
            AudioRoutingManager.selectDeviceType(AudioOutputMode.EARPIECE, all)
        )
    }

    @Test
    fun autoBluetoothPrioritizesBleThenScoThenUsbThenWiredThenSpeaker() {
        val all = listOf(
            AudioRoutingManager.TYPE_BUILTIN_EARPIECE,
            AudioRoutingManager.TYPE_BUILTIN_SPEAKER,
            AudioRoutingManager.TYPE_WIRED_HEADPHONES,
            AudioRoutingManager.TYPE_WIRED_HEADSET,
            AudioRoutingManager.TYPE_USB_HEADSET,
            AudioRoutingManager.TYPE_BLUETOOTH_SCO,
            AudioRoutingManager.TYPE_BLE_HEADSET
        )
        assertEquals(
            AudioRoutingManager.TYPE_BLE_HEADSET,
            AudioRoutingManager.selectDeviceType(AudioOutputMode.AUTO_BLUETOOTH, all)
        )
        assertEquals(
            AudioRoutingManager.TYPE_BLUETOOTH_SCO,
            AudioRoutingManager.selectDeviceType(
                AudioOutputMode.AUTO_BLUETOOTH,
                all - AudioRoutingManager.TYPE_BLE_HEADSET
            )
        )
        assertEquals(
            AudioRoutingManager.TYPE_USB_HEADSET,
            AudioRoutingManager.selectDeviceType(
                AudioOutputMode.AUTO_BLUETOOTH,
                all - setOf(AudioRoutingManager.TYPE_BLE_HEADSET, AudioRoutingManager.TYPE_BLUETOOTH_SCO)
            )
        )
        assertEquals(
            AudioRoutingManager.TYPE_BUILTIN_SPEAKER,
            AudioRoutingManager.selectDeviceType(
                AudioOutputMode.AUTO_BLUETOOTH,
                listOf(AudioRoutingManager.TYPE_BUILTIN_EARPIECE, AudioRoutingManager.TYPE_BUILTIN_SPEAKER)
            )
        )
    }

    @Test
    fun emptyDeviceListReturnsNullAndLegacySpeakerphoneMatchesMode() {
        assertNull(AudioRoutingManager.selectDeviceType(AudioOutputMode.SPEAKER, emptyList()))
        assertTrue(AudioRoutingManager.shouldEnableLegacySpeakerphone(AudioOutputMode.SPEAKER))
        assertFalse(AudioRoutingManager.shouldEnableLegacySpeakerphone(AudioOutputMode.EARPIECE))
        assertFalse(AudioRoutingManager.shouldEnableLegacySpeakerphone(AudioOutputMode.AUTO_BLUETOOTH))
    }
}
