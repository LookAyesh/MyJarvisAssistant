package com.myjarvis.assistant.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myjarvis.assistant.accessibility.ConfirmationGate
import com.myjarvis.assistant.accessibility.IntentFallbacks
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.AppSettings
import com.myjarvis.assistant.core.ServiceLocator
import com.myjarvis.assistant.overlay.FloatingPillService
import com.myjarvis.assistant.voice.GeminiModelDiscovery
import com.myjarvis.assistant.voice.ModelDiscoveryResult
import com.myjarvis.assistant.voice.RestStreamEvent
import com.myjarvis.assistant.voice.SystemPromptBuilder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    init {
        ServiceLocator.init(application)
    }

    private val ctx: android.content.Context
        get() = getApplication<Application>()
    val settingsRepo = ServiceLocator.settingsRepository
    val securePrefs = ServiceLocator.securePreferences
    val memoryStore = ServiceLocator.conversationMemoryStore
    val controller = ServiceLocator.assistantController
    val accessibilityBridge = ServiceLocator.accessibilityBridge
    val confirmationGate: ConfirmationGate = ServiceLocator.confirmationGate
    private val documentReader = ServiceLocator.documentReader

    val settings: StateFlow<AppSettings> = settingsRepo.settings
    val sessionState = controller.sessionState
    val audioLevel = controller.audioLevel
    val isMuted = controller.isMuted
    val liveEyeEnabled = controller.liveEyeEnabled
    val liveEyePausedForPrivacy = controller.liveEyePausedForPrivacy
    val isUsingRestFallback = controller.isUsingRestFallback
    val activeModel = controller.activeModel
    val voiceError = controller.error
    val transcript = controller.transcript
    val accessibilityConnected = accessibilityBridge.isConnected
    val currentAppBlocked = accessibilityBridge.isCurrentAppBlocked
    val pendingConfirmation = confirmationGate.activePrompt

    private val _permissions = MutableStateFlow(readPermissions())
    val permissions: StateFlow<PermissionChecklist> = _permissions.asStateFlow()

    private val _hasSavedApiKey = MutableStateFlow(securePrefs.hasApiKey())
    val hasSavedApiKey: StateFlow<Boolean> = _hasSavedApiKey.asStateFlow()

    private val _keyTestState = MutableStateFlow(KeyTestState())
    val keyTestState: StateFlow<KeyTestState> = _keyTestState.asStateFlow()

    private val _docState = MutableStateFlow(DocumentUiState())
    val docState: StateFlow<DocumentUiState> = _docState.asStateFlow()

    private val _pdfPageBitmap = MutableStateFlow<Bitmap?>(null)
    val pdfPageBitmap: StateFlow<Bitmap?> = _pdfPageBitmap.asStateFlow()
    private var currentPageJpegBase64: String? = null

    private val _pendingShare = MutableStateFlow<PendingShareUiState?>(null)
    val pendingShare: StateFlow<PendingShareUiState?> = _pendingShare.asStateFlow()
    private var pendingShareImageJpegBase64: String? = null

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var pillHiddenForSettings = false

    fun refreshPermissions() {
        _permissions.value = readPermissions()
        _hasSavedApiKey.value = securePrefs.hasApiKey()
        if (com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL && pillHiddenForSettings) {
            pillHiddenForSettings = false
            if (settings.value.floatingPillEnabled && _permissions.value.overlayGranted) {
                sendPillAction(AppConstants.ACTION_SHOW_PILL)
            }
        }
    }

    private fun readPermissions(): PermissionChecklist {
        val mic = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val overlay = if (com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) {
            Settings.canDrawOverlays(ctx)
        } else {
            false
        }
        val a11y = if (com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) {
            accessibilityBridge.isConnected.value || isAccessibilityEnabledInSettings()
        } else {
            false
        }
        return PermissionChecklist(
            microphoneGranted = mic,
            notificationsGranted = notif,
            overlayGranted = overlay,
            accessibilityGranted = a11y
        )
    }

    private fun isAccessibilityEnabledInSettings(): Boolean {
        val enabled = Settings.Secure.getString(
            ctx.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.contains(ctx.packageName, ignoreCase = true)
    }

    fun saveApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        val result = securePrefs.saveApiKey(trimmed)
        if (result.isSuccess) {
            _hasSavedApiKey.value = securePrefs.hasApiKey()
            _keyTestState.value = KeyTestState(
                successMessage = if (trimmed.isNotEmpty()) "Key saved securely in AndroidKeyStore." else "Key cleared."
            )
        } else {
            _keyTestState.value = KeyTestState(
                errorMessage = "Could not encrypt API key on this device. Nothing was saved."
            )
        }
    }

    fun testApiKey(rawKey: String) {
        val keyToTest = rawKey.trim().ifEmpty { securePrefs.getApiKey().orEmpty() }
        if (keyToTest.isEmpty()) {
            _keyTestState.value = KeyTestState(errorMessage = "Enter an API key first.")
            return
        }
        viewModelScope.launch {
            _keyTestState.value = KeyTestState(isTesting = true)
            when (val res = controller.testApiKey(keyToTest)) {
                is ModelDiscoveryResult.Success -> {
                    val saved = securePrefs.saveApiKey(keyToTest)
                    _hasSavedApiKey.value = securePrefs.hasApiKey()
                    val topLive = res.models.liveModels.firstOrNull().orEmpty()
                    val liveCount = res.models.discoveredLiveCount
                    _keyTestState.value = KeyTestState(
                        successMessage = if (saved.isSuccess) {
                            "Verified! Found $liveCount Live model(s). Using $topLive"
                        } else {
                            "Key works, but AndroidKeyStore failed to save it."
                        }
                    )
                }
                is ModelDiscoveryResult.Error -> {
                    _keyTestState.value = KeyTestState(errorMessage = res.error.message)
                }
            }
        }
    }

    fun clearKeyTestMessage() {
        _keyTestState.value = KeyTestState()
    }

    fun completeOnboarding() {
        settingsRepo.update { it.copy(onboardingComplete = true) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsRepo.update(transform)
    }

    fun setFloatingPillEnabled(enabled: Boolean) {
        if (!com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) return
        if (enabled && !Settings.canDrawOverlays(ctx)) {
            _toastMessage.value = "Grant Overlay permission first to enable the floating pill."
            return
        }
        settingsRepo.update { it.copy(floatingPillEnabled = enabled) }
        if (enabled) {
            sendPillAction(AppConstants.ACTION_SHOW_PILL)
        } else {
            ctx.stopService(Intent(ctx, FloatingPillService::class.java))
        }
    }

    /**
     * Auto-hides the floating overlay BEFORE opening any Android Settings page so
     * tapjacking protection never blocks the user from toggling Accessibility.
     */
    fun openAccessibilitySettingsSafe() {
        if (!com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) return
        hidePillTemporarily()
        IntentFallbacks.openAccessibilitySettings(ctx)
    }

    fun openOverlaySettingsSafe() {
        if (!com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) return
        hidePillTemporarily()
        IntentFallbacks.openOverlaySettings(ctx)
    }

    fun openAppInfoSettingsSafe() {
        hidePillTemporarily()
        IntentFallbacks.openAppInfoSettings(ctx)
    }

    fun openNotificationSettingsSafe() {
        hidePillTemporarily()
        IntentFallbacks.openNotificationSettings(ctx)
    }

    private fun hidePillTemporarily() {
        if (com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL && settings.value.floatingPillEnabled) {
            pillHiddenForSettings = true
            sendPillAction(AppConstants.ACTION_HIDE_PILL_FOR_SETTINGS)
        }
    }

    private fun sendPillAction(action: String) {
        if (!com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) return
        runCatching {
            val intent = Intent(ctx, FloatingPillService::class.java).apply {
                this.action = action
            }
            ctx.startService(intent)
        }
    }

    fun handleSharedText(rawText: String) {
        val clean = rawText.trim().take(12_000)
        if (clean.isEmpty()) return
        pendingShareImageJpegBase64 = null
        _pendingShare.value = PendingShareUiState(
            text = clean,
            hasImage = false,
            label = clean.take(140)
        )
        _toastMessage.value = "Shared text ready to explain or summarize."
    }

    fun handleSharedImage(uri: Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val bitmap = ctx.contentResolver.openInputStream(uri)?.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream)
                } ?: error("Could not decode shared image.")
                val maxEdge = maxOf(bitmap.width, bitmap.height).coerceAtLeast(1)
                val scaled = if (maxEdge > AppConstants.SCREENSHOT_MAX_LONG_EDGE_PX) {
                    val ratio = AppConstants.SCREENSHOT_MAX_LONG_EDGE_PX.toFloat() / maxEdge.toFloat()
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * ratio).toInt().coerceAtLeast(1),
                        (bitmap.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    bitmap
                }
                val baos = java.io.ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, AppConstants.SCREENSHOT_JPEG_QUALITY, baos)
                val b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
                if (scaled !== bitmap) runCatching { scaled.recycle() }
                runCatching { bitmap.recycle() }
                pendingShareImageJpegBase64 = b64
                _pendingShare.value = PendingShareUiState(
                    text = null,
                    hasImage = true,
                    label = "Shared image / screenshot attached"
                )
                _toastMessage.value = "Shared image ready to explain or summarize."
            }.onFailure {
                _toastMessage.value = "Unable to open shared image."
            }
        }
    }

    fun submitPendingShare(mode: String) {
        val share = _pendingShare.value ?: return
        val lang = settings.value.languagePreference.label
        val prompt = if (share.hasImage) {
            "$mode this shared image/screenshot clearly in $lang."
        } else {
            "$mode the following shared text clearly in $lang:\n${share.text.orEmpty()}"
        }
        val jpeg = pendingShareImageJpegBase64
        clearPendingShare()
        controller.sendTextPrompt(prompt, jpeg)
    }

    fun clearPendingShare() {
        _pendingShare.value = null
        pendingShareImageJpegBase64 = null
    }

    fun clearConversationMemory() {
        controller.clearMemory()
        _toastMessage.value = "Encrypted conversation memory cleared."
    }

    fun selectCompanion(style: com.myjarvis.assistant.core.CompanionStyle) {
        settingsRepo.update { it.copy(companionStyle = style) }
    }

    fun saveCustomCompanion(uri: Uri) {
        viewModelScope.launch {
            com.myjarvis.assistant.core.CustomCompanionStore.saveFromUri(ctx, uri)
                .onSuccess { path ->
                    settingsRepo.update {
                        it.copy(
                            companionStyle = com.myjarvis.assistant.core.CompanionStyle.CUSTOM,
                            customCompanionPath = path
                        )
                    }
                    _toastMessage.value = "Custom companion saved privately."
                }
                .onFailure {
                    _toastMessage.value = "Could not load selected image."
                }
        }
    }

    fun setAudioOutputMode(mode: com.myjarvis.assistant.core.AudioOutputMode) {
        controller.applyAudioOutputMode(mode)
        _toastMessage.value = "Audio output: ${mode.label}"
    }

    fun bankingModePause() {
        controller.bankingModePause()
        refreshPermissions()
        _toastMessage.value = "Banking Mode active — voice, overlay & Accessibility paused."
    }

    fun addBlockedPackage(pkg: String) {
        val clean = pkg.trim().lowercase()
        if (clean.isEmpty() || !clean.contains('.')) {
            _toastMessage.value = "Enter a valid package name (e.g., com.example.bank)."
            return
        }
        settingsRepo.update { it.copy(customBlockedPackages = it.customBlockedPackages + clean) }
    }

    fun removeBlockedPackage(pkg: String) {
        settingsRepo.update { it.copy(customBlockedPackages = it.customBlockedPackages - pkg) }
    }

    fun confirmPendingAction(token: String) {
        val result = confirmationGate.confirmAndExecute(token)
        _toastMessage.value = result ?: "Confirmation expired or already used."
    }

    fun cancelPendingAction(token: String) {
        confirmationGate.cancel(token)
        _toastMessage.value = "Action cancelled."
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun deleteKeyAndResetAll() {
        controller.killAll()
        if (com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) {
            ctx.stopService(Intent(ctx, FloatingPillService::class.java))
        }
        com.myjarvis.assistant.core.CustomCompanionStore.clearAll(ctx)
        memoryStore.clear()
        clearPendingShare()
        securePrefs.wipeAll()
        settingsRepo.resetAll()
        _hasSavedApiKey.value = false
        _keyTestState.value = KeyTestState()
        _docState.value = DocumentUiState()
        _pdfPageBitmap.value = null
        currentPageJpegBase64 = null
        _toastMessage.value = "API key, conversation memory, and all settings wiped."
    }

    fun loadDocument(uri: Uri) {
        viewModelScope.launch {
            _docState.value = DocumentUiState(isLoading = true)
            _pdfPageBitmap.value = null
            currentPageJpegBase64 = null
            val result = documentReader.loadDocument(uri)
            result.onSuccess { doc ->
                _docState.value = DocumentUiState(document = doc, currentPageIndex = 0)
                if (doc.isPdf && doc.pageCount > 0) {
                    renderPdfPageInternal(doc.uriString, 0)
                }
            }.onFailure { t ->
                _docState.value = DocumentUiState(
                    errorMessage = t.message ?: "Unable to read selected document."
                )
            }
        }
    }

    fun changePdfPage(delta: Int) {
        val doc = _docState.value.document ?: return
        if (!doc.isPdf || doc.pageCount <= 1) return
        val next = (_docState.value.currentPageIndex + delta).coerceIn(0, doc.pageCount - 1)
        if (next == _docState.value.currentPageIndex) return
        _docState.value = _docState.value.copy(currentPageIndex = next)
        viewModelScope.launch {
            renderPdfPageInternal(doc.uriString, next)
        }
    }

    private suspend fun renderPdfPageInternal(uriString: String, pageIndex: Int) {
        val render = documentReader.renderPdfPage(uriString, pageIndex)
        if (render != null) {
            _pdfPageBitmap.value = render.bitmap
            currentPageJpegBase64 = render.jpegBase64
        }
    }

    fun summarizeCurrentDocument() {
        val doc = _docState.value.document ?: return
        val apiKey = securePrefs.getApiKey()
        if (apiKey.isNullOrBlank()) {
            _docState.value = _docState.value.copy(errorMessage = "Save your Gemini API key first.")
            return
        }
        viewModelScope.launch {
            _docState.value = _docState.value.copy(isSummarizing = true, summaryText = "", errorMessage = null)
            val langInstruction = settings.value.languagePreference.instruction
            val sysPrompt = SystemPromptBuilder.build(settings.value)
            val prompt = buildString {
                appendLine("Summarize this document clearly with key takeaways. $langInstruction")
                appendLine("Document: ${doc.displayName} (page ${_docState.value.currentPageIndex + 1}/${doc.pageCount})")
                if (!doc.isLikelyScanned) {
                    appendLine(doc.extractedText.take(16_000))
                } else {
                    appendLine("Read the attached page image carefully and summarize its contents.")
                }
            }
            val model = (controller.discoveredModels.value?.restModels ?: AppConstants.REST_FALLBACK_MODELS).first()
            val img = if (doc.isPdf) currentPageJpegBase64 else null
            val acc = StringBuilder()
            controller.restClient.streamGenerateContent(
                apiKey = apiKey,
                modelName = model,
                systemInstruction = sysPrompt,
                promptText = prompt,
                jpegBase64 = img
            ).collect { ev ->
                when (ev) {
                    is RestStreamEvent.TextDelta -> {
                        acc.append(ev.text)
                        _docState.value = _docState.value.copy(summaryText = acc.toString())
                    }
                    RestStreamEvent.Done -> {
                        _docState.value = _docState.value.copy(isSummarizing = false)
                    }
                    is RestStreamEvent.Error -> {
                        _docState.value = _docState.value.copy(
                            isSummarizing = false,
                            errorMessage = ev.error.message
                        )
                    }
                }
            }
        }
    }

    fun readDocumentAloudViaVoice() {
        val doc = _docState.value.document ?: return
        val lang = settings.value.languagePreference.label
        val prompt = if (doc.isLikelyScanned) {
            "Please read and explain this page of '${doc.displayName}' aloud in $lang."
        } else {
            "Please read aloud and briefly explain this document '${doc.displayName}' in $lang:\n${doc.extractedText.take(8_000)}"
        }
        val img = if (doc.isPdf) currentPageJpegBase64 else null
        controller.sendTextPrompt(prompt, img)
        _toastMessage.value = "Sent '${doc.displayName}' to ${settings.value.assistantName}."
    }

    fun openAiStudioKeyPage() {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppConstants.AI_STUDIO_KEY_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
        }
    }

    // Helper for quick check in UI
    fun formatDiscoveredStatus(): String {
        val live = controller.discoveredModels.value?.discoveredLiveCount ?: return "Auto-discovery ready"
        return "$live live model(s) discovered"
    }
}
