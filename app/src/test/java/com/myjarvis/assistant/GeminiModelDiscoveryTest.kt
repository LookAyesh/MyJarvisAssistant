package com.myjarvis.assistant

import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.voice.GeminiModelDiscovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiModelDiscoveryTest {

    @Test
    fun ranksActiveGaModelsAboveDeprecatedAndFiltersOldModels() {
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
                  "name": "models/gemini-2.5-flash-native-audio-preview-12-2025",
                  "displayName": "Native Audio Dec 2025",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-live-translate",
                  "displayName": "Live Translate Only",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-4-live",
                  "displayName": "Gemini 4 Live",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-live-1",
                  "displayName": "Gemini Live 1",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-2.5-flash",
                  "displayName": "Gemini 2.5 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-2.0-flash",
                  "displayName": "Gemini 2.0 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-3.5-flash-lite",
                  "displayName": "Gemini 3.5 Flash Lite",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-3.5-flash",
                  "displayName": "Gemini 3.5 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-3.8-flash",
                  "displayName": "Gemini 3.8 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                }
              ]
            }
        """.trimIndent()

        val result = GeminiModelDiscovery.parseModelsResponse(sampleJson)
        assertEquals("gemini-live-1", result.liveModels[0])
        assertEquals("gemini-4-live", result.liveModels[1])
        assertEquals("gemini-live-translate", result.liveModels[2])
        assertFalse(result.liveModels.contains("gemini-2.5-flash-native-audio-preview-12-2025"))
        assertFalse(result.liveModels.contains("gemini-2.0-flash-live-001"))
        assertFalse(result.liveModels.contains("text-embedding-004"))

        assertEquals("gemini-3.8-flash", result.restModels[0])
        assertEquals("gemini-3.5-flash", result.restModels[1])
        assertEquals("gemini-3.5-flash-lite", result.restModels[2])
        assertFalse(result.restModels.contains("gemini-2.5-flash"))
        assertFalse(result.restModels.contains("gemini-2.0-flash"))
        assertFalse(result.restModels.contains("text-embedding-004"))
    }

    @Test
    fun modelsUrlIncludesPageSize1000() {
        assertTrue(AppConstants.GEMINI_MODELS_URL.endsWith("/v1beta/models?pageSize=1000"))
    }

    @Test
    fun scoreRulesPenalizeDeprecatedAndTranslateModels() {
        assertTrue(GeminiModelDiscovery.liveModelScore("gemini-live-1") > GeminiModelDiscovery.liveModelScore("gemini-4-live"))
        assertTrue(GeminiModelDiscovery.liveModelScore("gemini-4-live") > GeminiModelDiscovery.liveModelScore("gemini-3.8-live"))
        assertTrue(GeminiModelDiscovery.liveModelScore("gemini-3.8-live") > GeminiModelDiscovery.liveModelScore("gemini-3.1-flash-live-preview"))
        assertTrue(GeminiModelDiscovery.liveModelScore("gemini-3.1-flash-live-preview") > GeminiModelDiscovery.liveModelScore("gemini-next-live"))
        assertEquals(150, GeminiModelDiscovery.liveModelScore("gemini-3.8-live"))
        assertEquals(120, GeminiModelDiscovery.liveModelScore("gemini-3.1-flash-live-preview"))
        assertTrue(GeminiModelDiscovery.liveModelScore("gemini-next-live") > GeminiModelDiscovery.liveModelScore("gemini-live-transcribe"))
        assertTrue(GeminiModelDiscovery.liveModelScore("gemini-live-1") > GeminiModelDiscovery.liveModelScore("gemini-2.5-flash-native-audio-preview-12-2025"))

        assertTrue(GeminiModelDiscovery.restModelScore("gemini-3.8-flash") > GeminiModelDiscovery.restModelScore("gemini-3.5-flash"))
        assertTrue(GeminiModelDiscovery.restModelScore("gemini-3.5-flash") > GeminiModelDiscovery.restModelScore("gemini-3.5-flash-lite"))
        assertTrue(GeminiModelDiscovery.restModelScore("gemini-3.5-flash-lite") > GeminiModelDiscovery.restModelScore("gemini-4.0-flash"))
        assertTrue(GeminiModelDiscovery.restModelScore("gemini-4.0-flash") > GeminiModelDiscovery.restModelScore("gemini-2.5-flash"))
        assertTrue(GeminiModelDiscovery.restModelScore("gemini-2.5-flash") < 0)
    }

    @Test
    fun fallsBackGracefullyToActiveGaDefaultsOnMalformedOrEmptyJson() {
        val malformed = GeminiModelDiscovery.parseModelsResponse("{invalid json")
        assertEquals(0, malformed.discoveredLiveCount)
        assertEquals(
            listOf(
                "gemini-live-1",
                "gemini-4-live",
                "gemini-3.8-live",
                "gemini-3.1-flash-live-preview"
            ),
            malformed.liveModels
        )
        assertEquals(listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-3.5-flash"), malformed.restModels)

        val empty = GeminiModelDiscovery.parseModelsResponse("""{"models":[]}""")
        assertEquals(0, empty.discoveredLiveCount)
        assertEquals(AppConstants.LIVE_FALLBACK_MODELS, empty.liveModels)
        assertEquals(AppConstants.REST_FALLBACK_MODELS, empty.restModels)
    }

    @Test
    fun classifiesHttpErrorsAndRedactsErrorMessages() {
        val err401 = GeminiModelDiscovery.httpErrorToVoiceError(401, "gemini-live-1", "Bad key AIzaSyD1234567890abcdefghijklmno")
        assertTrue(err401.isAuthError)
        assertFalse(err401.isRetryable)
        assertTrue(err401.message.contains("gemini-live-1"))
        assertFalse(err401.message.contains("AIzaSyD1234567890"))

        val err403 = GeminiModelDiscovery.httpErrorToVoiceError(403)
        assertTrue(err403.isAuthError)
        assertFalse(err403.isRetryable)

        val err404 = GeminiModelDiscovery.httpErrorToVoiceError(404, "gemini-3.8-flash", "models/gemini-3.8-flash is not found")
        assertEquals(404, err404.httpCode)
        assertTrue(err404.isRetryable)
        assertTrue(err404.message.contains("gemini-3.8-flash"))

        val err429 = GeminiModelDiscovery.httpErrorToVoiceError(429)
        assertTrue(err429.isQuotaError)
        assertTrue(err429.isRetryable)

        val parsed = GeminiModelDiscovery.extractErrorMessage(
            """{"error":{"code":404,"message":"Model not found for key=secret123"}}"""
        )
        assertTrue(parsed!!.contains("Model not found"))
        assertFalse(parsed.contains("secret123"))
    }
}
