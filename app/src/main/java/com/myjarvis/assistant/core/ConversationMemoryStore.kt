package com.myjarvis.assistant.core

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class MemoryTurn(
    val role: String,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Encrypted short-term conversation memory (last 6-10 turns).
 * Uses AndroidKeyStore AES-256-GCM via CryptoKeyStore, is excluded from backups,
 * and is permanently cleared on Wipe & Reset or explicit Clear Memory.
 */
class ConversationMemoryStore(
    context: Context,
    private val crypto: CryptoKeyStore = CryptoKeyStore(),
    private val maxTurns: Int = AppConstants.MAX_MEMORY_TURNS
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun recordTurn(role: String, text: String) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return
        val turns = loadTurns().toMutableList()
        turns.add(MemoryTurn(role = role, text = cleanText.take(600)))
        saveTurns(trimTurns(turns, maxTurns))
    }

    @Synchronized
    fun loadTurns(): List<MemoryTurn> {
        val encrypted = prefs.getString(KEY_TURNS_ENC, null) ?: return emptyList()
        val decrypted = crypto.decrypt(encrypted) ?: run {
            prefs.edit().remove(KEY_TURNS_ENC).apply()
            return emptyList()
        }
        return deserializeTurns(decrypted)
    }

    @Synchronized
    fun saveTurns(turns: List<MemoryTurn>) {
        val trimmed = trimTurns(turns, maxTurns)
        if (trimmed.isEmpty()) {
            clear()
            return
        }
        val json = serializeTurns(trimmed)
        runCatching {
            val encrypted = crypto.encrypt(json)
            prefs.edit().putString(KEY_TURNS_ENC, encrypted).apply()
        }.onFailure { t ->
            SafeLogger.w("Memory", "Refused plaintext memory save (${t.javaClass.simpleName})")
        }
    }

    @Synchronized
    fun formatRestoreContext(): String? {
        return formatForPrompt(loadTurns())
    }

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "myjarvis_memory_prefs"
        private const val KEY_TURNS_ENC = "turns_enc"

        fun trimTurns(turns: List<MemoryTurn>, maxTurns: Int): List<MemoryTurn> {
            return if (turns.size > maxTurns) turns.takeLast(maxTurns) else turns
        }

        fun serializeTurns(turns: List<MemoryTurn>): String {
            val arr = JSONArray()
            turns.forEach { t ->
                arr.put(
                    JSONObject()
                        .put("role", t.role)
                        .put("text", t.text)
                        .put("ts", t.timestampMs)
                )
            }
            return arr.toString()
        }

        fun deserializeTurns(rawJson: String): List<MemoryTurn> {
            return try {
                val arr = JSONArray(rawJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val role = o.optString("role").trim()
                        val text = o.optString("text").trim()
                        val ts = o.optLong("ts", 0L)
                        if (role.isNotEmpty() && text.isNotEmpty()) {
                            add(MemoryTurn(role = role, text = text, timestampMs = ts))
                        }
                    }
                }
            } catch (_: Throwable) {
                emptyList()
            }
        }

        fun formatForPrompt(turns: List<MemoryTurn>): String? {
            if (turns.isEmpty()) return null
            return buildString {
                appendLine("Recent encrypted conversation context (continue naturally without reading this aloud):")
                turns.forEach { t ->
                    appendLine("- ${t.role}: ${t.text.take(300)}")
                }
            }.trim()
        }
    }
}
