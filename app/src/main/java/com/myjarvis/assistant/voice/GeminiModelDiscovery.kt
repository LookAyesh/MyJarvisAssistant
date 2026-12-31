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
    private val deprecatedPrefixRegex = Regex("^gemini-(?:2\\.5|2\\.0|1\\.5)(?:-|$)", RegexOption.IGNORE_CASE)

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
                    val detail = extractErrorMessage(body)
                    SafeLogger.w("Discovery", "GET /v1beta/models failed HTTP $code: ${detail.orEmpty()}")
                    return@withContext ModelDiscoveryResult.Error(
                        httpErrorToVoiceError(code, modelName = "models", detail = detail)
                    )
                }
                val parsed = parseModelsResponse(body)
                SafeLogger.i(
                    "Discovery",
                    "Discovered ${parsed.discoveredLiveCount} live models; topLive=${parsed.liveModels.firstOrNull()}, topRest=${parsed.restModels.firstOrNull()}"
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

        val rawLiveCandidates = parsedList.filter { model ->
            model.supportedMethods.any { it.equals("bidiGenerateContent", ignoreCase = true) }
        }
        val activeLiveCandidates = rawLiveCandidates.filterNot { isDeprecatedModel(it.name) }
        val livePool = if (activeLiveCandidates.isNotEmpty()) activeLiveCandidates else rawLiveCandidates
        val liveDiscovered = livePool
            .sortedWith(
                compareByDescending<DiscoveredModel> { liveModelScore(it.name) }
                    .thenByDescending { dateScore(it.name) }
                    .thenBy { it.name }
            )
            .map { it.name }

        val rawRestCandidates = parsedList.filter { model ->
            model.supportedMethods.any { it.equals("generateContent", ignoreCase = true) } &&
                model.name.contains("gemini", ignoreCase = true) &&
                !model.name.contains("embedding", ignoreCase = true) &&
                !model.name.contains("imagen", ignoreCase = true) &&
                !model.name.contains("veo", ignoreCase = true)
        }
        val activeRestCandidates = rawRestCandidates.filterNot { isDeprecatedModel(it.name) }
        val restPool = if (activeRestCandidates.isNotEmpty()) activeRestCandidates else rawRestCandidates
        val restDiscovered = restPool
            .sortedWith(
                compareByDescending<DiscoveredModel> { restModelScore(it.name) }
                    .thenByDescending { dateScore(it.name) }
                    .thenBy { it.name }
            )
            .map { it.name }

        val mergedLive = (liveDiscovered + AppConstants.LIVE_FALLBACK_MODELS).distinct()
        val mergedRest = (restDiscovered + AppConstants.REST_FALLBACK_MODELS).distinct()

        return DiscoveredModels(
            liveModels = mergedLive,
            restModels = mergedRest,
            discoveredLiveCount = liveDiscovered.size
        )
    }

    fun extractErrorMessage(responseBody: String?): String? {
        if (responseBody.isNullOrBlank()) return null
        val raw = try {
            val root = JSONObject(responseBody)
            root.optJSONObject("error")?.optString("message")?.trim()
                ?: root.optString("message").trim()
        } catch (_: Throwable) {
            responseBody.trim()
        }
        if (raw.isBlank()) return null
        return SafeLogger.redact(raw.replace(Regex("\\s+"), " ").take(220))
    }

    fun httpErrorToVoiceError(
        code: Int,
        modelName: String? = null,
        detail: String? = null
    ): VoiceError {
        val cleanModel = modelName?.removePrefix("models/")?.trim()?.takeIf { it.isNotEmpty() }
        val modelTag = if (cleanModel != null) " [$cleanModel]" else ""
        val cleanDetail = detail?.let { SafeLogger.redact(it.trim()) }?.takeIf { it.isNotEmpty() }?.take(220)
        val suffix = if (cleanDetail != null) " — $cleanDetail" else ""

        return when (code) {
            401, 403 -> VoiceError(
                title = "Invalid API Key ($code)",
                message = "Gemini rejected your API key$modelTag. Double-check it in Setup or Settings.$suffix",
                httpCode = code,
                isAuthError = true,
                isRetryable = false
            )
            404 -> VoiceError(
                title = "Model Not Found (404)",
                message = "Requested Gemini model$modelTag was not found or is deprecated.$suffix",
                httpCode = code,
                isRetryable = true
            )
            429 -> VoiceError(
                title = "Quota / Rate Limit (429)",
                message = "API quota reached$modelTag. Switching to fallback or retry in a moment.$suffix",
                httpCode = code,
                isQuotaError = true,
                isRetryable = true
            )
            in 500..599 -> VoiceError(
                title = "Gemini Service Busy ($code)",
                message = "Temporary server issue$modelTag. Retrying safely…$suffix",
                httpCode = code,
                isRetryable = true
            )
            else -> VoiceError(
                title = "Connection Error ($code)",
                message = "Unable to connect to Gemini API (HTTP $code)$modelTag.$suffix",
                httpCode = code,
                isRetryable = code >= 500 || code == 408
            )
        }
    }

    internal fun isDeprecatedModel(name: String): Boolean {
        val lower = name.trim().lowercase()
        return deprecatedPrefixRegex.containsMatchIn(lower) ||
            lower.contains("2025")
    }

    internal fun liveModelScore(name: String): Int {
        val lower = name.trim().lowercase()
        var score = 0
        val isExplicitPreview = lower == "gemini-3.1-flash-live-preview" ||
            lower.startsWith("gemini-3.1-flash-live-preview-")
        when {
            lower == "gemini-live-1" || lower.startsWith("gemini-live-1-") -> score += 200
            lower == "gemini-4-live" || lower.startsWith("gemini-4-live-") -> score += 160
            lower == "gemini-3.8-live" || lower.startsWith("gemini-3.8-live-") -> score += 150
            isExplicitPreview -> score += 120
            lower.contains("live") -> score += 100
        }
        if (lower.contains("translate") || lower.contains("transcribe")) {
            score -= 100
        }
        if (lower.contains("2.0") || lower.contains("2.5") || lower.contains("2025") ||
            (!isExplicitPreview && lower.contains("preview"))
        ) {
            score -= 50
        }
        return score
    }

    internal fun restModelScore(name: String): Int {
        val lower = name.trim().lowercase()
        var score = 0
        when {
            lower.contains("3.8-flash") -> score += 200
            lower.contains("3.5-flash-lite") -> score += 170
            lower.contains("3.5-flash") -> score += 180
            (lower.contains("3.") || lower.contains("4.")) && lower.contains("flash") -> score += 150
            lower.contains("flash") -> score += 60
            lower.contains("pro") -> score += 40
        }
        if (lower.contains("2.5") || lower.contains("2.0") || lower.contains("1.5")) {
            score -= 100
        }
        if (lower.contains("preview") || lower.contains("exp")) {
            score -= 10
        }
        if (lower.contains("audio") || lower.contains("tts") || lower.contains("image")) {
            score -= 30
        }
        return score
    }

    private fun dateScore(name: String): Int {
        val match = dateSuffixRegex.find(name) ?: return 0
        val month = match.groupValues[1].toIntOrNull() ?: 0
        val year = match.groupValues[2].toIntOrNull() ?: 0
        return year * 100 + month
    }
}
