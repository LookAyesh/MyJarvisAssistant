package com.myjarvis.assistant.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.myjarvis.assistant.ui.KeyTestState
import com.myjarvis.assistant.ui.PermissionChecklist
import com.myjarvis.assistant.ui.theme.LocalJarvisExtras

@Composable
fun OnboardingScreen(
    assistantName: String,
    hasSavedApiKey: Boolean,
    keyTestState: KeyTestState,
    permissions: PermissionChecklist,
    onTestKey: (String) -> Unit,
    onOpenAiStudio: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onShowRestrictedDialog: () -> Unit,
    onContinue: () -> Unit
) {
    val extras = LocalJarvisExtras.current
    val haptics = LocalHapticFeedback.current
    var apiKeyInput by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = extras.spacingUnit, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Welcome to $assistantName",
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = "Your privacy-first voice & screen companion. Your API key stays hardware-encrypted in AndroidKeyStore and never leaves this device except in direct HTTPS/WSS headers to Gemini.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // API Key Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Gemini API Key", style = MaterialTheme.typography.titleMedium)
                }

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    placeholder = { Text(if (hasSavedApiKey) "Saved securely (enter to replace)" else "Paste AIza… key") },
                    singleLine = true,
                    visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { revealKey = !revealKey }) {
                            Icon(
                                if (revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle key visibility"
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onOpenAiStudio) {
                        Text("Get key at aistudio.google.com")
                    }
                    Button(
                        enabled = !keyTestState.isTesting && (apiKeyInput.isNotBlank() || hasSavedApiKey),
                        onClick = {
                            if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTestKey(apiKeyInput)
                        }
                    ) {
                        if (keyTestState.isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("Test & Save")
                        }
                    }
                }

                AnimatedVisibility(visible = keyTestState.successMessage != null) {
                    Surface(
                        color = Color(0xFF34D399).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = keyTestState.successMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF34D399),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }
                AnimatedVisibility(visible = keyTestState.errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = keyTestState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }
            }
        }

        // 4-Item Permission Checklist
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Permission Checklist (Minimal Only)", style = MaterialTheme.typography.titleMedium)

                ChecklistRow(
                    icon = Icons.Rounded.Mic,
                    title = "Microphone",
                    subtitle = "Real-time voice conversation (only while active)",
                    granted = permissions.microphoneGranted,
                    onClick = onRequestMic
                )
                ChecklistRow(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifications",
                    subtitle = "Shows persistent live mic indicator & Stop/Kill buttons",
                    granted = permissions.notificationsGranted,
                    onClick = onRequestNotifications
                )
                if (com.myjarvis.assistant.BuildConfig.ENABLE_SCREEN_CONTROL) {
                    ChecklistRow(
                        icon = Icons.Rounded.Layers,
                        title = "Floating Overlay",
                        subtitle = "Manual draggable pill with Read Screen & Kill Switch",
                        granted = permissions.overlayGranted,
                        onClick = onOpenOverlaySettings
                    )
                    ChecklistRow(
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "Accessibility (Optional)",
                        subtitle = "Manual screen reading & user-confirmed taps only",
                        granted = permissions.accessibilityGranted,
                        onClick = onOpenAccessibilitySettings
                    )

                    TextButton(
                        onClick = onShowRestrictedDialog,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Restricted Settings Guide (Android 13–16)")
                    }
                } else {
                    Text(
                        "VoiceLite build: zero Overlay or Accessibility permissions required.",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF34D399)
                    )
                }
            }
        }

        Button(
            onClick = {
                if (extras.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onContinue()
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text(
                if (hasSavedApiKey) "Enter $assistantName" else "Continue to App",
                style = MaterialTheme.typography.labelLarge
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ChecklistRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
            contentDescription = null,
            tint = if (granted) Color(0xFF34D399) else MaterialTheme.colorScheme.primary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Text(
                "Ready",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF34D399)
            )
        } else {
            OutlinedButton(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Allow")
            }
        }
    }
}
