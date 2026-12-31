package com.myjarvis.assistant.pdf

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.myjarvis.assistant.core.SafeLogger
import kotlinx.coroutines.tasks.await

/**
 * Optional on-device ML Kit OCR fallback for scanned English & Hindi/Devanagari PDF pages.
 * Fails gracefully to null so callers can fall back to Gemini Vision JPEGs when Play Services is absent.
 */
object OcrFallbackHelper {

    suspend fun extractText(bitmap: Bitmap): String? {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val latinText = runLatinOcr(image)
            val devanagariText = if (needsDevanagariPass(latinText)) {
                runDevanagariOcr(image)
            } else {
                ""
            }

            val combined = when {
                devanagariText.length > latinText.length && containsDevanagari(devanagariText) -> devanagariText
                latinText.isNotBlank() && devanagariText.isNotBlank() && containsDevanagari(devanagariText) ->
                    "$latinText\n\n$devanagariText"
                latinText.isNotBlank() -> latinText
                else -> devanagariText
            }.trim()

            combined.takeIf { it.isNotEmpty() }
        } catch (t: Throwable) {
            SafeLogger.w("OCR", "ML Kit OCR unavailable (${t.javaClass.simpleName}); falling back to Vision JPEG")
            null
        }
    }

    private suspend fun runLatinOcr(image: InputImage): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            recognizer.process(image).await().text.orEmpty().trim()
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private suspend fun runDevanagariOcr(image: InputImage): String {
        val recognizer = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        return try {
            recognizer.process(image).await().text.orEmpty().trim()
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private fun needsDevanagariPass(latinText: String): Boolean {
        // Run Devanagari recognizer whenever Latin OCR is sparse or contains garbled high-bit symbols.
        return latinText.length < 40 || latinText.count { it == '?' || it == '\uFFFD' } >= 2
    }

    private fun containsDevanagari(text: String): Boolean {
        return text.any { ch -> ch in '\u0900'..'\u097F' }
    }
}
