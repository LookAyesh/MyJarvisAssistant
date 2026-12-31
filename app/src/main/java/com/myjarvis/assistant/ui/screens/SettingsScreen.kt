package com.myjarvis.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.myjarvis.assistant.accessibility.PrivacyBlocklist
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.AppSettings
import com.myjarvis.assistant.core.DEFAULT_ACCENT_PRESETS
import com.myjarvis.assistant.core.DensityMode
import com.myjarvis.assistant.core.LanguagePreference
import com.myjarvis.assistant.core.PersonaPreset
import com.myjarvis.assistant.core.PillEdgeSnap
import com.myjarvis.assistant.core.ResponseLength
import com.myjarvis.assistant.core.ThemeMode
import com.myjarvis.assistant.core.VisualizerStyle
import com.myjarvis.assistant.ui.KeyTestState
import com.myjarvis.assistant.ui.components.HexColorPickerDialog
import com.myjarvis.assistant.ui.components.VoiceVisualizer
import com.myjarvis.assistant.ui.theme.AccentUtils
import com.myjarvis.assistant.ui.theme.LocalJarvisExtras
import com.myjarvis.assistant.voice.VoiceSessionState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    hasSavedApiKey: Boolean,
    keyTestState: KeyTestState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTogglePill: (Boolean) -> Unit,
    onTestAndSaveKey: (String) -> Unit,
    onAddBlockedPackage: (String) -> Unit,
    onRemoveBlockedPackage: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onShowRestrictedDialog: () -> Unit,
    onClearMemory: () -> Unit = {},
    onAudioOutputModeSelected: (com.myjarvis.assistant.core.AudioOutputMode) -> Unit = {},
    onBankingModePause: () -> Unit = {},
    onDeleteKeyAndReset: () -> Unit,
    onBack: () -> Unit
) {
    val extras = LocalJarvisExtras.current
    val haptics = LocalHapticFeedback.current

    var showHexPicker by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showDefaultBlocklist by remember { mutableStateOf(false) }
    var newBlockedPkg by remember { mutableStateOf("") }
    var newKeyInput by remember { mutableStateOf("") }

    fun hapticTick() {
        if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = extras.spacingUnit, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Settings & Customization Studio", style = MaterialTheme.typography.titleLarge)
        }

        // ── 1. APPEARANCE & VISUALIZER ──────────────────────────────────────
        SectionCard("Appearance & Behavior") {
            Text("Theme", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = {
                            hapticTick()
                            onUpdateSettings { it.copy(themeMode = mode) }
                        },
                        label = { Text(mode.label) }
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Accent Color (${AccentUtils.toHexString(settings.accentHex)})", style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { showHexPicker = true }) {
                    Icon(Icons.Rounded.ColorLens, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.padding(2.dp))
                    Text("Custom Hex")
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DEFAULT_ACCENT_PRESETS.forEach { preset ->
                    val selected = settings.accentHex == preset.argbHex
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(preset.argbHex))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable {
                                hapticTick()
                                onUpdateSettings { it.copy(accentHex = preset.argbHex) }
                            }
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Voice Visualizer Style", style = MaterialTheme.typography.labelLarge)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center
            ) {
                VoiceVisualizer(
                    state = VoiceSessionState.LISTENING,
                    rmsLevel = 0.42f,
                    style = settings.visualizerStyle,
                    glowIntensity = settings.glowIntensity,
                    sizeScale = settings.visualizerSize * 0.62f
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VisualizerStyle.entries.forEach { vs ->
                    FilterChip(
                        selected = settings.visualizerStyle == vs,
                        onClick = {
                            hapticTick()
                            onUpdateSettings { it.copy(visualizerStyle = vs) }
                        },
                        label = { Text(vs.label) }
                    )
                }
            }

            LabeledSlider(
                label = "Glow Intensity",
                value = settings.glowIntensity,
                range = 0f..1f,
                display = "${(settings.glowIntensity * 100).toInt()}%"
            ) { v -> onUpdateSettings { it.copy(glowIntensity = v) } }

            LabeledSlider(
                label = "Visualizer Size",
                value = settings.visualizerSize,
                range = 0.6f..1.4f,
                display = "${(settings.visualizerSize * 100).toInt()}%"
            ) { v -> onUpdateSettings { it.copy(visualizerSize = v) } }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Font & Spacing Density", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DensityMode.entries.forEach { dm ->
                    FilterChip(
                        selected = settings.densityMode == dm,
                        onClick = {
                            hapticTick()
                            onUpdateSettings { it.copy(densityMode = dm) }
                        },
                        label = { Text(dm.label) }
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Companion Avatar", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.myjarvis.assistant.core.CompanionStyle.entries.forEach { cs ->
                    FilterChip(
                        selected = settings.companionStyle == cs,
                        onClick = {
                            hapticTick()
                            onUpdateSettings { it.copy(companionStyle = cs) }
                        },
                        label = { Text(cs.label) }
                    )
                }
            }

            SettingToggle("Live Transcript", "Show streaming captions on Home", settings.showLiveTranscript) { v ->
                onUpdateSettings { it.copy(showLiveTranscript = v) }
            }
            SettingToggle("Haptic Feedback", "Subtle tactile taps on controls & pill snap", settings.hapticFeedbackEnabled) { v ->
                onUpdateSettings { it.copy(hapticFeedbackEnabled = v) }
            }
            SettingToggle("Startup Greeting", "Brief welcome when Live session connects", settings.startupGreeting) { v ->
                onUpdateSettings { it.copy(startupGreeting = v) }
            }
            SettingToggle("Reduce Motion", "Minimize spring bounce & continuous motion", settings.reduceMotion) { v ->
                onUpdateSettings { it.copy(reduceMotion = v) }
            }
        }

        // ── 2. FLOATING OVERLAY CUSTOMIZATION (Full flavor only) ────────────
        if (com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) {
            SectionCard("Floating Companion Overlay") {
                SettingToggle(
                    "Enable Floating Overlay",
                    "Circular companion or minimal pill with long-press quick menu",
                    settings.floatingPillEnabled
                ) { enabled ->
                    hapticTick()
                    onTogglePill(enabled)
                }
                Text("Overlay Style", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.myjarvis.assistant.core.OverlayStyle.entries.forEach { os ->
                        FilterChip(
                            selected = settings.overlayStyle == os,
                            onClick = {
                                hapticTick()
                                onUpdateSettings { it.copy(overlayStyle = os) }
                            },
                            label = { Text(os.label) }
                        )
                    }
                }
                LabeledSlider(
                    label = "Overlay Size",
                    value = settings.pillSize,
                    range = 0.75f..1.35f,
                    display = "${(settings.pillSize * 100).toInt()}%"
                ) { v -> onUpdateSettings { it.copy(pillSize = v) } }
                LabeledSlider(
                    label = "Overlay Opacity",
                    value = settings.pillOpacity,
                    range = 0.35f..1f,
                    display = "${(settings.pillOpacity * 100).toInt()}%"
                ) { v -> onUpdateSettings { it.copy(pillOpacity = v) } }

                Text("Edge Snap Preference", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillEdgeSnap.entries.forEach { snap ->
                        FilterChip(
                            selected = settings.pillEdgeSnap == snap,
                            onClick = { onUpdateSettings { it.copy(pillEdgeSnap = snap) } },
                            label = { Text(snap.label) }
                        )
                    }
                }

                SettingToggle("Idle Auto-Fade", "Fade overlay opacity gently when inactive", settings.pillAutoFade) { v ->
                    onUpdateSettings { it.copy(pillAutoFade = v) }
                }
                SettingToggle("Show Read Screen Button", "Include quick manual screen read button (Pill mode)", settings.pillShowReadScreen) { v ->
                    onUpdateSettings { it.copy(pillShowReadScreen = v) }
                }
                SettingToggle("Show Kill Switch Button", "Keep 1-tap emergency stop visible (Pill mode)", settings.pillShowKillSwitch) { v ->
                    onUpdateSettings { it.copy(pillShowKillSwitch = v) }
                }
            }
        }

        // ── 3. PERSONALITY, AUDIO & VOICE ───────────────────────────────────
        SectionCard("Assistant Personality, Audio & Voice") {
            Text("Audio Output (switches live during call)", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.myjarvis.assistant.core.AudioOutputMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.audioOutputMode == mode,
                        onClick = {
                            hapticTick()
                            onAudioOutputModeSelected(mode)
                        },
                        label = { Text(mode.label) }
                    )
                }
            }

            OutlinedTextField(
                value = settings.assistantName,
                onValueChange = { name -> onUpdateSettings { it.copy(assistantName = name.take(28)) } },
                label = { Text("Assistant Name") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Text("Persona Preset", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PersonaPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = settings.personaPreset == preset,
                        onClick = {
                            hapticTick()
                            onUpdateSettings { it.copy(personaPreset = preset) }
                        },
                        label = { Text(preset.label) }
                    )
                }
            }

            OutlinedTextField(
                value = settings.customSystemPrompt,
                onValueChange = { prompt -> onUpdateSettings { it.copy(customSystemPrompt = prompt.take(1000)) } },
                label = { Text("Custom System Prompt (Optional override)") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Text("Gemini Voice", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppConstants.GEMINI_VOICES.forEach { voice ->
                    FilterChip(
                        selected = settings.selectedVoice == voice,
                        onClick = {
                            hapticTick()
                            onUpdateSettings { it.copy(selectedVoice = voice) }
                        },
                        label = { Text(voice) }
                    )
                }
            }

            Text("Language Preference", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LanguagePreference.entries.forEach { lang ->
                    FilterChip(
                        selected = settings.languagePreference == lang,
                        onClick = { onUpdateSettings { it.copy(languagePreference = lang) } },
                        label = { Text(lang.label) }
                    )
                }
            }

            Text("Response Length", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ResponseLength.entries.forEach { len ->
                    FilterChip(
                        selected = settings.responseLength == len,
                        onClick = { onUpdateSettings { it.copy(responseLength = len) } },
                        label = { Text(len.label) }
                    )
                }
            }
        }

        // ── 4. PRIVACY, BLOCKLIST & API KEY ─────────────────────────────────
        SectionCard("Privacy, Safety & API Key") {
            SettingToggle(
                "Live Web Lookup",
                "Allow HTTPS Wikipedia, DuckDuckGo & Google News RSS lookups (wrapped as untrusted data)",
                settings.liveWebLookupEnabled
            ) { enabled ->
                hapticTick()
                onUpdateSettings { it.copy(liveWebLookupEnabled = enabled) }
            }

            OutlinedButton(
                onClick = {
                    hapticTick()
                    onClearMemory()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clear Encrypted Conversation Memory")
            }

            if (com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) {
                Button(
                    onClick = {
                        hapticTick()
                        onBankingModePause()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Banking Mode (Pause Voice, Overlay & Accessibility)")
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            if (com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "Fail-closed blocklist (${PrivacyBlocklist.DEFAULT_BLOCKED_PACKAGES.size} built-in + ${settings.customBlockedPackages.size} custom)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newBlockedPkg,
                        onValueChange = { newBlockedPkg = it },
                        placeholder = { Text("com.example.bank") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onAddBlockedPackage(newBlockedPkg)
                            newBlockedPkg = ""
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add package")
                    }
                }

                if (settings.customBlockedPackages.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        settings.customBlockedPackages.sorted().forEach { pkg ->
                            InputChip(
                                selected = true,
                                onClick = { onRemoveBlockedPackage(pkg) },
                                label = { Text(pkg) },
                                trailingIcon = { Icon(Icons.Rounded.Close, "Remove", Modifier.size(16.dp)) }
                            )
                        }
                    }
                }

                TextButton(onClick = { showDefaultBlocklist = !showDefaultBlocklist }) {
                    Text(if (showDefaultBlocklist) "Hide Built-in Protected Apps" else "View Built-in Protected Apps")
                }
                if (showDefaultBlocklist) {
                    Text(
                        PrivacyBlocklist.DEFAULT_BLOCKED_PACKAGES.sorted().joinToString("\n"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("System Settings Shortcuts (auto-hides pill)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenAccessibilitySettings) { Text("Accessibility") }
                    OutlinedButton(onClick = onOpenOverlaySettings) { Text("Overlay") }
                    OutlinedButton(onClick = onOpenNotificationSettings) { Text("Notifications") }
                    OutlinedButton(onClick = onShowRestrictedDialog) { Text("Restricted Guide") }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = Color(0xFF34D399))
                    Text(
                        "VoiceLite build: Accessibility, Overlay & screen reading are completely stripped.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF34D399)
                    )
                }
                OutlinedButton(onClick = onOpenNotificationSettings) { Text("Notifications") }
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(
                if (hasSavedApiKey) "API Key: Encrypted in AndroidKeyStore" else "API Key: Not configured",
                style = MaterialTheme.typography.labelLarge
            )
            OutlinedTextField(
                value = newKeyInput,
                onValueChange = { newKeyInput = it },
                placeholder = { Text("Enter new Gemini API key to replace") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                enabled = !keyTestState.isTesting && newKeyInput.isNotBlank(),
                onClick = {
                    onTestAndSaveKey(newKeyInput)
                    newKeyInput = ""
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (keyTestState.isTesting) "Verifying…" else "Verify & Update Key")
            }
            keyTestState.successMessage?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = Color(0xFF34D399))
            }
            keyTestState.errorMessage?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { showResetConfirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                Spacer(Modifier.padding(4.dp))
                Text("Delete API Key / Reset All")
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    if (showHexPicker) {
        HexColorPickerDialog(
            initialHex = settings.accentHex,
            onDismiss = { showHexPicker = false },
            onColorSelected = { argb ->
                onUpdateSettings { it.copy(accentHex = argb) }
                showHexPicker = false
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Delete API Key & Reset?") },
            text = {
                Text("This permanently wipes your encrypted API key, custom blocklist, persona, and all local appearance settings from this device.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showResetConfirm = false
                        onDeleteKeyAndReset()
                    }
                ) {
                    Text("Wipe & Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(display, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}

@Composable
private fun SettingToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
