package com.myjarvis.assistant.accessibility

/**
 * Fail-closed privacy blocklist preventing screen capture, node reading, or gestures
 * on banking, UPI/payment, password manager, authenticator, and system security apps.
 */
object PrivacyBlocklist {

    val DEFAULT_BLOCKED_PACKAGES: Set<String> = linkedSetOf(
        // Indian UPI & payment apps
        "com.google.android.apps.nbu.paisa.user", // Google Pay (Tez)
        "com.phonepe.app",                        // PhonePe
        "net.one97.paytm",                        // Paytm
        "in.org.npci.upiapp",                     // BHIM UPI
        "in.amazon.mShop.android.shopping",       // Amazon Pay (shopping + Pay)
        "com.dreamplug.androidapp",               // CRED
        "com.mobikwik_new",                       // MobiKwik
        "com.freecharge.android",                 // Freecharge
        "com.myairtelapp",                        // Airtel Thanks / Payments Bank
        "com.whatsapp.payments",                  // WhatsApp Payments component
        "com.naviapp",                            // Navi UPI
        "com.slice",                              // Slice

        // Indian banks
        "com.sbi.lotusintouch",                   // SBI YONO
        "com.sbi.SBIFreedomPlus",                 // SBI YONO Lite
        "com.snapwork.hdfc",                      // HDFC MobileBanking
        "com.hdfcbank.payzapp",                   // HDFC PayZapp
        "com.csam.icici.bank.imobile",            // ICICI iMobile Pay
        "com.axis.mobile",                        // Axis Mobile
        "com.msf.kbank.mobile",                   // Kotak 811 / Mobile Banking
        "com.bankofbaroda.mconnect",              // BoB World
        "com.Version1",                           // PNB One
        "com.canarabank.mobility",                // Canara ai1
        "com.infrasoft.uboi",                     // Union Bank Vyom
        "com.indusind.indusmobile",               // IndusMobile
        "com.fedmobile",                          // FedMobile
        "com.idfcfirstbank.optimus",              // IDFC FIRST Bank

        // Global banking & wallets
        "com.paypal.android.p2pmobile",           // PayPal
        "com.venmo",                              // Venmo
        "com.squareup.cash",                      // Cash App
        "com.revolut.revolut",                    // Revolut
        "com.transferwise.android",               // Wise
        "com.chase.sig.android",                  // Chase
        "com.infonow.bofa",                       // Bank of America
        "com.google.android.apps.walletnfcrel",   // Google Wallet
        "com.samsung.android.spay",               // Samsung Pay

        // Password managers & authenticators
        "com.x8bit.bitwarden",                    // Bitwarden
        "com.onepassword.android",                // 1Password
        "com.agilebits.onepassword",              // 1Password legacy
        "com.kunzisoft.keepass.free",             // KeePassDX
        "com.kunzisoft.keepass.libre",            // KeePassDX Libre
        "keepass2android.keepass2android",        // Keepass2Android
        "com.lastpass.lpandroid",                 // LastPass
        "com.dashlane",                           // Dashlane
        "proton.android.pass",                    // Proton Pass
        "io.enpass.app",                          // Enpass
        "com.google.android.apps.authenticator2", // Google Authenticator
        "com.azure.authenticator",                // Microsoft Authenticator
        "com.authy.authy",                        // Authy
        "com.duosecurity.duomobile",              // Duo Mobile
        "com.beemdevelopment.aegis",              // Aegis Authenticator

        // System security / credentials / lockscreen
        "com.android.keychain",
        "com.android.credentialmanager",
        "com.google.android.gms.auth",
        "com.google.android.gms.fido",
        "com.samsung.android.samsungpass",
        "com.samsung.android.biometrics.app.setting",
        "com.android.biometrics",
        "com.miui.securitycore"
    )

    private val sensitiveTokens = listOf(
        ".bank",
        "banking",
        "netbanking",
        "mobilebanking",
        ".upi",
        "upiapp",
        "paytm",
        "phonepe",
        "gpay",
        "bhim",
        "keepass",
        "bitwarden",
        "1password",
        "onepassword",
        "lastpass",
        "dashlane",
        "password",
        "authenticator",
        "authy",
        "keyguard",
        "keychain",
        "credentialmanager",
        "biometric",
        "wallet"
    )

    /**
     * Returns true (blocked) if the package is blank/unknown (fail-closed),
     * matches the default or user-added blocklist, or contains high-confidence
     * banking/UPI/password/security package tokens.
     */
    fun isBlocked(
        packageName: String?,
        customBlockedPackages: Set<String> = emptySet()
    ): Boolean {
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        // Fail-closed when foreground package cannot be determined.
        if (pkg.isEmpty()) return true

        // Never block our own app explicitly when checking status (only sensitive external apps).
        if (pkg == "com.myjarvis.assistant") return false

        if (DEFAULT_BLOCKED_PACKAGES.any { it.equals(pkg, ignoreCase = true) }) {
            return true
        }
        if (customBlockedPackages.any { custom ->
                val clean = custom.trim().lowercase()
                clean.isNotEmpty() && (pkg == clean || pkg.startsWith("$clean."))
            }
        ) {
            return true
        }
        return sensitiveTokens.any { token -> pkg.contains(token) }
    }

    fun getBlockedReason(
        packageName: String?,
        customBlockedPackages: Set<String> = emptySet()
    ): String? {
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isEmpty()) {
            return "Blocked (fail-closed): unable to verify foreground app."
        }
        if (isBlocked(pkg, customBlockedPackages)) {
            return "Privacy blocklist active for '$pkg'. Screen reading and gestures are disabled on this app."
        }
        return null
    }
}
