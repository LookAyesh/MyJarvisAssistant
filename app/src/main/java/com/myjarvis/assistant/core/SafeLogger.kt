package com.myjarvis.assistant.core

import android.util.Log

/**
 * Privacy-safe logger that redacts API keys, query parameters, tokens, and numeric codes
 * before emitting anything to Logcat.
 */
object SafeLogger {
    private const val TAG_PREFIX = "MyJarvis/"

    private val queryKeyRegex = Regex("((?:[?&]|\\b)(?:key|api_key|token|auth)=)[^&\\s\"']+", RegexOption.IGNORE_CASE)
    private val headerKeyRegex = Regex("(x-goog-api-key\\s*[:=]\\s*)\\S+", RegexOption.IGNORE_CASE)
    private val bearerRegex = Regex("(Bearer\\s+)[A-Za-z0-9._\\-]+", RegexOption.IGNORE_CASE)
    private val googleApiKeyRegex = Regex("AIza[0-9A-Za-z\\-_]{20,}")
    private val otpHintRegex = Regex("(?i)((?:otp|code|pin|cvv|cvc)\\s*[:=]?\\s*)\\d{3,8}")

    fun redact(message: String): String {
        return message
            .replace(queryKeyRegex, "$1[REDACTED]")
            .replace(headerKeyRegex, "$1[REDACTED]")
            .replace(bearerRegex, "$1[REDACTED]")
            .replace(googleApiKeyRegex, "[REDACTED_KEY]")
            .replace(otpHintRegex, "$1[REDACTED]")
    }

    fun d(tag: String, message: String) {
        logSafe(Log.DEBUG, tag, message, null)
    }

    fun i(tag: String, message: String) {
        logSafe(Log.INFO, tag, message, null)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        logSafe(Log.WARN, tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        logSafe(Log.ERROR, tag, message, throwable)
    }

    private fun logSafe(priority: Int, tag: String, message: String, throwable: Throwable?) {
        val safeMsg = redact(message)
        val safeTag = (TAG_PREFIX + tag).take(23)
        try {
            when (priority) {
                Log.DEBUG -> Log.d(safeTag, safeMsg, throwable)
                Log.INFO -> Log.i(safeTag, safeMsg, throwable)
                Log.WARN -> if (throwable != null) Log.w(safeTag, safeMsg, throwable) else Log.w(safeTag, safeMsg)
                Log.ERROR -> if (throwable != null) Log.e(safeTag, safeMsg, throwable) else Log.e(safeTag, safeMsg)
            }
        } catch (_: Throwable) {
            // Ignored during pure JVM unit tests where android.util.Log is stubbed.
        }
    }
}
