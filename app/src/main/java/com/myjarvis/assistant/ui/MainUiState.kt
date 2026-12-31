package com.myjarvis.assistant.ui

import androidx.compose.runtime.Immutable
import com.myjarvis.assistant.pdf.LoadedDocument

@Immutable
data class PermissionChecklist(
    val microphoneGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val overlayGranted: Boolean = false,
    val accessibilityGranted: Boolean = false
)

@Immutable
data class KeyTestState(
    val isTesting: Boolean = false,
    val successMessage: String? = null,
    val errorMessage: String? = null
)

@Immutable
data class DocumentUiState(
    val isLoading: Boolean = false,
    val document: LoadedDocument? = null,
    val currentPageIndex: Int = 0,
    val errorMessage: String? = null,
    val summaryText: String = "",
    val isSummarizing: Boolean = false
)

@Immutable
data class PendingShareUiState(
    val text: String? = null,
    val hasImage: Boolean = false,
    val label: String = ""
)
