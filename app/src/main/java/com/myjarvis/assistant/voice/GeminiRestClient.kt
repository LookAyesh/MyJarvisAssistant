package com.myjarvis.assistant.voice

import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SafeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

sealed class RestStreamEvent {
    data class TextDelta(val text: String) : RestStreamEvent()
    data object Done : RestStreamEvent()
    data class Error(val error: VoiceError) : RestStreamEvent()
}

/**
 * Fallback streaming REST client calling streamGenerateContent?alt=sse with x-goog-api-key header.
 * Also used for PDF / document summarization and non-Live text/vision prompts.
 */
class GeminiRestClient(private val httpClient: OkHttpClient) {

    fun streamGenerateContent(
        apiKey: String,
        modelName: String,
        systemInstruction: String,
        promptText: String,
        jpegBase64: String? = null
    ): Flow<RestStreamEvent> = flow {
        val cleanModel = modelName.removePrefix("models/")
        val url = "${AppConstants.GEMINI_API_BASE_URL}/v1beta/models/$cleanModel:streamGenerateContent?alt=sse"

        val parts = JSONArray()
        if (!jpegBase64.isNullOrBlank()) {
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", jpegBase64)
                )
            )
        }
        parts.put(JSONObject().put("text", promptText))

        val payload = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction))
                )
            )
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", parts)
                )
            )
            .toString()

        val request = Request.Builder()
            .url(url)
            .addHeader(AppConstants.HEADER_API_KEY, apiKey.trim())
            .addHeader("Accept", "text/event-stream")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                    val detail = GeminiModelDiscovery.extractErrorMessage(errBody)
                    SafeLogger.w(
                        "RestClient",
                        "HTTP ${response.code} for model=$cleanModel: ${detail.orEmpty()}"
                    )
                    emit(
                        RestStreamEvent.Error(
                            GeminiModelDiscovery.httpErrorToVoiceError(
                                code = response.code,
                                modelName = cleanModel,
                                detail = detail
                            )
                        )
                    )
                    return@flow
                }
                val source = response.body?.source()
                if (source == null) {
                    emit(RestStreamEvent.Done)
                    return@flow
                }
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    val delta = extractTextDelta(data)
                    if (delta.isNotEmpty()) {
                        emit(RestStreamEvent.TextDelta(delta))
                    }
                }
                emit(RestStreamEvent.Done)
            }
        } catch (e: IOException) {
            emit(
                RestStreamEvent.Error(
                    VoiceError(
                        title = "Connection Lost",
                        message = "REST stream interrupted. Check your internet connection.",
                        isRetryable = true
                    )
                )
            )
        } catch (t: Throwable) {
            SafeLogger.w("RestClient", "Stream error: ${t.javaClass.simpleName}")
            emit(
                RestStreamEvent.Error(
                    VoiceError(
                        title = "Request Failed",
                        message = "Unable to generate response right now.",
                        isRetryable = true
                    )
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun extractTextDelta(jsonStr: String): String {
        return try {
            val obj = JSONObject(jsonStr)
            val candidates = obj.optJSONArray("candidates") ?: return ""
            val first = candidates.optJSONObject(0) ?: return ""
            val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                sb.append(parts.optJSONObject(i)?.optString("text").orEmpty())
            }
            sb.toString()
        } catch (_: Throwable) {
            ""
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
