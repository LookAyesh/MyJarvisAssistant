package com.myjarvis.assistant.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import com.myjarvis.assistant.BuildConfig
import com.myjarvis.assistant.accessibility.AccessibilityBridge
import com.myjarvis.assistant.accessibility.ConfirmationGate
import com.myjarvis.assistant.accessibility.FastRouteResult
import com.myjarvis.assistant.accessibility.FastVoiceRouter
import com.myjarvis.assistant.accessibility.GestureExecutor
import com.myjarvis.assistant.accessibility.IntentFallbacks
import com.myjarvis.assistant.accessibility.PrivacyBlocklist
import com.myjarvis.assistant.accessibility.SafeToolExecutor
import com.myjarvis.assistant.accessibility.ScreenSnapshot
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.AudioOutputMode
import com.myjarvis.assistant.core.ConversationMemoryStore
import com.myjarvis.assistant.core.SafeLogger
import com.myjarvis.assistant.core.SecurePreferences
import com.myjarvis.assistant.core.SettingsRepository
import com.myjarvis.assistant.core.WebLookupTool
import com.myjarvis.assistant.overlay.FloatingPillService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.random.Random

/**
 * Central orchestrator for Gemini Live voice sessions, dynamic model discovery,
 * REST SSE fallback (on Live 429 / failure), AudioRoutingManager (speaker/earpiece/BT),
 * local FastVoiceRouter (~100ms), manual Live Eye continuous vision, barge-in control,
 * Banking Mode pause, encrypted short-term memory restore, and clean lifecycle release.
 */
class AssistantController(
    private val context: Context,
    private val securePreferences: SecurePreferences,
    private val settingsRepository: SettingsRepository,
    private val conversationMemoryStore: ConversationMemoryStore,
    private val accessibilityBridge: AccessibilityBridge,
    private val confirmationGate: ConfirmationGate
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Required for long-lived WebSocket / SSE
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val captureEngine = AudioCaptureEngine()
    private val playbackEngine = AudioPlaybackEngine()
    private val audioRoutingManager = AudioRoutingManager(context)
    private val fastVoiceRouter = FastVoiceRouter(confirmationGate)
    private val liveClient = GeminiLiveClient(httpClient)
    val restClient = GeminiRestClient(httpClient)
    val webLookupTool = WebLookupTool(httpClient)

    private val toolExecutor = SafeToolExecutor(
        context = context,
        bridge = accessibilityBridge,
        confirmationGate = confirmationGate,
        settingsRepository = settingsRepository,
        onManualSnapshot = ::handleCapturedSnapshot
    )

    private val _sessionState = MutableStateFlow(VoiceSessionState.IDLE)
    val sessionState: StateFlow<VoiceSessionState> = _sessionState.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _liveEyeEnabled = MutableStateFlow(false)
    val liveEyeEnabled: StateFlow<Boolean> = _liveEyeEnabled.asStateFlow()

    private val _liveEyePausedForPrivacy = MutableStateFlow(false)
    val liveEyePausedForPrivacy: StateFlow<Boolean> = _liveEyePausedForPrivacy.asStateFlow()

    private val _isUsingRestFallback = MutableStateFlow(false)
    val isUsingRestFallback: StateFlow<Boolean> = _isUsingRestFallback.asStateFlow()

    private val _activeModel = MutableStateFlow<String?>(null)
    val activeModel: StateFlow<String?> = _activeModel.asStateFlow()

    private val _error = MutableStateFlow<VoiceError?>(null)
    val error: StateFlow<VoiceError?> = _error.asStateFlow()

    private val _transcript = MutableStateFlow<List<TranscriptMessage>>(emptyList())
    val transcript: StateFlow<List<TranscriptMessage>> = _transcript.asStateFlow()

    private val _discoveredModels = MutableStateFlow<DiscoveredModels?>(null)
    val discoveredModels: StateFlow<DiscoveredModels?> = _discoveredModels.asStateFlow()

    private val nextMsgId = AtomicLong(1L)
    private var sessionJob: Job? = null
    private var restJob: Job? = null
    private var reconnectJob: Job? = null
    private var liveEyeJob: Job? = null
    private var userWantsActive = false
    private var reconnectAttempt = 0
    private var liveModelIndex = 0
    private var strongSpeechFrames = 0
    private var pendingGreeting = false
    private var activeAssistantBubbleId: Long? = null
    private var activeUserBubbleId: Long? = null

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun testApiKey(rawKey: String): ModelDiscoveryResult {
        val clean = rawKey.trim()
        if (clean.isEmpty()) {
            return ModelDiscoveryResult.Error(
                VoiceError(
                    title = "Empty API Key",
                    message = "Enter your Gemini API key from Google AI Studio first.",
                    isAuthError = true,
                    isRetryable = false
                )
            )
        }
        val result = GeminiModelDiscovery.discover(httpClient, clean)
        if (result is ModelDiscoveryResult.Success) {
            _discoveredModels.value = result.models
        }
        return result
    }

    fun toggleSession() {
        if (userWantsActive || _sessionState.value in listOf(
                VoiceSessionState.CONNECTING,
                VoiceSessionState.LISTENING,
                VoiceSessionState.THINKING,
                VoiceSessionState.SPEAKING
            )
        ) {
            stopSession()
        } else {
            startSession()
        }
    }

    fun startSession() {
        val apiKey = securePreferences.getApiKey()
        if (apiKey.isNullOrBlank()) {
            _error.value = VoiceError(
                title = "API Key Required",
                message = "Add your Gemini API key in Setup or Settings to start a live voice session.",
                isAuthError = true,
                isRetryable = false
            )
            _sessionState.value = VoiceSessionState.ERROR
            return
        }
        if (!hasMicPermission()) {
            _error.value = VoiceError(
                title = "Microphone Permission Needed",
                message = "Grant Microphone permission to talk with ${settingsRepository.current.assistantName}.",
                isRetryable = false
            )
            _sessionState.value = VoiceSessionState.ERROR
            return
        }
        if (!isNetworkAvailable()) {
            _error.value = VoiceError(
                title = "No Internet Connection",
                message = "Connect to Wi-Fi or mobile data and try again.",
                isRetryable = true
            )
            _sessionState.value = VoiceSessionState.ERROR
            return
        }

        _error.value = null
        _isUsingRestFallback.value = false
        userWantsActive = true
        reconnectAttempt = 0
        liveModelIndex = 0
        pendingGreeting = settingsRepository.current.startupGreeting
        toolExecutor.resetActionBudget()
        _sessionState.value = VoiceSessionState.CONNECTING

        startVoiceForegroundService()

        sessionJob?.cancel()
        sessionJob = scope.launch {
            val models = _discoveredModels.value ?: run {
                when (val res = GeminiModelDiscovery.discover(httpClient, apiKey)) {
                    is ModelDiscoveryResult.Success -> {
                        _discoveredModels.value = res.models
                        res.models
                    }
                    is ModelDiscoveryResult.Error -> {
                        if (res.error.isAuthError) {
                            failStop(res.error)
                            return@launch
                        }
                        DiscoveredModels(
                            liveModels = AppConstants.LIVE_FALLBACK_MODELS,
                            restModels = AppConstants.REST_FALLBACK_MODELS,
                            discoveredLiveCount = 0
                        )
                    }
                }
            }
            if (!userWantsActive) return@launch
            connectLiveAttempt(apiKey, models)
        }
    }

    private fun connectLiveAttempt(apiKey: String, models: DiscoveredModels) {
        val candidate = models.liveModels.getOrElse(liveModelIndex) {
            AppConstants.LIVE_FALLBACK_MODELS.first()
        }
        _activeModel.value = candidate
        _sessionState.value = VoiceSessionState.CONNECTING

        val settings = settingsRepository.current
        val sysPrompt = SystemPromptBuilder.build(settings)

        liveClient.connect(
            apiKey = apiKey,
            modelName = candidate,
            systemInstruction = sysPrompt,
            voiceName = settings.selectedVoice,
            includeScreenTools = BuildConfig.ENABLE_SCREEN_CONTROL,
            includeWebTools = settings.liveWebLookupEnabled,
            listener = object : GeminiLiveListener {
                override fun onConnected() {
                    reconnectAttempt = 0
                }

                override fun onEvent(event: LiveServerEvent) {
                    scope.launch { handleLiveEvent(event) }
                }

                override fun onFailure(error: VoiceError, canFallbackToRest: Boolean) {
                    scope.launch {
                        handleLiveFailure(apiKey, models, error, canFallbackToRest)
                    }
                }

                override fun onClosed(code: Int, reason: String) {
                    scope.launch {
                        if (userWantsActive && code != 1000 && !_isUsingRestFallback.value) {
                            val currentModel = _activeModel.value
                            val reasonTrimmed = reason.trim()
                            val reasonRedacted = SafeLogger.redact(reasonTrimmed)
                            val reasonSuffix = reasonRedacted
                                .takeIf { it.isNotEmpty() }
                                ?.let { ": $it" }
                                .orEmpty()
                            val closeError = VoiceError(
                                title = "Connection Closed",
                                message = "Live session ended unexpectedly (code $code)$reasonSuffix.",
                                isRetryable = true
                            )
                            val lowerReason = reasonTrimmed.lowercase()
                            val shouldRotateModel = code == 1011 ||
                                code == 1007 ||
                                lowerReason.contains("quota") ||
                                lowerReason.contains("exceeded") ||
                                lowerReason.contains("not found")

                            if (shouldRotateModel) {
                                captureEngine.stop()
                                playbackEngine.flushAndInterrupt()
                                if (liveModelIndex + 1 < models.liveModels.size) {
                                    liveModelIndex++
                                    reconnectAttempt = 0
                                    val nextModel = models.liveModels[liveModelIndex]
                                    SafeLogger.i(
                                        "Assistant",
                                        "Rotating Live model from $currentModel to $nextModel (code=$code)"
                                    )
                                    _error.value = closeError.copy(
                                        message = "Live model $currentModel closed (code $code)$reasonSuffix. Trying $nextModel…"
                                    )
                                    connectLiveAttempt(apiKey, models)
                                } else {
                                    enterRestFallback(closeError)
                                }
                                return@launch
                            }

                            scheduleReconnectOrFallback(
                                apiKey = apiKey,
                                models = models,
                                error = closeError,
                                canFallbackToRest = true
                            )
                        }
                    }
                }
            }
        )
    }

    private fun handleLiveEvent(event: LiveServerEvent) {
        if (!userWantsActive) return
        when (event) {
            LiveServerEvent.SetupComplete -> {
                _sessionState.value = VoiceSessionState.LISTENING
                _error.value = null
                audioRoutingManager.applyForSessionStart(settingsRepository.current.audioOutputMode)
                startAudioPipeline()
                if (_liveEyeEnabled.value) {
                    startLiveEyeLoop()
                }
                val memoryContext = conversationMemoryStore.formatRestoreContext()
                if (pendingGreeting) {
                    pendingGreeting = false
                    val name = settingsRepository.current.assistantName
                    val greetingPrompt = if (memoryContext != null) {
                        "$memoryContext\n\nGreet the user very briefly (1 short sentence) as $name and continue ready to help."
                    } else {
                        "Give a very brief, natural 1-sentence greeting introducing yourself as $name and asking how you can help."
                    }
                    liveClient.sendClientTurn(greetingPrompt)
                } else if (memoryContext != null) {
                    liveClient.sendClientTurn(
                        "$memoryContext\n\nBriefly acknowledge silently and wait for the user's next utterance."
                    )
                }
            }

            is LiveServerEvent.AudioChunk -> {
                if (_sessionState.value != VoiceSessionState.SPEAKING) {
                    _sessionState.value = VoiceSessionState.SPEAKING
                    activeUserBubbleId = null
                }
                playbackEngine.enqueue(event.pcmBytes)
            }

            is LiveServerEvent.InputTranscript -> {
                toolExecutor.resetActionBudget()
                appendOrUpdateBubble(TranscriptRole.USER, event.text)
                if (BuildConfig.ENABLE_SCREEN_CONTROL && accessibilityBridge.getService() != null) {
                    runFastPath(event.text)
                }
            }

            is LiveServerEvent.OutputTranscript -> {
                appendOrUpdateBubble(TranscriptRole.ASSISTANT, event.text)
            }

            LiveServerEvent.Interrupted -> {
                playbackEngine.flushAndInterrupt()
                persistActiveBubbles()
                activeAssistantBubbleId = null
                _sessionState.value = VoiceSessionState.LISTENING
            }

            LiveServerEvent.TurnComplete -> {
                persistActiveBubbles()
                activeAssistantBubbleId = null
                activeUserBubbleId = null
                if (userWantsActive) {
                    _sessionState.value = VoiceSessionState.LISTENING
                }
            }

            is LiveServerEvent.ToolCallEvent -> {
                _sessionState.value = VoiceSessionState.THINKING
                scope.launch {
                    for (call in event.calls) {
                        val result = dispatchToolCall(call.name, call.args)
                        liveClient.sendToolResponse(call.id, call.name, result)
                        appendSystemNote("Tool ${call.name}: ${result.optString("status")}")
                    }
                }
            }

            is LiveServerEvent.ErrorEvent -> {
                val err = GeminiModelDiscovery.httpErrorToVoiceError(event.code ?: 500)
                    .copy(message = event.message.ifBlank { "Live session returned an error." })
                if (event.code == 429) {
                    _isUsingRestFallback.value = true
                    appendSystemNote("Live quota reached (429). Switched to REST text streaming fallback.")
                }
                _error.value = err
            }
        }
    }

    private suspend fun dispatchToolCall(name: String, args: JSONObject): JSONObject {
        if (name == "lookup_web" || name == "lookup_news" || name == "lookup_wiki") {
            if (!settingsRepository.current.liveWebLookupEnabled) {
                return JSONObject()
                    .put("status", "blocked")
                    .put("reason", "Live Web Lookup is disabled in Settings.")
            }
            return when (name) {
                "lookup_web" -> webLookupTool.lookupWeb(args.optString("query"))
                "lookup_news" -> webLookupTool.lookupNews(
                    query = args.optString("query", "top news"),
                    lang = args.optString("lang", defaultLookupLang()),
                    region = args.optString("region", "IN")
                )
                "lookup_wiki" -> webLookupTool.lookupWiki(
                    title = args.optString("title"),
                    lang = args.optString("lang", defaultLookupLang())
                )
                else -> JSONObject().put("status", "error").put("reason", "Unknown web tool")
            }
        }
        return toolExecutor.execute(name, args)
    }

    private fun defaultLookupLang(): String {
        return when (settingsRepository.current.languagePreference) {
            com.myjarvis.assistant.core.LanguagePreference.HINDI -> "hi"
            else -> "en"
        }
    }

    private fun handleLiveFailure(
        apiKey: String,
        models: DiscoveredModels,
        error: VoiceError,
        canFallbackToRest: Boolean
    ) {
        if (!userWantsActive) return
        if (error.isAuthError) {
            failStop(error)
            return
        }
        // Try next live model candidate before backing off.
        if (error.httpCode == 404 && liveModelIndex + 1 < models.liveModels.size) {
            liveModelIndex++
            connectLiveAttempt(apiKey, models)
            return
        }
        scheduleReconnectOrFallback(apiKey, models, error, canFallbackToRest)
    }

    private fun scheduleReconnectOrFallback(
        apiKey: String,
        models: DiscoveredModels,
        error: VoiceError,
        canFallbackToRest: Boolean
    ) {
        captureEngine.stop()
        playbackEngine.flushAndInterrupt()

        if (error.isQuotaError && canFallbackToRest) {
            enterRestFallback(error)
            return
        }

        if (reconnectAttempt < AppConstants.MAX_RECONNECT_ATTEMPTS && isNetworkAvailable()) {
            val expDelay = min(
                AppConstants.INITIAL_BACKOFF_MS * (1L shl reconnectAttempt),
                AppConstants.MAX_BACKOFF_MS
            )
            val jitter = Random.nextLong(100L, 450L)
            reconnectAttempt++
            _sessionState.value = VoiceSessionState.CONNECTING
            _error.value = error.copy(
                message = "${error.message} Reconnecting ($reconnectAttempt/${AppConstants.MAX_RECONNECT_ATTEMPTS})…"
            )
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(expDelay + jitter)
                if (userWantsActive) {
                    connectLiveAttempt(apiKey, models)
                }
            }
        } else if (canFallbackToRest) {
            enterRestFallback(error)
        } else {
            failStop(error)
        }
    }

    private fun enterRestFallback(reason: VoiceError) {
        _isUsingRestFallback.value = true
        _error.value = reason.copy(
            message = "${reason.message} REST streaming mode active — type a prompt or use Read Screen."
        )
        _activeModel.value = (_discoveredModels.value?.restModels ?: AppConstants.REST_FALLBACK_MODELS).firstOrNull()
        _sessionState.value = VoiceSessionState.IDLE
        appendSystemNote("Live audio unavailable. Using REST streamGenerateContent fallback.")
    }

    private fun startAudioPipeline() {
        playbackEngine.start(scope) { outRms ->
            if (_sessionState.value == VoiceSessionState.SPEAKING) {
                _audioLevel.value = outRms
            }
        }
        captureEngine.isMuted = _isMuted.value
        captureEngine.start(
            scope = scope,
            onPcmChunk = { pcm, len, rms ->
                if (_sessionState.value != VoiceSessionState.SPEAKING) {
                    _audioLevel.value = rms
                    strongSpeechFrames = 0
                } else {
                    // Acoustic-guarded barge-in when user speaks firmly over AI playback.
                    val timeSincePlay = System.currentTimeMillis() - playbackEngine.lastPlaybackTimeMs
                    if (!_isMuted.value && rms > 0.56f && timeSincePlay < 180L) {
                        strongSpeechFrames++
                        if (strongSpeechFrames >= 3) {
                            strongSpeechFrames = 0
                            scope.launch { bargeIn() }
                        }
                    } else {
                        strongSpeechFrames = 0
                    }
                }
                liveClient.sendPcmAudio(pcm, len)
            },
            onError = { t ->
                scope.launch {
                    failStop(
                        VoiceError(
                            title = "Microphone Error",
                            message = t.message ?: "Unable to capture audio.",
                            isRetryable = false
                        )
                    )
                }
            }
        )
    }

    /**
     * Immediate barge-in: flushes AudioTrack immediately and cancels active REST turn.
     */
    fun bargeIn() {
        playbackEngine.flushAndInterrupt()
        restJob?.cancel()
        restJob = null
        activeAssistantBubbleId = null
        _audioLevel.value = 0f
        if (userWantsActive && liveClient.isConnected) {
            _sessionState.value = VoiceSessionState.LISTENING
        } else if (_sessionState.value == VoiceSessionState.SPEAKING || _sessionState.value == VoiceSessionState.THINKING) {
            _sessionState.value = VoiceSessionState.IDLE
        }
    }

    fun toggleMute() {
        val next = !_isMuted.value
        _isMuted.value = next
        captureEngine.isMuted = next
    }

    fun clearError() {
        _error.value = null
        if (_sessionState.value == VoiceSessionState.ERROR) {
            _sessionState.value = VoiceSessionState.IDLE
        }
    }

    /**
     * Explicitly user-triggered manual screen reading & optional visual explanation.
     */
    fun triggerManualReadScreen() {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
            _error.value = VoiceError(
                title = "VoiceLite Mode",
                message = "Screen reading is removed in VoiceLite. Use the Full APK for Accessibility screen control.",
                isRetryable = false
            )
            return
        }
        val service = accessibilityBridge.getService()
        if (service == null) {
            _error.value = VoiceError(
                title = "Accessibility Off",
                message = "Enable MyJarvis Screen Companion in Accessibility settings to read the screen.",
                isRetryable = false
            )
            return
        }
        scope.launch {
            val activePkg = service.getActivePackageName()
            val blocked = PrivacyBlocklist.getBlockedReason(
                activePkg,
                settingsRepository.current.customBlockedPackages
            )
            if (blocked != null) {
                appendSystemNote(blocked)
                _error.value = VoiceError(
                    title = "Screen Protected",
                    message = blocked,
                    isRetryable = false
                )
                return@launch
            }
            val snapshot = service.captureManualSnapshot(includeScreenshot = true)
            if (snapshot.blockedReason != null) {
                appendSystemNote(snapshot.blockedReason)
                return@launch
            }
            handleCapturedSnapshot(snapshot)
            val prompt = "Read and briefly summarize what is currently on my screen.\n${snapshot.wrappedText}"
            if (liveClient.isConnected) {
                _sessionState.value = VoiceSessionState.THINKING
                liveClient.sendClientTurn(prompt, snapshot.screenshotJpegBase64)
            } else {
                sendRestPrompt(prompt, snapshot.screenshotJpegBase64)
            }
        }
    }

    fun triggerQuickNewsLookup(topic: String = "India top news") {
        if (!settingsRepository.current.liveWebLookupEnabled) {
            _error.value = VoiceError(
                title = "Live Web Lookup Disabled",
                message = "Enable Live Web Lookup in Settings to fetch today's headlines.",
                isRetryable = false
            )
            return
        }
        scope.launch {
            _sessionState.value = VoiceSessionState.THINKING
            appendSystemNote("Fetching latest headlines via Google News RSS…")
            val result = webLookupTool.lookupNews(topic, lang = defaultLookupLang(), region = "IN")
            if (result.optString("status") != "ok") {
                _error.value = VoiceError(
                    title = "News Lookup Failed",
                    message = result.optString("reason", "Unable to fetch news right now."),
                    isRetryable = true
                )
                _sessionState.value = VoiceSessionState.IDLE
                return@launch
            }
            val prompt = "Summarize these current headlines briefly in ${settingsRepository.current.languagePreference.label}:\n${result.optString("data")}"
            if (liveClient.isConnected) {
                liveClient.sendClientTurn(prompt)
            } else {
                sendRestPrompt(prompt)
            }
        }
    }

    private fun handleCapturedSnapshot(snapshot: ScreenSnapshot) {
        appendSystemNote("Read screen (${snapshot.packageName.ifBlank { "active app" }}, ${snapshot.nodes.size} elements).")
        val jpeg = snapshot.screenshotJpegBase64
        if (liveClient.isConnected && !jpeg.isNullOrBlank()) {
            liveClient.sendVideoFrame(jpeg)
        }
    }

    fun applyAudioOutputMode(mode: AudioOutputMode) {
        settingsRepository.update { it.copy(audioOutputMode = mode) }
        audioRoutingManager.applyMode(mode)
    }

    fun toggleLiveEye() {
        setLiveEyeEnabled(!_liveEyeEnabled.value)
    }

    fun setLiveEyeEnabled(enabled: Boolean) {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
            _liveEyeEnabled.value = false
            return
        }
        if (enabled && accessibilityBridge.getService() == null) {
            _error.value = VoiceError(
                title = "Accessibility Required",
                message = "Enable MyJarvis Screen Companion in Accessibility settings to use Live Eye.",
                isRetryable = false
            )
            return
        }
        _liveEyeEnabled.value = enabled
        _liveEyePausedForPrivacy.value = false
        if (enabled) {
            appendSystemNote("Live Eye enabled (1.5s vision, auto-pauses on banking/UPI apps).")
            if (liveClient.isConnected) startLiveEyeLoop()
        } else {
            stopLiveEyeLoop()
            appendSystemNote("Live Eye stopped.")
        }
    }

    private fun startLiveEyeLoop() {
        stopLiveEyeLoop()
        liveEyeJob = scope.launch {
            while (isActive && _liveEyeEnabled.value && liveClient.isConnected) {
                val service = accessibilityBridge.getService()
                if (service == null) {
                    _liveEyeEnabled.value = false
                    break
                }
                val activePkg = service.getActivePackageName()
                val blocked = PrivacyBlocklist.isBlocked(
                    activePkg,
                    settingsRepository.current.customBlockedPackages
                )
                if (blocked) {
                    _liveEyePausedForPrivacy.value = true
                } else {
                    _liveEyePausedForPrivacy.value = false
                    val jpeg = service.captureLiveEyeFrame()
                    if (!jpeg.isNullOrBlank() && liveClient.isConnected) {
                        liveClient.sendVideoFrame(jpeg)
                    }
                }
                delay(AppConstants.LIVE_EYE_INTERVAL_MS)
            }
        }
    }

    private fun stopLiveEyeLoop() {
        liveEyeJob?.cancel()
        liveEyeJob = null
        _liveEyePausedForPrivacy.value = false
    }

    private fun runFastPath(text: String) {
        val service = accessibilityBridge.getService() ?: return
        scope.launch {
            val result = fastVoiceRouter.routeAndExecute(
                rawTranscript = text,
                activePackageName = service.getActivePackageName(),
                customBlockedPackages = settingsRepository.current.customBlockedPackages,
                nodesProvider = { service.getFreshOrScannedNodes(AppConstants.TREE_CACHE_TTL_MS) },
                onScroll = { direction ->
                    val metrics = context.resources.displayMetrics
                    GestureExecutor.scroll(service, direction, metrics.widthPixels, metrics.heightPixels)
                },
                onBack = { service.performGlobalBack() },
                onHome = { service.performGlobalHome() },
                onTapNode = { node -> service.clickNodeById(node.id) },
                onOpenApp = { appName -> IntentFallbacks.openAppByName(context, appName) }
            )
            when (result) {
                FastRouteResult.NotHandled -> Unit
                is FastRouteResult.Executed -> appendSystemNote("⚡ Local: ${result.message}")
                is FastRouteResult.Blocked -> appendSystemNote("Shielded: ${result.reason}")
                is FastRouteResult.AwaitingConfirmation -> {
                    appendSystemNote("Confirm required before tapping '${result.targetLabel}'.")
                    runCatching {
                        val intent = Intent(context, com.myjarvis.assistant.MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            putExtra("show_confirmation", true)
                        }
                        context.startActivity(intent)
                    }
                }
                is FastRouteResult.Failed -> {
                    appendSystemNote("Local command: ${result.reason}")
                }
            }
        }
    }

    /**
     * 1-tap Banking Mode (Pause): stops voice, disables Live Eye, hides overlay,
     * and calls disableSelf() on JarvisAccessibilityService so banking/UPI apps open cleanly.
     */
    fun bankingModePause() {
        _liveEyeEnabled.value = false
        stopLiveEyeLoop()
        confirmationGate.clearAll()
        if (BuildConfig.ENABLE_SCREEN_CONTROL) {
            settingsRepository.update { it.copy(floatingPillEnabled = false) }
            runCatching {
                context.stopService(Intent(context, FloatingPillService::class.java))
            }
            accessibilityBridge.getService()?.disableForBankingMode()
        }
        stopSession()
        _isUsingRestFallback.value = false
        _error.value = null
        appendSystemNote("Banking Mode active — voice, overlay, and Accessibility paused for banking/UPI apps.")
    }

    fun sendTextPrompt(text: String, jpegBase64: String? = null) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        toolExecutor.resetActionBudget()
        appendOrUpdateBubble(TranscriptRole.USER, trimmed, finalize = true)
        conversationMemoryStore.recordTurn("user", trimmed)
        if (liveClient.isConnected) {
            _sessionState.value = VoiceSessionState.THINKING
            liveClient.sendClientTurn(trimmed, jpegBase64)
        } else {
            sendRestPrompt(trimmed, jpegBase64)
        }
    }

    fun sendRestPrompt(prompt: String, jpegBase64: String? = null) {
        val apiKey = securePreferences.getApiKey()
        if (apiKey.isNullOrBlank()) {
            _error.value = VoiceError(
                title = "API Key Required",
                message = "Save a Gemini API key in Setup or Settings first.",
                isAuthError = true,
                isRetryable = false
            )
            return
        }
        val sysPrompt = SystemPromptBuilder.build(settingsRepository.current)

        restJob?.cancel()
        activeAssistantBubbleId = null
        _sessionState.value = VoiceSessionState.THINKING

        restJob = scope.launch {
            val models = _discoveredModels.value ?: run {
                when (val res = GeminiModelDiscovery.discover(httpClient, apiKey)) {
                    is ModelDiscoveryResult.Success -> {
                        _discoveredModels.value = res.models
                        res.models
                    }
                    is ModelDiscoveryResult.Error -> {
                        if (res.error.isAuthError) {
                            _error.value = res.error
                            _sessionState.value = VoiceSessionState.ERROR
                            return@launch
                        }
                        DiscoveredModels(
                            liveModels = AppConstants.LIVE_FALLBACK_MODELS,
                            restModels = AppConstants.REST_FALLBACK_MODELS,
                            discoveredLiveCount = 0
                        )
                    }
                }
            }

            val candidates = models.restModels.ifEmpty { AppConstants.REST_FALLBACK_MODELS }
            for (idx in candidates.indices) {
                val model = candidates[idx]
                _activeModel.value = model
                var emittedAnyText = false
                var retryNextModel = false

                restClient.streamGenerateContent(
                    apiKey = apiKey,
                    modelName = model,
                    systemInstruction = sysPrompt,
                    promptText = prompt,
                    jpegBase64 = jpegBase64
                ).collect { event ->
                    when (event) {
                        is RestStreamEvent.TextDelta -> {
                            emittedAnyText = true
                            appendOrUpdateBubble(TranscriptRole.ASSISTANT, event.text)
                        }
                        RestStreamEvent.Done -> {
                            persistActiveBubbles()
                            activeAssistantBubbleId = null
                            _sessionState.value = VoiceSessionState.IDLE
                        }
                        is RestStreamEvent.Error -> {
                            if (event.error.httpCode == 404 && !emittedAnyText && idx + 1 < candidates.size) {
                                SafeLogger.w("RestClient", "Model $model returned 404; trying ${candidates[idx + 1]}")
                                retryNextModel = true
                            } else {
                                activeAssistantBubbleId = null
                                _error.value = event.error
                                _sessionState.value = VoiceSessionState.ERROR
                            }
                        }
                    }
                }

                if (!retryNextModel) return@launch
            }
        }
    }

    fun clearMemory() {
        conversationMemoryStore.clear()
        clearTranscript()
        appendSystemNote("Encrypted conversation memory cleared.")
    }

    fun clearTranscript() {
        _transcript.value = emptyList()
        activeAssistantBubbleId = null
        activeUserBubbleId = null
    }

    private fun persistActiveBubbles() {
        val items = _transcript.value
        activeUserBubbleId?.let { uid ->
            items.firstOrNull { it.id == uid }?.let { conversationMemoryStore.recordTurn("user", it.text) }
        }
        activeAssistantBubbleId?.let { aid ->
            items.firstOrNull { it.id == aid }?.let { conversationMemoryStore.recordTurn("assistant", it.text) }
        }
    }

    fun stopSession() {
        userWantsActive = false
        stopLiveEyeLoop()
        sessionJob?.cancel()
        sessionJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        restJob?.cancel()
        restJob = null
        captureEngine.stop()
        playbackEngine.stop()
        audioRoutingManager.restoreDefault()
        liveClient.disconnect()
        _audioLevel.value = 0f
        activeAssistantBubbleId = null
        activeUserBubbleId = null
        _sessionState.value = VoiceSessionState.IDLE
        stopVoiceForegroundService()
    }

    /**
     * 1-tap emergency Kill Switch: cuts mic, audio, socket, confirmations, and clears node caches.
     */
    fun killAll() {
        confirmationGate.clearAll()
        accessibilityBridge.getService()?.clearSnapshotCache()
        stopSession()
        _isUsingRestFallback.value = false
        _error.value = null
        appendSystemNote("Kill switch activated — mic, live link, and pending actions stopped.")
    }

    private fun failStop(error: VoiceError) {
        stopSession()
        _error.value = error
        _sessionState.value = VoiceSessionState.ERROR
    }

    private fun appendOrUpdateBubble(role: TranscriptRole, chunk: String, finalize: Boolean = false) {
        if (chunk.isEmpty()) return
        val current = _transcript.value.toMutableList()
        val activeId = if (role == TranscriptRole.ASSISTANT) activeAssistantBubbleId else activeUserBubbleId
        val idx = if (activeId != null) current.indexOfFirst { it.id == activeId } else -1
        if (idx >= 0) {
            val prev = current[idx]
            current[idx] = prev.copy(text = prev.text + chunk)
        } else {
            val newId = nextMsgId.getAndIncrement()
            current.add(TranscriptMessage(id = newId, role = role, text = chunk))
            if (!finalize) {
                if (role == TranscriptRole.ASSISTANT) activeAssistantBubbleId = newId
                else if (role == TranscriptRole.USER) activeUserBubbleId = newId
            }
        }
        _transcript.value = current.takeLast(80)
    }

    private fun appendSystemNote(text: String) {
        val current = _transcript.value.toMutableList()
        current.add(TranscriptMessage(id = nextMsgId.getAndIncrement(), role = TranscriptRole.SYSTEM, text = text))
        _transcript.value = current.takeLast(80)
    }

    private fun startVoiceForegroundService() {
        runCatching {
            val intent = Intent(context, VoiceForegroundService::class.java).apply {
                action = AppConstants.ACTION_START_VOICE
            }
            ContextCompat.startForegroundService(context, intent)
        }.onFailure { t ->
            SafeLogger.w("Controller", "Could not start voice FGS: ${t.javaClass.simpleName}")
        }
    }

    private fun stopVoiceForegroundService() {
        runCatching {
            context.stopService(Intent(context, VoiceForegroundService::class.java))
        }
    }
}
