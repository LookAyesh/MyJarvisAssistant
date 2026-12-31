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
import java.nio.charset.StandardCharsets

interface GeminiLiveListener {
    fun onConnected()
    fun onEvent(event: LiveServerEvent)
    fun onFailure(error: VoiceError, canFallbackToRest: Boolean)
    fun onClosed(code: Int, reason: String)
}

/**
 * WebSocket client for Gemini Live BidiGenerateContent API.
 * Authenticates via x-goog-api-key header (no ?key= query param in URL or logs).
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
        val request = Request.Builder()
            .url(AppConstants.GEMINI_LIVE_WS_URL)
            .addHeader(AppConstants.HEADER_API_KEY, apiKey.trim())
            .build()

        webSocket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    isConnected = true
                    SafeLogger.i("LiveWS", "Connected using model=$modelName")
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
                    SafeLogger.w(
                        "LiveWS",
                        "WebSocket failure code=${httpCode ?: -1} err=${t.javaClass.simpleName}"
                    )
                    val voiceError = if (httpCode != null) {
                        GeminiModelDiscovery.httpErrorToVoiceError(httpCode)
                    } else {
                        VoiceError(
                            title = "Live Connection Lost",
                            message = "Unable to maintain real-time audio link (${t.javaClass.simpleName}).",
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
