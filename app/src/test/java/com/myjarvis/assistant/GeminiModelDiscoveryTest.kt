package com.myjarvis.assistant

import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.voice.GeminiModelDiscovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiModelDiscoveryTest {

    @Test
    fun filtersBidiModelsAndRanksNativeAudioNewestFirst() {
        val sampleJson = """
            {
              "models": [
                {
                  "name": "models/text-embedding-004",
                  "displayName": "Embedding",
                  "supportedGenerationMethods": ["embedContent"]
                },
                {
                  "name": "models/gemini-2.0-flash-live-001",
                  "displayName": "Gemini 2.0 Live",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-2.5-flash-native-audio-preview-09-2025",
                  "displayName": "Native Audio Sep",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-2.5-flash-native-audio-preview-12-2025",
                  "displayName": "Native Audio Dec",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-2.5-flash",
                  "displayName": "Gemini 2.5 Flash",
                  "supportedGenerationMethods": ["generateContent", "countTokens"]
                },
                {
                  "name": "models/gemini-2.0-flash",
                  "displayName": "Gemini 2.0 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                }
              ]
            }
        """.trimIndent()

        val result = GeminiModelDiscovery.parseModelsResponse(sampleJson)
        assertEquals(3, result.discoveredLiveCount)
        assertEquals("gemini-2.5-flash-native-audio-preview-12-2025", result.liveModels[0])
        assertEquals("gemini-2.5-flash-native-audio-preview-09-2025", result.liveModels[1])
        assertEquals("gemini-2.0-flash-live-001", result.liveModels[2])
        assertFalse(result.liveModels.contains("text-embedding-004"))
        assertFalse(result.liveModels.contains("gemini-2.5-flash"))

        assertEquals("gemini-2.5-flash", result.restModels[0])
        assertEquals("gemini-2.0-flash", result.restModels[1])
        assertFalse(result.restModels.contains("text-embedding-004"))
    }

    @Test
    fun fallsBackGracefullyOnMalformedOrEmptyJson() {
        val malformed = GeminiModelDiscovery.parseModelsResponse("{invalid json")
        assertEquals(0, malformed.discoveredLiveCount)
        assertEquals(AppConstants.LIVE_FALLBACK_MODELS, malformed.liveModels)
        assertEquals(AppConstants.REST_FALLBACK_MODELS, malformed.restModels)

        val empty = GeminiModelDiscovery.parseModelsResponse("""{"models":[]}""")
        assertEquals(0, empty.discoveredLiveCount)
        assertTrue(empty.liveModels.isNotEmpty())
        assertTrue(empty.restModels.isNotEmpty())
    }

    @Test
    fun classifiesHttpErrorsCorrectly() {
        val err401 = GeminiModelDiscovery.httpErrorToVoiceError(401)
        assertTrue(err401.isAuthError)
        assertFalse(err401.isRetryable)

        val err403 = GeminiModelDiscovery.httpErrorToVoiceError(403)
        assertTrue(err403.isAuthError)
        assertFalse(err403.isRetryable)

        val err429 = GeminiModelDiscovery.httpErrorToVoiceError(429)
        assertTrue(err429.isQuotaError)
        assertTrue(err429.isRetryable)
    }
}
