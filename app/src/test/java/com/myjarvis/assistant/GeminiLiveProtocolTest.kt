package com.myjarvis.assistant

import com.myjarvis.assistant.voice.GeminiLiveProtocol
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveProtocolTest {

    @Test
    fun buildAudioChunkUsesGaRealtimeInputAudioSchema() {
        val json = JSONObject(GeminiLiveProtocol.buildAudioChunkMessage("AAAA"))
        val rt = json.getJSONObject("realtimeInput")
        assertFalse("Legacy mediaChunks must not be emitted", rt.has("mediaChunks"))
        val audio = rt.getJSONObject("audio")
        assertEquals("audio/pcm;rate=16000", audio.getString("mimeType"))
        assertEquals("AAAA", audio.getString("data"))
    }

    @Test
    fun buildVideoFrameUsesGaRealtimeInputVideoSchema() {
        val json = JSONObject(GeminiLiveProtocol.buildVideoFrameMessage("BBBB"))
        val rt = json.getJSONObject("realtimeInput")
        assertFalse("Legacy mediaChunks must not be emitted", rt.has("mediaChunks"))
        val video = rt.getJSONObject("video")
        assertEquals("image/jpeg", video.getString("mimeType"))
        assertEquals("BBBB", video.getString("data"))
    }

    @Test
    fun buildSetupMessageOmitsThinkingConfigAndConfiguresFastVad() {
        val json = JSONObject(
            GeminiLiveProtocol.buildSetupMessage(
                modelName = "gemini-live-1",
                systemInstruction = "Be concise.",
                voiceName = "Aoede",
                includeScreenTools = true,
                includeWebTools = true
            )
        )
        val setup = json.getJSONObject("setup")
        assertEquals("models/gemini-live-1", setup.getString("model"))

        val gen = setup.getJSONObject("generationConfig")
        assertFalse("thinkingConfig must not be sent on Live API models", gen.has("thinkingConfig"))

        val rtConfig = setup.getJSONObject("realtimeInputConfig")
        assertEquals("START_OF_ACTIVITY_INTERRUPTS", rtConfig.getString("activityHandling"))

        val vad = rtConfig.getJSONObject("automaticActivityDetection")
        assertFalse(vad.getBoolean("disabled"))
        assertEquals(60, vad.getInt("prefixPaddingMs"))
        assertEquals(380, vad.getInt("silenceDurationMs"))
        assertEquals("START_SENSITIVITY_HIGH", vad.getString("startOfSpeechSensitivity"))
        assertEquals("END_SENSITIVITY_HIGH", vad.getString("endOfSpeechSensitivity"))
        assertTrue(setup.has("tools"))
    }
}
