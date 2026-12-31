package com.myjarvis.assistant.accessibility

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.myjarvis.assistant.core.SafeLogger
import kotlin.math.abs
import kotlin.math.min

data class AppCandidate(
    val label: String,
    val packageName: String
)

sealed class AppMatchResult {
    data class Matched(val app: AppCandidate) : AppMatchResult()
    data class NotFoundOrAmbiguous(
        val reason: String,
        val suggestions: List<String>
    ) : AppMatchResult()
}

/**
 * Zero-permission Android Intent helpers so common tasks (dialer, SMS draft, share/WhatsApp draft,
 * strict app launches, opening Settings) work without privileged permissions.
 */
object IntentFallbacks {

    fun openAppByName(context: Context, queryName: String): AppMatchResult {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installed = pm.queryIntentActivities(mainIntent, 0).map { ri ->
            AppCandidate(
                label = ri.loadLabel(pm).toString().trim(),
                packageName = ri.activityInfo.packageName
            )
        }.distinctBy { "${it.packageName}:${it.label.lowercase()}" }

        val match = matchAppStrict(queryName, installed)
        if (match is AppMatchResult.Matched) {
            val launch = pm.getLaunchIntentForPackage(match.app.packageName)
                ?: return AppMatchResult.NotFoundOrAmbiguous(
                    reason = "Found '${match.app.label}', but it cannot be launched.",
                    suggestions = emptyList()
                )
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                context.startActivity(launch)
                true
            }.getOrElse {
                SafeLogger.w("Intents", "Failed to launch app: ${it.javaClass.simpleName}")
                false
            }
            if (!launched) {
                return AppMatchResult.NotFoundOrAmbiguous(
                    reason = "Unable to launch '${match.app.label}'.",
                    suggestions = emptyList()
                )
            }
        }
        return match
    }

    /**
     * Strict 4-tier app matching (NO loose substring matching):
     * (1) Exact normalized label
     * (2) Exact package alias (full package or final/meaningful dot-segment)
     * (3) Whole-word match
     * (4) Prefix match (min 3 chars)
     * If ambiguous or not found, returns closest 2-3 installed app names.
     */
    fun matchAppStrict(queryName: String, candidates: List<AppCandidate>): AppMatchResult {
        val query = normalizeLabel(queryName)
        if (query.isEmpty()) {
            return AppMatchResult.NotFoundOrAmbiguous("Empty app name.", emptyList())
        }
        val queryLowerPkg = queryName.trim().lowercase()

        // Tier 1: Exact normalized label match
        val exactLabel = candidates.filter { normalizeLabel(it.label) == query }
        if (exactLabel.size == 1) return AppMatchResult.Matched(exactLabel.first())
        if (exactLabel.size > 1) {
            return AppMatchResult.NotFoundOrAmbiguous(
                reason = "Multiple apps match '$queryName'. Which one did you mean?",
                suggestions = exactLabel.map { it.label }.distinct().take(3)
            )
        }

        // Tier 2: Exact package alias (full package or exact segment match)
        val exactPkg = candidates.filter { candidate ->
            val pkg = candidate.packageName.lowercase()
            val segments = pkg.split('.').filter { it.length >= 2 }
            pkg == queryLowerPkg || segments.any { it == query || normalizeLabel(it) == query }
        }
        if (exactPkg.size == 1) return AppMatchResult.Matched(exactPkg.first())
        if (exactPkg.size > 1) {
            return AppMatchResult.NotFoundOrAmbiguous(
                reason = "Multiple apps share alias '$queryName'. Please clarify.",
                suggestions = exactPkg.map { it.label }.distinct().take(3)
            )
        }

        // Tier 3: Whole-word match in normalized label
        val wholeWord = candidates.filter { candidate ->
            val words = normalizeLabel(candidate.label).split(' ').filter { it.isNotEmpty() }
            query.split(' ').all { qw -> qw.isNotEmpty() && words.contains(qw) }
        }
        if (wholeWord.size == 1) return AppMatchResult.Matched(wholeWord.first())
        if (wholeWord.size > 1) {
            return AppMatchResult.NotFoundOrAmbiguous(
                reason = "Multiple apps match '$queryName'. Please pick one.",
                suggestions = wholeWord.map { it.label }.distinct().take(3)
            )
        }

        // Tier 4: Prefix match (minimum 3 characters)
        if (query.length >= 3) {
            val prefix = candidates.filter { candidate ->
                val norm = normalizeLabel(candidate.label)
                norm.startsWith(query) || norm.split(' ').any { it.startsWith(query) }
            }
            if (prefix.size == 1) return AppMatchResult.Matched(prefix.first())
            if (prefix.size > 1) {
                return AppMatchResult.NotFoundOrAmbiguous(
                    reason = "Ambiguous app name '$queryName'. Did you mean one of these?",
                    suggestions = prefix.map { it.label }.distinct().take(3)
                )
            }
        }

        // Not found — compute closest 2-3 suggestions without launching anything blindly.
        val suggestions = candidates
            .map { it.label to similarityScore(query, normalizeLabel(it.label)) }
            .filter { it.second >= 0.35f }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinct()
            .take(3)

        val reason = if (suggestions.isNotEmpty()) {
            "No exact match for '$queryName'. Closest apps: ${suggestions.joinToString(", ")}."
        } else {
            "No installed app matches '$queryName'."
        }
        return AppMatchResult.NotFoundOrAmbiguous(reason, suggestions)
    }

    private fun normalizeLabel(raw: String): String {
        return raw.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun similarityScore(a: String, b: String): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        if (a == b) return 1f
        val maxLen = maxOf(a.length, b.length)
        val dist = levenshtein(a, b)
        val editSim = 1f - dist.toFloat() / maxLen.toFloat()
        val commonPrefix = a.commonPrefixWith(b).length.toFloat() / min(a.length, b.length).toFloat()
        return maxOf(editSim, commonPrefix * 0.85f)
    }

    private fun levenshtein(a: String, b: String): Int {
        if (abs(a.length - b.length) > 12) return maxOf(a.length, b.length)
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }

    fun openDialer(context: Context, phoneNumber: String): Boolean {
        val clean = phoneNumber.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, intent)
    }

    fun openSmsComposer(context: Context, phoneNumber: String, body: String): Boolean {
        val clean = phoneNumber.filter { it.isDigit() || it == '+' }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, intent)
    }

    fun openShareDraft(context: Context, text: String, preferWhatsApp: Boolean = false): Boolean {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (preferWhatsApp) {
                setPackage("com.whatsapp")
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (preferWhatsApp && startSafe(context, intent)) {
            return true
        }
        val chooser = Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            },
            "Share draft"
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return startSafe(context, chooser)
    }

    fun openAccessibilitySettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return startSafe(context, intent)
    }

    fun openOverlaySettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return startSafe(context, intent)
    }

    fun openAppInfoSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return startSafe(context, intent)
    }

    fun openNotificationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return startSafe(context, intent)
    }

    private fun startSafe(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            SafeLogger.w("Intents", "Unable to start intent: ${it.javaClass.simpleName}")
            false
        }
    }
}
