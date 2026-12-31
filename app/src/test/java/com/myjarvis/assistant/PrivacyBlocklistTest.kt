package com.myjarvis.assistant

import com.myjarvis.assistant.accessibility.PrivacyBlocklist
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyBlocklistTest {

    @Test
    fun failsClosedOnNullOrBlankPackage() {
        assertTrue(PrivacyBlocklist.isBlocked(null))
        assertTrue(PrivacyBlocklist.isBlocked(""))
        assertTrue(PrivacyBlocklist.isBlocked("   "))
        assertNotNull(PrivacyBlocklist.getBlockedReason(null))
    }

    @Test
    fun blocksCommonUpiAndBankingApps() {
        val sensitiveApps = listOf(
            "com.google.android.apps.nbu.paisa.user", // GPay
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp",
            "com.sbi.lotusintouch",
            "com.snapwork.hdfc",
            "com.csam.icici.bank.imobile",
            "com.axis.mobile",
            "com.msf.kbank.mobile"
        )
        sensitiveApps.forEach { pkg ->
            assertTrue("Expected blocked: $pkg", PrivacyBlocklist.isBlocked(pkg))
            assertNotNull(PrivacyBlocklist.getBlockedReason(pkg))
        }
    }

    @Test
    fun blocksPasswordManagersAndAuthenticators() {
        val securityApps = listOf(
            "com.x8bit.bitwarden",
            "com.onepassword.android",
            "com.kunzisoft.keepass.free",
            "com.google.android.apps.authenticator2",
            "com.azure.authenticator",
            "com.authy.authy",
            "com.android.keychain"
        )
        securityApps.forEach { pkg ->
            assertTrue("Expected blocked: $pkg", PrivacyBlocklist.isBlocked(pkg))
        }
    }

    @Test
    fun blocksCustomAddedPackagesAndSubpackages() {
        val custom = setOf("com.mycompany.vault")
        assertTrue(PrivacyBlocklist.isBlocked("com.mycompany.vault", custom))
        assertTrue(PrivacyBlocklist.isBlocked("com.mycompany.vault.login", custom))
        assertFalse(PrivacyBlocklist.isBlocked("com.mycompany.notes", custom))
    }

    @Test
    fun blocksUnknownAppsMatchingSensitiveTokens() {
        assertTrue(PrivacyBlocklist.isBlocked("in.newfintech.mobilebanking"))
        assertTrue(PrivacyBlocklist.isBlocked("com.example.crypto.wallet"))
        assertTrue(PrivacyBlocklist.isBlocked("com.example.upiapp.beta"))
    }

    @Test
    fun allowsOrdinaryNonFinancialApps() {
        val safeApps = listOf(
            "com.myjarvis.assistant",
            "com.android.chrome",
            "com.google.android.youtube",
            "com.spotify.music",
            "com.google.android.gm",
            "com.whatsapp"
        )
        safeApps.forEach { pkg ->
            assertFalse("Expected allowed: $pkg", PrivacyBlocklist.isBlocked(pkg))
            assertNull(PrivacyBlocklist.getBlockedReason(pkg))
        }
    }
}
