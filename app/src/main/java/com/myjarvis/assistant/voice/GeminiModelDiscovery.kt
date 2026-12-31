package com.myjarvis.assistant.voice

import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SafeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

data class DiscoveredModel(
    val name: String,
    val displayName: String,
    val supportedMethods: Set<String>
)

data class DiscoveredModels(
    val liveModels: List<String>,
    val restModels: List<String>,
    val discoveredLiveCount: Int
)

sealed class ModelDiscoveryResult {
    data class Success(val models: DiscoveredModels) : ModelDiscoveryResult()
    data class Error(val error: VoiceError) : ModelDiscoveryResult()
}

/**
 * Dynamic Gemini model discovery via GET /v1beta/models using x-goog-api-key header.
 * Pure parsing logic is isolated so it can be unit-tested cleanly on the JVM.
 */
object GeminiModelDiscovery {
    private val dateSuffixRegex = Regex("(\\d{2})-(\\d{4})")

    suspend fun discover(
        client: OkHttpClient,
        apiKey: String
    ): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(AppConstants.GEMINI_MODELS_URL)
            .addHeader(AppConstants.HEADER_API_KEY, apiKey.trim())
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val code = response.code
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext ModelDiscoveryResult.Error(httpErrorToVoiceError(code))
                }
                val parsed = parseModelsResponse(body)
                SafeLogger.i(
                    "Discovery",
                    "Discovered ${parsed.discoveredLiveCount} live models; top=${parsed.liveModels.firstOrNull()}"
                )
                ModelDiscoveryResult.Success(parsed)
            }
        } catch (e: IOException) {
            ModelDiscoveryResult.Error(
                VoiceError(
                    title = "Network Unavailable",
                    message = "Could not reach Gemini API. Check your internet connection.",
                    isRetryable = true
                )
            )
        } catch (t: Throwable) {
            SafeLogger.w("Discovery", "Model discovery failed: ${t.javaClass.simpleName}")
            ModelDiscoveryResult.Error(
                VoiceError(
                    title = "Model Discovery Error",
                    message = "Falling back to default live model list.",
                    isRetryable = true
                )
            )
        }
    }

    fun parseModelsResponse(jsonString: String): DiscoveredModels {
        val parsedList = mutableListOf<DiscoveredModel>()
        try {
            val root = JSONObject(jsonString)
            val arr = root.optJSONArray("models")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawName = obj.optString("name").removePrefix("models/").trim()
                    if (rawName.isBlank()) continue
                    val display = obj.optString("displayName", rawName)
                    val methodsJson = obj.optJSONArray("supportedGenerationMethods")
                    val methods = mutableSetOf<String>()
                    if (methodsJson != null) {
                        for (j in 0 until methodsJson.length()) {
                            val m = methodsJson.optString(j).trim()
                            if (m.isNotEmpty()) methods.add(m)
                        }
                    }
                    parsedList.add(DiscoveredModel(rawName, display, methods))
                }
            }
        } catch (_: Throwable) {
            // Invalid JSON gracefully falls back to curated defaults below.
        }

        val liveDiscovered = parsedList
            .filter { model ->
                model.supportedMethods.any { it.equals("bidiGenerateContent", ignoreCase = true) }
            }
            .sortedWith(compareByDescending<DiscoveredModel> { liveModelScore(it.name) }
                .thenByDescending { dateScore(it.name) }
                .thenBy { it.name })
            .map { it.name }

        val restDiscovered = parsedList
            .filter { model ->
                model.supportedMethods.any { it.equals("generateContent", ignoreCase = true) } &&
                    model.name.contains("gemini", ignoreCase = true) &&
                    !model.name.contains("embedding", ignoreCase = true) &&
                    !model.name.contains("imagen", ignoreCase = true) &&
                    !model.name.contains("veo", ignoreCase = true)
            }
            .sortedWith(compareByDescending<DiscoveredModel> { restModelScore(it.name) }
                .thenByDescending { dateScore(it.name) }
                .thenBy { it.name })
            .map { it.name }

        val mergedLive = (liveDiscovered + AppConstants.LIVE_FALLBACK_MODELS).distinct()
        val mergedRest = (restDiscovered + AppConstants.REST_FALLBACK_MODELS).distinct()

        return DiscoveredModels(
            liveModels = mergedLive,
            restModels = mergedRest,
            discoveredLiveCount = liveDiscovered.size
        )
    }

    fun httpErrorToVoiceError(code: Int): VoiceError {
        return when (code) {
            401, 403 -> VoiceError(
                title = "Invalid API Key ($code)",
                message = "Gemini rejected your API key. Double-check it in Setup or Settings.",
                httpCode = code,
                isAuthError = true,
                isRetryable = false
            )
            429 -> VoiceError(
                title = "Quota / Rate Limit (429)",
                message = "Live API quota reached. Switching to fallback or retry in a moment.",
                httpCode = code,
                isQuotaError = true,
                isRetryable = true
            )
            in 500..599 -> VoiceError(
                title = "Gemini Service Busy ($code)",
                message = "Temporary server issue. Retrying safely…",
                httpCode = code,
                isRetryable = true
            )
            else -> VoiceError(
                title = "Connection Error ($code)",
                message = "Unable to connect to Gemini API (HTTP $code).",
                httpCode = code,
                isRetryable = code >= 500 || code == 408
            )
        }
    }

    private fun liveModelScore(name: String): Int {
        val lower = name.lowercase()
        var score = 0
        if (lower.contains("native-audio")) score += 100
        if (lower.contains("2.5")) score += 40
        else if (lower.contains("2.0")) score += 25
        if (lower.contains("flash")) score += 20
        if (lower.contains("live")) score += 15
        if (lower.contains("thinking") || lower.contains("exp")) score -= 5
        return score
    }

    private fun restModelScore(name: String): Int {
        val lower = name.lowercase()
        var score = 0
        if (lower.contains("2.5-flash") && !lower.contains("lite")) score += 100
        else if (lower.contains("2.5-flash")) score += 85
        else if (lower.contains("2.0-flash")) score += 70
        else if (lower.contains("1.5-flash")) score += 50
        else if (lower.contains("pro")) score += 40
        if (lower.contains("preview") || lower.contains("exp")) score -= 5
        if (lower.contains("audio") || lower.contains("tts") || lower.contains("image")) score -= 30
        return score
    }

    private fun dateScore(name: String): Int {
        val match = dateSuffixRegex.find(name) ?: return 0
        val month = match.groupValues[1].toIntOrNull() ?: 0
        val year = match.groupValues[2].toIntOrNull() ?: 0
        return year * 100 + month
    }
}
