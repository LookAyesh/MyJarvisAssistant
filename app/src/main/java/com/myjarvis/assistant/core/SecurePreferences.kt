package com.myjarvis.assistant.core

import android.content.Context
import android.content.SharedPreferences

/**
 * Stores secrets strictly encrypted with AndroidKeyStore (AES/GCM/NoPadding).
 * Refuses any plaintext fallback if encryption fails.
 */
class SecurePreferences(
    context: Context,
    private val crypto: CryptoKeyStore = CryptoKeyStore()
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedApiKey: String? = null

    fun saveApiKey(rawKey: String): Result<Unit> {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            deleteApiKey()
            return Result.success(Unit)
        }
        return runCatching {
            val encrypted = crypto.encrypt(trimmed)
            prefs.edit().putString(KEY_GEMINI_API_ENC, encrypted).apply()
            cachedApiKey = trimmed
        }.onFailure { t ->
            SafeLogger.e("SecurePrefs", "Encryption failed; refusing plaintext storage (${t.javaClass.simpleName})")
        }
    }

    fun getApiKey(): String? {
        cachedApiKey?.let { return it }
        val encrypted = prefs.getString(KEY_GEMINI_API_ENC, null) ?: return null
        val decrypted = crypto.decrypt(encrypted)
        if (decrypted == null) {
            SafeLogger.w("SecurePrefs", "Stored key could not be decrypted; clearing invalid entry")
            prefs.edit().remove(KEY_GEMINI_API_ENC).apply()
            return null
        }
        cachedApiKey = decrypted
        return decrypted
    }

    fun hasApiKey(): Boolean = !getApiKey().isNullOrBlank()

    fun deleteApiKey() {
        cachedApiKey = null
        prefs.edit().remove(KEY_GEMINI_API_ENC).apply()
    }

    fun wipeAll() {
        cachedApiKey = null
        prefs.edit().clear().apply()
        crypto.deleteKey()
    }

    companion object {
        private const val PREFS_NAME = "myjarvis_secure_prefs"
        private const val KEY_GEMINI_API_ENC = "gemini_api_key_enc"
    }
}
