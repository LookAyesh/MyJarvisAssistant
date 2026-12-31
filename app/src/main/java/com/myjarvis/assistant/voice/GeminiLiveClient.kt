package com.myjarvis.assistant.voice

import android.util.Base64
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SafeLogger
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

interface GeminiLiveListener {
    fun onConnected()
    fun onEvent(event: LiveServerEvent)
    fun onFailure(error: VoiceError, canFallbackToRest: Boolean)
    fun onClosed(code: Int, reason: String)
}

/**
 * WebSocket client for Gemini Live BidiGenerateContent API.
 * Prefers x-goog-api-key header auth; if upgrade fails with 401/403/404, retries once
 * with ?key=<encodedKey> while SafeLogger redacts query parameters and API keys.
 */
class GeminiLiveClient(
    private val httpClient: OkHttpClient
) {
    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    var isConnected: Boolean = false
        private set

    fun connect(
        apiKey: String,
        modelName: String,
        systemInstruction: String,
        voiceName: String,
        includeScreenTools: Boolean = true,
        includeWebTools: Boolean = true,
        listener: GeminiLiveListener
    ) {
        disconnect()
        openSocket(
            apiKey = apiKey.trim(),
            modelName = modelName.removePrefix("models/").trim(),
            systemInstruction = systemInstruction,
            voiceName = voiceName,
            includeScreenTools = includeScreenTools,
            includeWebTools = includeWebTools,
            useQueryKey = false,
            listener = listener
        )
    }

    private fun openSocket(
        apiKey: String,
        modelName: String,
        systemInstruction: String,
        voiceName: String,
        includeScreenTools: Boolean,
        includeWebTools: Boolean,
        useQueryKey: Boolean,
        listener: GeminiLiveListener
    ) {
        val wsUrl = if (useQueryKey) {
            val encodedKey = URLEncoder.encode(apiKey, StandardCharsets.UTF_8.name())
            "${AppConstants.GEMINI_LIVE_WS_URL}?key=$encodedKey"
        } else {
            AppConstants.GEMINI_LIVE_WS_URL
        }

        val requestBuilder = Request.Builder().url(wsUrl)
        if (!useQueryKey) {
            requestBuilder.addHeader(AppConstants.HEADER_API_KEY, apiKey)
        }
        val request = requestBuilder.build()

        webSocket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    isConnected = true
                    SafeLogger.i(
                        "LiveWS",
                        "Connected using model=$modelName auth=${if (useQueryKey) "query" else "header"}"
                    )
                    val setupMsg = GeminiLiveProtocol.buildSetupMessage(
                        modelName = modelName,
                        systemInstruction = systemInstruction,
                        voiceName = voiceName,
                        includeScreenTools = includeScreenTools,
                        includeWebTools = includeWebTools
                    )
                    webSocket.send(setupMsg)
                    listener.onConnected()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleIncomingJson(text, listener)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    val utf8 = bytes.string(StandardCharsets.UTF_8)
                    handleIncomingJson(utf8, listener)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    isConnected = false
                    SafeLogger.i("LiveWS", "Closed code=$code reason=${SafeLogger.redact(reason)}")
                    listener.onClosed(code, reason)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    isConnected = false
                    val httpCode = response?.code
                    val errBody = runCatching { response?.body?.string().orEmpty() }.getOrDefault("")
                    val detail = GeminiModelDiscovery.extractErrorMessage(errBody)
                    SafeLogger.w(
                        "LiveWS",
                        "WebSocket failure model=$modelName code=${httpCode ?: -1} auth=${if (useQueryKey) "query" else "header"} err=${t.javaClass.simpleName} ${detail.orEmpty()}"
                    )

                    // Retry once with ?key= if header-based upgrade returned 401/403/404.
                    if (!useQueryKey && (httpCode == 401 || httpCode == 403 || httpCode == 404)) {
                        SafeLogger.i("LiveWS", "Retrying WS upgrade once with query-key auth for model=$modelName")
                        openSocket(
                            apiKey = apiKey,
                            modelName = modelName,
                            systemInstruction = systemInstruction,
                            voiceName = voiceName,
                            includeScreenTools = includeScreenTools,
                            includeWebTools = includeWebTools,
                            useQueryKey = true,
                            listener = listener
                        )
                        return
                    }

                    val voiceError = if (httpCode != null) {
                        GeminiModelDiscovery.httpErrorToVoiceError(
                            code = httpCode,
                            modelName = modelName,
                            detail = detail
                        )
                    } else {
                        VoiceError(
                            title = "Live Connection Lost",
                            message = "Unable to maintain real-time audio link [$modelName] (${t.javaClass.simpleName}).",
                            isRetryable = true
                        )
                    }
                    val fallback = httpCode == 429 || httpCode == 404 || httpCode in 500..599
                    listener.onFailure(voiceError, canFallbackToRest = fallback)
                }
            }
        )
    }

    private fun handleIncomingJson(json: String, listener: GeminiLiveListener) {
        val events = GeminiLiveProtocol.parseServerMessage(json) { b64 ->
            Base64.decode(b64, Base64.DEFAULT)
        }
        events.forEach(listener::onEvent)
    }

    fun sendPcmAudio(pcmBytes: ByteArray, length: Int = pcmBytes.size): Boolean {
        val ws = webSocket ?: return false
        if (!isConnected) return false
        val payloadBytes = if (length == pcmBytes.size) pcmBytes else pcmBytes.copyOf(length)
        val b64 = Base64.encodeToString(payloadBytes, Base64.NO_WRAP)
        return ws.send(GeminiLiveProtocol.buildAudioChunkMessage(b64))
    }

    fun sendVideoFrame(jpegBase64: String): Boolean {
        val ws = webSocket ?: return false
        if (!isConnected || jpegBase64.isBlank()) return false
        return ws.send(GeminiLiveProtocol.buildVideoFrameMessage(jpegBase64))
    }

    fun sendClientTurn(text: String, jpegBase64: String? = null): Boolean {
        val ws = webSocket ?: return false
        if (!isConnected) return false
        return ws.send(GeminiLiveProtocol.buildClientTurnMessage(text, jpegBase64))
    }

    fun sendToolResponse(callId: String, name: String, responseObj: JSONObject): Boolean {
        val ws = webSocket ?: return false
        if (!isConnected) return false
        return ws.send(GeminiLiveProtocol.buildToolResponseMessage(callId, name, responseObj))
    }

    fun disconnect() {
        isConnected = false
        val ws = webSocket
        webSocket = null
        ws?.close(1000, "Session stopped")
    }
}
