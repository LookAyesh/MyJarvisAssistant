package com.myjarvis.assistant.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SafeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import kotlin.math.max

/**
 * Zero-permission document reader using Android's ACTION_OPEN_DOCUMENT Uri grants.
 * Supports PDFs (PdfRenderer page bitmaps + text stream extraction) and plain-text documents.
 */
class DocumentReader(private val context: Context) {

    suspend fun loadDocument(uri: Uri): Result<LoadedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri).orEmpty().lowercase()
            val displayName = resolveDisplayName(uri)
            val isPdf = mime == "application/pdf" || displayName.endsWith(".pdf", ignoreCase = true)

            if (isPdf) {
                val bytes = resolver.openInputStream(uri)?.use { stream ->
                    readCappedBytes(stream, MAX_PDF_BYTES)
                } ?: error("Unable to open selected PDF.")

                val pageCount = resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { it.pageCount }
                } ?: 0

                val extracted = PdfTextExtractor.extractText(bytes)
                val ocrText = if (extracted.length < 30 && pageCount > 0) {
                    runOcrOnPdfPages(uri.toString(), minOf(pageCount, 3))
                } else {
                    ""
                }
                val finalText = if (extracted.length >= 30) extracted else ocrText
                val likelyScanned = finalText.length < 30 && pageCount > 0
                LoadedDocument(
                    uriString = uri.toString(),
                    displayName = displayName,
                    isPdf = true,
                    pageCount = pageCount,
                    currentPageIndex = 0,
                    extractedText = if (finalText.isNotBlank()) {
                        if (ocrText.isNotBlank() && extracted.length < 30) {
                            "[Extracted via on-device ML Kit OCR]\n\n$finalText"
                        } else {
                            finalText
                        }
                    } else {
                        "No embedded text detected (this PDF may be scanned or image-based). Use Summarize Page or Ask via Voice to read the rendered page visually with Gemini."
                    },
                    isLikelyScanned = likelyScanned
                )
            } else {
                val bytes = resolver.openInputStream(uri)?.use { stream ->
                    readCappedBytes(stream, MAX_TEXT_BYTES)
                } ?: error("Unable to open selected document.")
                val text = String(bytes, StandardCharsets.UTF_8).trim()
                LoadedDocument(
                    uriString = uri.toString(),
                    displayName = displayName,
                    isPdf = false,
                    pageCount = 1,
                    currentPageIndex = 0,
                    extractedText = text.ifEmpty { "Selected document is empty." },
                    isLikelyScanned = false
                )
            }
        }.onFailure { t ->
            SafeLogger.w("DocReader", "Failed loading document: ${t.javaClass.simpleName}")
        }
    }

    suspend fun renderPdfPage(uriString: String, pageIndex: Int): DocumentPageRender? =
        withContext(Dispatchers.IO) {
            try {
                val uri = Uri.parse(uriString)
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount <= 0) return@withContext null
                        val safeIdx = pageIndex.coerceIn(0, renderer.pageCount - 1)
                        renderer.openPage(safeIdx).use { page ->
                            val maxEdge = max(page.width, page.height).coerceAtLeast(1)
                            val scale = AppConstants.SCREENSHOT_MAX_LONG_EDGE_PX.toFloat() / maxEdge.toFloat()
                            val width = (page.width * scale).toInt().coerceAtLeast(1)
                            val height = (page.height * scale).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val baos = ByteArrayOutputStream()
                            bitmap.compress(
                                Bitmap.CompressFormat.JPEG,
                                AppConstants.SCREENSHOT_JPEG_QUALITY,
                                baos
                            )
                            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                            DocumentPageRender(bitmap = bitmap, jpegBase64 = b64)
                        }
                    }
                }
            } catch (t: Throwable) {
                SafeLogger.w("DocReader", "PDF page render failed: ${t.javaClass.simpleName}")
                null
            }
        }

    private suspend fun runOcrOnPdfPages(uriString: String, maxPages: Int): String {
        val sb = StringBuilder()
        for (pageIdx in 0 until maxPages) {
            val rendered = renderPdfPage(uriString, pageIdx) ?: continue
            try {
                val pageText = OcrFallbackHelper.extractText(rendered.bitmap)
                if (!pageText.isNullOrBlank()) {
                    if (sb.isNotEmpty()) sb.append("\n\n")
                    sb.append("--- Page ${pageIdx + 1} ---\n").append(pageText)
                }
            } finally {
                runCatching { rendered.bitmap.recycle() }
            }
        }
        return sb.toString().trim()
    }

    private fun resolveDisplayName(uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull().orEmpty().ifBlank { uri.lastPathSegment ?: "Document" }
    }

    private fun readCappedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    companion object {
        private const val MAX_PDF_BYTES = 18 * 1024 * 1024
        private const val MAX_TEXT_BYTES = 200 * 1024
    }
}
