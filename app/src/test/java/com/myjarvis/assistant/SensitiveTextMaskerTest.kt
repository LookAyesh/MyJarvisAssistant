package com.myjarvis.assistant

import com.myjarvis.assistant.accessibility.SensitiveTextMasker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveTextMaskerTest {

    @Test
    fun detectsPasswordInputTypes() {
        // TYPE_CLASS_TEXT (0x1) | TYPE_TEXT_VARIATION_PASSWORD (0x80)
        assertTrue(SensitiveTextMasker.isPasswordInputType(0x81))
        // TYPE_CLASS_TEXT (0x1) | TYPE_TEXT_VARIATION_VISIBLE_PASSWORD (0x90)
        assertTrue(SensitiveTextMasker.isPasswordInputType(0x91))
        // TYPE_CLASS_TEXT (0x1) | TYPE_TEXT_VARIATION_WEB_PASSWORD (0xe0)
        assertTrue(SensitiveTextMasker.isPasswordInputType(0xe1))
        // TYPE_CLASS_NUMBER (0x2) | TYPE_NUMBER_VARIATION_PASSWORD (0x10)
        assertTrue(SensitiveTextMasker.isPasswordInputType(0x12))
        // Plain text (0x1) & normal email (0x21)
        assertFalse(SensitiveTextMasker.isPasswordInputType(0x01))
        assertFalse(SensitiveTextMasker.isPasswordInputType(0x21))
    }

    @Test
    fun masksOtpCodesInPrefixAndSuffixFormats() {
        val msg1 = "Your OTP is 482913 for login."
        val masked1 = SensitiveTextMasker.mask(msg1)
        assertFalse(masked1.contains("482913"))
        assertTrue(masked1.contains("[REDACTED_OTP]"))

        val msg2 = "73920145 is your verification code. Do not share."
        val masked2 = SensitiveTextMasker.mask(msg2)
        assertFalse(masked2.contains("73920145"))
        assertTrue(masked2.contains("[REDACTED_OTP]"))

        val msg3 = "Auth code: 1942"
        val masked3 = SensitiveTextMasker.mask(msg3)
        assertFalse(masked3.contains("1942"))
    }

    @Test
    fun masksCardNumbersAndCvvPinSecrets() {
        val cardMsg = "Card 4532 0151 1283 0366 CVV 842 and UPI PIN: 4590"
        val masked = SensitiveTextMasker.mask(cardMsg)
        assertFalse(masked.contains("4532"))
        assertFalse(masked.contains("0366"))
        assertFalse(masked.contains("842"))
        assertFalse(masked.contains("4590"))
        assertTrue(masked.contains("[REDACTED_CARD]"))
        assertTrue(masked.contains("[REDACTED_SECRET]"))
    }

    @Test
    fun masksGoogleApiKeysAndBearerTokens() {
        val secretMsg = "Header Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.abc AIzaSyD1234567890abcdefghijklmno"
        val masked = SensitiveTextMasker.mask(secretMsg)
        assertFalse(masked.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(masked.contains("AIzaSyD1234567890"))
        assertTrue(masked.contains("[REDACTED_TOKEN]"))
        assertTrue(masked.contains("[REDACTED_KEY]"))
    }

    @Test
    fun preservesNormalNonSensitiveScreenText() {
        val safe = "Meeting tomorrow at 10:30 AM in Conference Room 4B. Order coffee?"
        val masked = SensitiveTextMasker.mask(safe)
        assertTrue(masked.contains("10:30 AM"))
        assertTrue(masked.contains("Conference Room 4B"))
        assertFalse(masked.contains("REDACTED"))
    }
}
