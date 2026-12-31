package com.myjarvis.assistant.accessibility

import androidx.compose.runtime.Immutable
import com.myjarvis.assistant.core.AppConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class PendingConfirmation(
    val token: String,
    val actionName: String,
    val targetLabel: String,
    val reason: String,
    val expiresAtMs: Long
)

private data class StoredConfirmation(
    val info: PendingConfirmation,
    val execute: () -> String
)

/**
 * Mandatory human confirmation gate for destructive or financial UI actions.
 * Issues single-use, short-lived, in-memory tokens that cannot be reused or forged by the LLM.
 */
class ConfirmationGate(
    private val ttlMs: Long = AppConstants.CONFIRMATION_TTL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val pending = ConcurrentHashMap<String, StoredConfirmation>()
    private val _activePrompt = MutableStateFlow<PendingConfirmation?>(null)
    val activePrompt: StateFlow<PendingConfirmation?> = _activePrompt.asStateFlow()

    fun requiresConfirmation(targetText: String, actionName: String = "tap"): Boolean {
        val combined = "$actionName $targetText"
        return DESTRUCTIVE_ACTION_REGEX.containsMatchIn(combined)
    }

    fun matchedKeyword(targetText: String, actionName: String = "tap"): String? {
        return DESTRUCTIVE_ACTION_REGEX.find("$actionName $targetText")?.value
    }

    fun requestConfirmation(
        actionName: String,
        targetLabel: String,
        reason: String,
        execute: () -> String
    ): PendingConfirmation {
        purgeExpired()
        val token = UUID.randomUUID().toString()
        val now = clockMs()
        val info = PendingConfirmation(
            token = token,
            actionName = actionName,
            targetLabel = targetLabel.take(120),
            reason = reason,
            expiresAtMs = now + ttlMs
        )
        pending[token] = StoredConfirmation(info, execute)
        _activePrompt.value = info
        return info
    }

    /**
     * Attempts to consume a single-use token and run the gated action.
     * Returns null if token is missing, already consumed, or expired.
     */
    fun confirmAndExecute(token: String): String? {
        val entry = pending.remove(token) ?: return null
        if (_activePrompt.value?.token == token) {
            _activePrompt.value = pending.values.firstOrNull()?.info
        }
        if (clockMs() > entry.info.expiresAtMs) {
            return null
        }
        return entry.execute()
    }

    /**
     * Pure validation helper that consumes a single-use token without executing a side effect.
     * Returns true strictly once before expiry.
     */
    fun consumeToken(token: String): Boolean {
        val entry = pending.remove(token) ?: return false
        if (_activePrompt.value?.token == token) {
            _activePrompt.value = pending.values.firstOrNull()?.info
        }
        return clockMs() <= entry.info.expiresAtMs
    }

    fun cancel(token: String) {
        pending.remove(token)
        if (_activePrompt.value?.token == token) {
            _activePrompt.value = pending.values.firstOrNull()?.info
        }
    }

    fun clearAll() {
        pending.clear()
        _activePrompt.value = null
    }

    private fun purgeExpired() {
        val now = clockMs()
        val expiredKeys = pending.entries.filter { now > it.value.info.expiresAtMs }.map { it.key }
        expiredKeys.forEach { pending.remove(it) }
        val active = _activePrompt.value
        if (active != null && now > active.expiresAtMs) {
            _activePrompt.value = pending.values.firstOrNull()?.info
        }
    }

    companion object {
        val DESTRUCTIVE_ACTION_REGEX = Regex(
            "(?i)\\b(send|pay|buy|order|delete|remove|transfer|confirm|post|uninstall|call|submit|approve)\\b"
        )
    }
}
