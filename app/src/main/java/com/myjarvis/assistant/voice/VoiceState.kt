package com.myjarvis.assistant.voice

import androidx.compose.runtime.Immutable

enum class VoiceSessionState(val label: String) {
    IDLE("Ready"),
    CONNECTING("Connecting…"),
    LISTENING("Listening"),
    THINKING("Thinking…"),
    SPEAKING("Speaking"),
    ERROR("Attention Needed")
}

enum class TranscriptRole {
    USER,
    ASSISTANT,
    SYSTEM
}

@Immutable
data class TranscriptMessage(
    val id: Long,
    val role: TranscriptRole,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class VoiceError(
    val title: String,
    val message: String,
    val httpCode: Int? = null,
    val isAuthError: Boolean = false,
    val isQuotaError: Boolean = false,
    val isRetryable: Boolean = true
)
