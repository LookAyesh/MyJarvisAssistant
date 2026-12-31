package com.myjarvis.assistant.accessibility

/**
 * Masks sensitive credentials (passwords, PINs, OTP codes, card numbers, CVVs, API keys)
 * before any screen text is sent to the LLM.
 */
object SensitiveTextMasker {

    // Android InputType constants replicated to keep this class pure JVM-testable.
    private const val TYPE_MASK_CLASS = 0x0000000f
    private const val TYPE_MASK_VARIATION = 0x00000ff0
    private const val TYPE_CLASS_TEXT = 0x00000001
    private const val TYPE_CLASS_NUMBER = 0x00000002
    private const val TYPE_TEXT_VARIATION_PASSWORD = 0x00000080
    private const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090
    private const val TYPE_TEXT_VARIATION_WEB_PASSWORD = 0x000000e0
    private const val TYPE_NUMBER_VARIATION_PASSWORD = 0x00000010

    // Context-aware OTP / verification code patterns (4-8 digits)
    private val otpPrefixRegex = Regex(
        "(?i)\\b((?:otp|one[-\\s]?time(?:\\s+password|\\s+code)?|verification\\s+code|security\\s+code|auth(?:entication)?\\s+code|login\\s+code|2fa(?:\\s+code)?|mfa(?:\\s+code)?|reset\\s+code|code)\\s*(?:is|:|-|=|\\s)\\s*)\\d{4,8}\\b"
    )
    private val otpSuffixRegex = Regex(
        "(?i)\\b(\\d{4,8})(\\s+(?:is\\s+your\\s+)?(?:otp|one[-\\s]?time\\s+password|verification\\s+code|security\\s+code|login\\s+code)\\b)"
    )

    // CVV / CVC / CID / PIN / Passcode / MPIN
    private val cvvPinRegex = Regex(
        "(?i)\\b((?:cvv|cvc|cid|cvv2|pin|mpin|upi\\s*pin|atm\\s*pin|passcode|password|pwd)\\s*(?:is|:|-|=|\\s)\\s*)[^\\s,;]{3,16}"
    )

    // Card-like sequences of 13-19 digits with optional spaces or hyphens
    private val cardCandidateRegex = Regex("(?<!\\d)(?:\\d[ -]?){13,19}(?!\\d)")

    // Secrets / tokens
    private val apiKeyRegex = Regex("AIza[0-9A-Za-z\\-_]{20,}")
    private val bearerRegex = Regex("(?i)(Bearer\\s+)[A-Za-z0-9._\\-]+")

    fun isPasswordInputType(inputType: Int): Boolean {
        val inputClass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        return when (inputClass) {
            TYPE_CLASS_TEXT -> variation == TYPE_TEXT_VARIATION_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_WEB_PASSWORD
            TYPE_CLASS_NUMBER -> variation == TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    fun mask(rawText: String): String {
        if (rawText.isEmpty()) return rawText

        var masked = rawText
        // 1. Mask card numbers first (before shorter digit regexes touch them)
        masked = cardCandidateRegex.replace(masked) { match ->
            val digitsOnly = match.value.filter { it.isDigit() }
            if (digitsOnly.length in 13..19 && (isValidLuhn(digitsOnly) || isFourDigitGrouped(match.value))) {
                "[REDACTED_CARD]"
            } else {
                match.value
            }
        }

        // 2. Mask API keys & bearer tokens
        masked = apiKeyRegex.replace(masked, "[REDACTED_KEY]")
        masked = bearerRegex.replace(masked, "$1[REDACTED_TOKEN]")

        // 3. Mask CVV / PIN / Password literals
        masked = cvvPinRegex.replace(masked) { match ->
            val prefix = match.groupValues[1]
            "${prefix}[REDACTED_SECRET]"
        }

        // 4. Mask OTP / verification codes (both "OTP is 123456" and "123456 is your OTP")
        masked = otpPrefixRegex.replace(masked) { match ->
            "${match.groupValues[1]}[REDACTED_OTP]"
        }
        masked = otpSuffixRegex.replace(masked) { match ->
            "[REDACTED_OTP]${match.groupValues[2]}"
        }

        return masked
    }

    private fun isFourDigitGrouped(raw: String): Boolean {
        val trimmed = raw.trim()
        return Regex("^\\d{4}[ -]\\d{4}[ -]\\d{4}[ -]\\d{1,7}$").matches(trimmed)
    }

    internal fun isValidLuhn(digits: String): Boolean {
        if (digits.length < 13 || digits.any { !it.isDigit() }) return false
        var sum = 0
        var doubleIt = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (doubleIt) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            doubleIt = !doubleIt
        }
        return sum % 10 == 0
    }
}
