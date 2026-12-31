package com.myjarvis.assistant.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Saves user-picked companion images (PNG/WebP/GIF) strictly into app-private filesDir/companions/
 * using zero-permission Android Photo Picker Uri grants.
 */
object CustomCompanionStore {
    private const val DIR_NAME = "companions"
    private const val MAX_BYTES = 8 * 1024 * 1024 // 8 MB safety cap

    suspend fun saveFromUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri).orEmpty().lowercase()
            val ext = when {
                mime.contains("gif") -> "gif"
                mime.contains("webp") -> "webp"
                mime.contains("png") -> "png"
                else -> "jpg"
            }
            val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
            // Keep only the active custom companion image cleanly.
            dir.listFiles()?.forEach { runCatching { it.delete() } }
            val outFile = File(dir, "custom_companion_${System.currentTimeMillis()}.$ext")

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_BYTES) error("Image exceeds 8 MB limit.")
                        output.write(buf, 0, read)
                    }
                }
            } ?: error("Could not read selected image.")
            outFile.absolutePath
        }.onFailure { t ->
            SafeLogger.w("CompanionStore", "Failed saving custom companion: ${t.javaClass.simpleName}")
        }
    }

    fun clearAll(context: Context) {
        runCatching {
            val dir = File(context.filesDir, DIR_NAME)
            dir.listFiles()?.forEach { it.delete() }
        }
    }
}
