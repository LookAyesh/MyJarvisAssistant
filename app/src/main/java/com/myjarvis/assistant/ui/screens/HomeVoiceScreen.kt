package com.myjarvis.assistant.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myjarvis.assistant.BuildConfig
import com.myjarvis.assistant.core.AppSettings
import com.myjarvis.assistant.ui.PendingShareUiState
import com.myjarvis.assistant.ui.components.ActiveIndicatorsRow
import com.myjarvis.assistant.ui.components.VoiceVisualizer
import com.myjarvis.assistant.ui.theme.LocalJarvisExtras
import com.myjarvis.assistant.ui.theme.MotionSpecs
import com.myjarvis.assistant.voice.TranscriptMessage
import com.myjarvis.assistant.voice.TranscriptRole
import com.myjarvis.assistant.voice.VoiceError
import com.myjarvis.assistant.voice.VoiceSessionState

@Composable
fun HomeVoiceScreen(
    settings: AppSettings,
    sessionState: VoiceSessionState,
    audioLevel: Float,
    isMuted: Boolean,
    isUsingRestFallback: Boolean,
    activeModel: String?,
    error: VoiceError?,
    transcript: List<TranscriptMessage>,
    accessibilityActive: Boolean,
    appBlocked: Boolean,
    pendingShare: PendingShareUiState? = null,
    onToggleVoice: () -> Unit,
    onBargeIn: () -> Unit,
    onToggleMute: () -> Unit,
    onReadScreen: () -> Unit,
    onTodaysNews: () -> Unit = {},
    onToggleTranscript: () -> Unit,
    onToggleFloatingPill: () -> Unit,
    onSendPrompt: (String) -> Unit,
    onSubmitShare: (String) -> Unit = {},
    onDismissShare: () -> Unit = {},
    onClearError: () -> Unit,
    onKillAll: () -> Unit,
    onOpenPdfReader: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val extras = LocalJarvisExtras.current
    val haptics = LocalHapticFeedback.current
    var promptText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val promptFocusRequester = remember { FocusRequester() }

    val isActive by remember(sessionState) {
        derivedStateOf {
            sessionState == VoiceSessionState.CONNECTING ||
                sessionState == VoiceSessionState.LISTENING ||
                sessionState == VoiceSessionState.THINKING ||
                sessionState == VoiceSessionState.SPEAKING
        }
    }

    LaunchedEffect(transcript.size) {
        if (transcript.isNotEmpty() && settings.showLiveTranscript) {
            listState.animateScrollToItem(transcript.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = extras.spacingUnit, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = settings.assistantName,
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = activeModel ?: "${settings.personaPreset.label} • ${settings.selectedVoice}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalIconButton(onClick = onOpenPdfReader) {
                    Icon(Icons.Rounded.Description, contentDescription = "Open PDF Reader")
                }
                FilledTonalIconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Live transparency status indicators
        ActiveIndicatorsRow(
            micActive = isActive && !isMuted,
            accessibilityActive = accessibilityActive,
            appBlocked = appBlocked,
            restFallbackActive = isUsingRestFallback
        )

        // Error Banner
        AnimatedVisibility(
            visible = error != null,
            enter = expandVertically(MotionSpecs.bouncySpring()) + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            error?.let { err ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(err.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                            Text(err.message, style = MaterialTheme.typography.bodyMedium)
                        }
                        TextButton(onClick = onClearError) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        // Visualizer + State Label
        Column(
            modifier = Modifier
                .weight(1f, fill = true)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            VoiceVisualizer(
                state = sessionState,
                rmsLevel = audioLevel,
                style = settings.visualizerStyle,
                glowIntensity = settings.glowIntensity,
                sizeScale = settings.visualizerSize
            )
            Spacer(Modifier.height(8.dp))
            AnimatedContent(
                targetState = sessionState,
                transitionSpec = {
                    (fadeIn(MotionSpecs.snappySpring()) togetherWith fadeOut(MotionSpecs.snappySpring()))
                },
                label = "stateLabel"
            ) { st ->
                Text(
                    text = st.label,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Text(
                text = when (sessionState) {
                    VoiceSessionState.IDLE -> "Tap Start to talk, or open PDF Reader"
                    VoiceSessionState.SPEAKING -> "Speak or tap Interrupt for instant barge-in"
                    VoiceSessionState.LISTENING -> "Listening in ${settings.languagePreference.label}"
                    else -> "Manual control active"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Share-to-MyJarvis card (when text or screenshot was shared from another app)
        AnimatedVisibility(
            visible = pendingShare != null,
            enter = expandVertically(MotionSpecs.bouncySpring()) + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            pendingShare?.let { share ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Share, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Shared with ${settings.assistantName}", style = MaterialTheme.typography.labelLarge)
                        }
                        Text(
                            share.label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onSubmitShare("Explain") }) { Text("Explain") }
                            OutlinedButton(onClick = { onSubmitShare("Summarize") }) { Text("Summarize") }
                            TextButton(onClick = onDismissShare) { Text("Dismiss") }
                        }
                    }
                }
            }
        }

        // Compact Flavor-Adapted Quick-Action Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            if (BuildConfig.ENABLE_SCREEN_CONTROL) {
                AssistChip(
                    onClick = {
                        if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onReadScreen()
                    },
                    label = { Text("Read Screen") },
                    leadingIcon = { Icon(Icons.Rounded.RemoveRedEye, null, Modifier.size(16.dp)) }
                )
            }
            AssistChip(
                onClick = {
                    if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenPdfReader()
                },
                label = { Text("Summarize PDF") },
                leadingIcon = { Icon(Icons.Rounded.Description, null, Modifier.size(16.dp)) }
            )
            AssistChip(
                onClick = {
                    if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTodaysNews()
                },
                label = { Text("Today's News") },
                leadingIcon = { Icon(Icons.Rounded.Newspaper, null, Modifier.size(16.dp)) }
            )
            if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
                AssistChip(
                    onClick = {
                        if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        promptText = "Translate to ${settings.languagePreference.label}: "
                        runCatching { promptFocusRequester.requestFocus() }
                    },
                    label = { Text("Translate") },
                    leadingIcon = { Icon(Icons.Rounded.Translate, null, Modifier.size(16.dp)) }
                )
            }
            AssistChip(
                onClick = {
                    if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    runCatching { promptFocusRequester.requestFocus() }
                },
                label = { Text("Ask Anything") },
                leadingIcon = { Icon(Icons.Rounded.QuestionAnswer, null, Modifier.size(16.dp)) }
            )
        }

        // Utility Toggles Row (Transcript + optional Pill)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            FilterChip(
                selected = settings.showLiveTranscript,
                onClick = onToggleTranscript,
                label = { Text("Transcript") },
                leadingIcon = { Icon(Icons.Rounded.Subtitles, null, Modifier.size(16.dp)) }
            )
            if (BuildConfig.ENABLE_SCREEN_CONTROL) {
                FilterChip(
                    selected = settings.floatingPillEnabled,
                    onClick = {
                        if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleFloatingPill()
                    },
                    label = { Text("Pill") },
                    leadingIcon = { Icon(Icons.Rounded.PictureInPictureAlt, null, Modifier.size(16.dp)) }
                )
            }
        }

        // Collapsible Live Transcript
        AnimatedVisibility(
            visible = settings.showLiveTranscript,
            enter = expandVertically(MotionSpecs.mediumSpring()) + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .heightIn(min = 84.dp, max = 185.dp)
            ) {
                if (transcript.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            "Live transcript appears here while talking or reading documents.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(transcript, key = { it.id }) { msg ->
                            TranscriptBubble(msg)
                        }
                    }
                }
            }
        }

        // Optional text composer (great for REST fallback or quiet mode)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                placeholder = { Text("Ask via text (or speak above)…") },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(promptFocusRequester)
            )
            FilledTonalIconButton(
                enabled = promptText.isNotBlank(),
                onClick = {
                    onSendPrompt(promptText)
                    promptText = ""
                }
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send prompt")
            }
        }

        Spacer(Modifier.height(12.dp))

        // Main Tactile Controls Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            // Mute Toggle
            FilledTonalIconButton(
                onClick = {
                    if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleMute()
                },
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = if (isMuted) "Unmute" else "Mute",
                    tint = if (isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
            }

            // Primary Start / Stop Button with spring press scale
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val pressScale by animateFloatAsState(
                targetValue = if (pressed) 0.93f else 1f,
                animationSpec = MotionSpecs.bouncySpring(),
                label = "btnScale"
            )
            Button(
                onClick = {
                    if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleVoice()
                },
                interactionSource = interactionSource,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .height(64.dp)
                    .width(156.dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
            ) {
                Icon(
                    if (isActive) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isActive) "Stop" else "Start Live",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            // Barge-In / Interrupt when speaking, else 1-tap Kill Switch
            if (sessionState == VoiceSessionState.SPEAKING) {
                FilledTonalIconButton(
                    onClick = {
                        if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onBargeIn()
                    },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(Icons.Rounded.PanTool, contentDescription = "Interrupt AI")
                }
            } else {
                FilledTonalIconButton(
                    onClick = {
                        if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onKillAll()
                    },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        Icons.Rounded.PowerSettingsNew,
                        contentDescription = "Kill Switch",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun TranscriptBubble(message: TranscriptMessage) {
    val bgColor = when (message.role) {
        TranscriptRole.USER -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        TranscriptRole.ASSISTANT -> MaterialTheme.colorScheme.surfaceVariant
        TranscriptRole.SYSTEM -> Color(0xFFFBBF24).copy(alpha = 0.12f)
    }
    val roleLabel = when (message.role) {
        TranscriptRole.USER -> "You"
        TranscriptRole.ASSISTANT -> "Assistant"
        TranscriptRole.SYSTEM -> "Safety / Status"
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(
                text = roleLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
