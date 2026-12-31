package com.myjarvis.assistant.pdf

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable

@Immutable
data class LoadedDocument(
    val uriString: String,
    val displayName: String,
    val isPdf: Boolean,
    val pageCount: Int,
    val currentPageIndex: Int,
    val extractedText: String,
    val isLikelyScanned: Boolean
)

data class DocumentPageRender(
    val bitmap: Bitmap,
    val jpegBase64: String
)
