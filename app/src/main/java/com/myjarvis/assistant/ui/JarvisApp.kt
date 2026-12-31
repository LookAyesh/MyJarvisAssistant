package com.myjarvis.assistant.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myjarvis.assistant.ui.components.ActionConfirmationDialog
import com.myjarvis.assistant.ui.components.RestrictedSettingsDialog
import com.myjarvis.assistant.ui.screens.HomeVoiceScreen
import com.myjarvis.assistant.ui.screens.OnboardingScreen
import com.myjarvis.assistant.ui.screens.PdfReaderScreen
import com.myjarvis.assistant.ui.screens.SettingsScreen
import com.myjarvis.assistant.ui.theme.JarvisTheme
import com.myjarvis.assistant.ui.theme.MotionSpecs

enum class JarvisRoute {
    ONBOARDING,
    HOME,
    PDF_READER,
    SETTINGS
}

@Composable
fun JarvisApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMuted.collectAsStateWithLifecycle()
    val liveEyeEnabled by viewModel.liveEyeEnabled.collectAsStateWithLifecycle()
    val liveEyePausedForPrivacy by viewModel.liveEyePausedForPrivacy.collectAsStateWithLifecycle()
    val restFallback by viewModel.isUsingRestFallback.collectAsStateWithLifecycle()
    val activeModel by viewModel.activeModel.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val transcript by viewModel.transcript.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val hasSavedKey by viewModel.hasSavedApiKey.collectAsStateWithLifecycle()
    val keyTestState by viewModel.keyTestState.collectAsStateWithLifecycle()
    val accessibilityConnected by viewModel.accessibilityConnected.collectAsStateWithLifecycle()
    val currentAppBlocked by viewModel.currentAppBlocked.collectAsStateWithLifecycle()
    val docState by viewModel.docState.collectAsStateWithLifecycle()
    val pageBitmap by viewModel.pdfPageBitmap.collectAsStateWithLifecycle()
    val pendingShare by viewModel.pendingShare.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    var route by remember(settings.onboardingComplete) {
        mutableStateOf(if (settings.onboardingComplete) JarvisRoute.HOME else JarvisRoute.ONBOARDING)
    }
    var showRestrictedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(pendingShare) {
        if (pendingShare != null && settings.onboardingComplete) {
            route = JarvisRoute.HOME
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.consumeToast()
        }
    }

    JarvisTheme(settings = settings) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            color = androidx.compose.material3.MaterialTheme.colorScheme.background
        ) {
            AnimatedContent(
                targetState = route,
                transitionSpec = {
                    (fadeIn(MotionSpecs.snappySpring()) + slideInHorizontally(MotionSpecs.offsetSpring()) { it / 12 }) togetherWith
                        (fadeOut(MotionSpecs.snappySpring()) + slideOutHorizontally(MotionSpecs.offsetSpring()) { -it / 12 })
                },
                label = "routeTransition"
            ) { target ->
                when (target) {
                    JarvisRoute.ONBOARDING -> OnboardingScreen(
                        assistantName = settings.assistantName,
                        hasSavedApiKey = hasSavedKey,
                        keyTestState = keyTestState,
                        permissions = permissions,
                        onTestKey = viewModel::testApiKey,
                        onOpenAiStudio = viewModel::openAiStudioKeyPage,
                        onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.openNotificationSettingsSafe()
                            }
                        },
                        onOpenOverlaySettings = viewModel::openOverlaySettingsSafe,
                        onOpenAccessibilitySettings = viewModel::openAccessibilitySettingsSafe,
                        onShowRestrictedDialog = { showRestrictedDialog = true },
                        onContinue = {
                            viewModel.completeOnboarding()
                            route = JarvisRoute.HOME
                        }
                    )

                    JarvisRoute.HOME -> HomeVoiceScreen(
                        settings = settings,
                        sessionState = sessionState,
                        audioLevel = audioLevel,
                        isMuted = isMuted,
                        isUsingRestFallback = restFallback,
                        activeModel = activeModel,
                        error = voiceError,
                        transcript = transcript,
                        accessibilityActive = com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL &&
                            (accessibilityConnected || permissions.accessibilityGranted),
                        appBlocked = currentAppBlocked,
                        liveEyeEnabled = liveEyeEnabled,
                        liveEyePausedForPrivacy = liveEyePausedForPrivacy,
                        pendingShare = pendingShare,
                        onToggleVoice = {
                            if (!permissions.microphoneGranted) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.controller.toggleSession()
                            }
                        },
                        onBargeIn = viewModel.controller::bargeIn,
                        onToggleMute = viewModel.controller::toggleMute,
                        onReadScreen = viewModel.controller::triggerManualReadScreen,
                        onToggleLiveEye = viewModel.controller::toggleLiveEye,
                        onBankingModePause = viewModel::bankingModePause,
                        onSelectCompanion = viewModel::selectCompanion,
                        onPickCustomCompanion = viewModel::saveCustomCompanion,
                        onTodaysNews = { viewModel.controller.triggerQuickNewsLookup() },
                        onToggleTranscript = {
                            viewModel.updateSettings { it.copy(showLiveTranscript = !it.showLiveTranscript) }
                        },
                        onToggleFloatingPill = {
                            if (!permissions.overlayGranted) {
                                viewModel.openOverlaySettingsSafe()
                            } else {
                                viewModel.setFloatingPillEnabled(!settings.floatingPillEnabled)
                            }
                        },
                        onSendPrompt = { viewModel.controller.sendTextPrompt(it) },
                        onSubmitShare = viewModel::submitPendingShare,
                        onDismissShare = viewModel::clearPendingShare,
                        onClearError = viewModel.controller::clearError,
                        onKillAll = viewModel.controller::killAll,
                        onOpenPdfReader = { route = JarvisRoute.PDF_READER },
                        onOpenSettings = { route = JarvisRoute.SETTINGS }
                    )

                    JarvisRoute.PDF_READER -> PdfReaderScreen(
                        docState = docState,
                        pageBitmap = pageBitmap,
                        languagePreference = settings.languagePreference,
                        onLanguageSelected = { lang ->
                            viewModel.updateSettings { it.copy(languagePreference = lang) }
                        },
                        onPickDocument = viewModel::loadDocument,
                        onChangePage = viewModel::changePdfPage,
                        onSummarize = viewModel::summarizeCurrentDocument,
                        onReadAloud = {
                            viewModel.readDocumentAloudViaVoice()
                            route = JarvisRoute.HOME
                        },
                        onBack = { route = JarvisRoute.HOME }
                    )

                    JarvisRoute.SETTINGS -> SettingsScreen(
                        settings = settings,
                        hasSavedApiKey = hasSavedKey,
                        keyTestState = keyTestState,
                        onUpdateSettings = viewModel::updateSettings,
                        onTogglePill = viewModel::setFloatingPillEnabled,
                        onTestAndSaveKey = viewModel::testApiKey,
                        onAddBlockedPackage = viewModel::addBlockedPackage,
                        onRemoveBlockedPackage = viewModel::removeBlockedPackage,
                        onOpenAccessibilitySettings = viewModel::openAccessibilitySettingsSafe,
                        onOpenOverlaySettings = viewModel::openOverlaySettingsSafe,
                        onOpenNotificationSettings = viewModel::openNotificationSettingsSafe,
                        onShowRestrictedDialog = { showRestrictedDialog = true },
                        onClearMemory = viewModel::clearConversationMemory,
                        onAudioOutputModeSelected = viewModel::setAudioOutputMode,
                        onBankingModePause = viewModel::bankingModePause,
                        onDeleteKeyAndReset = {
                            viewModel.deleteKeyAndResetAll()
                            route = JarvisRoute.ONBOARDING
                        },
                        onBack = { route = JarvisRoute.HOME }
                    )
                }
            }

            if (showRestrictedDialog) {
                RestrictedSettingsDialog(
                    onDismiss = { showRestrictedDialog = false },
                    onOpenAppInfo = {
                        showRestrictedDialog = false
                        viewModel.openAppInfoSettingsSafe()
                    },
                    onOpenAccessibility = {
                        showRestrictedDialog = false
                        viewModel.openAccessibilitySettingsSafe()
                    }
                )
            }

            pendingConfirmation?.let { pending ->
                ActionConfirmationDialog(
                    pending = pending,
                    onConfirm = viewModel::confirmPendingAction,
                    onCancel = viewModel::cancelPendingAction
                )
            }
        }
    }
}
