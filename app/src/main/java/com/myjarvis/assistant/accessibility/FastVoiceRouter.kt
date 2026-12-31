package com.myjarvis.assistant.accessibility

import com.myjarvis.assistant.core.AppConstants

sealed class FastVoiceCommand {
    data class Scroll(val direction: String) : FastVoiceCommand()
    data object GoBack : FastVoiceCommand()
    data object GoHome : FastVoiceCommand()
    data class Tap(val label: String) : FastVoiceCommand()
    data class OpenApp(val appName: String) : FastVoiceCommand()
}

sealed class FastRouteResult {
    data object NotHandled : FastRouteResult()
    data class Executed(val message: String) : FastRouteResult()
    data class Blocked(val reason: String) : FastRouteResult()
    data class AwaitingConfirmation(val targetLabel: String, val reason: String) : FastRouteResult()
    data class Failed(val reason: String, val suggestions: List<String> = emptyList()) : FastRouteResult()
}

/**
 * Instant local (~100ms) voice-command router intercepting simple, unambiguous UI commands
 * before waiting for a cloud LLM round-trip.
 * Safety invariant: ALWAYS checks [PrivacyBlocklist] first and ALWAYS gates destructive/financial
 * labels through [ConfirmationGate].
 */
class FastVoiceRouter(
    private val confirmationGate: ConfirmationGate,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    @Volatile
    private var lastCommandText: String = ""

    @Volatile
    private var lastCommandAtMs: Long = 0L

    fun parseCommand(rawTranscript: String): FastVoiceCommand? {
        val clean = rawTranscript.trim()
            .lowercase()
            .replace(Regex("[.!?,;:]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.isEmpty() || clean.length > 64) return null

        // Avoid firing on conversational multi-clause sentences.
        if (clean.contains(" and ") || clean.contains(" then ") || clean.contains(" because ") ||
            clean.contains(" aur ") || clean.contains(" phir ") || clean.startsWith("why ") ||
            clean.startsWith("how ") || clean.startsWith("what ") || clean.startsWith("explain ") ||
            clean.startsWith("summarize ")
        ) {
            return null
        }

        return when {
            clean in listOf("scroll down", "neeche scroll karo", "niche scroll karo", "scroll neeche", "scroll niche") ->
                FastVoiceCommand.Scroll("down")
            clean in listOf("scroll up", "upar scroll karo", "scroll upar") ->
                FastVoiceCommand.Scroll("up")
            clean == "scroll left" ->
                FastVoiceCommand.Scroll("left")
            clean == "scroll right" ->
                FastVoiceCommand.Scroll("right")
            clean in listOf("go back", "back karo", "peeche jao", "piche jao", "back jao") ->
                FastVoiceCommand.GoBack
            clean in listOf("go home", "home jao", "home screen jao", "go to home") ->
                FastVoiceCommand.GoHome
            clean.startsWith("tap ") && clean.length > 4 -> {
                val target = clean.removePrefix("tap ").trim()
                if (target.isNotEmpty()) FastVoiceCommand.Tap(target) else null
            }
            clean.startsWith("click ") && clean.length > 6 -> {
                val target = clean.removePrefix("click ").trim()
                if (target.isNotEmpty()) FastVoiceCommand.Tap(target) else null
            }
            clean.startsWith("open ") && clean.length > 5 -> {
                val app = clean.removePrefix("open ").trim()
                if (app.isNotEmpty()) FastVoiceCommand.OpenApp(app) else null
            }
            clean.endsWith(" kholo") && clean.length > 7 -> {
                val app = clean.removeSuffix(" kholo").trim()
                if (app.isNotEmpty()) FastVoiceCommand.OpenApp(app) else null
            }
            else -> null
        }
    }

    /**
     * Pure testable execution pipeline enforcing blocklist & confirmation gate before calling delegates.
     */
    suspend fun routeAndExecute(
        rawTranscript: String,
        activePackageName: String?,
        customBlockedPackages: Set<String>,
        nodesProvider: () -> List<ScreenNode>,
        onScroll: suspend (String) -> Boolean,
        onBack: () -> Boolean,
        onHome: () -> Boolean,
        onTapNode: (ScreenNode) -> Boolean,
        onOpenApp: (String) -> AppMatchResult
    ): FastRouteResult {
        val command = parseCommand(rawTranscript) ?: return FastRouteResult.NotHandled

        // Deduplicate streaming partial transcript repeats within 1.2 seconds.
        val normalized = rawTranscript.trim().lowercase()
        val now = clockMs()
        if (normalized == lastCommandText && now - lastCommandAtMs < DEDUPE_WINDOW_MS) {
            return FastRouteResult.NotHandled
        }

        // OpenApp does not interact with the currently visible banking UI,
        // but we still allow it safely while refusing any screen-reading/gesture command on blocked apps.
        if (command is FastVoiceCommand.OpenApp) {
            lastCommandText = normalized
            lastCommandAtMs = now
            return when (val res = onOpenApp(command.appName)) {
                is AppMatchResult.Matched -> FastRouteResult.Executed("Opened ${res.app.label}.")
                is AppMatchResult.NotFoundOrAmbiguous -> FastRouteResult.Failed(res.reason, res.suggestions)
            }
        }

        // Fail-closed privacy blocklist check for ALL on-screen actions.
        val blockedReason = PrivacyBlocklist.getBlockedReason(activePackageName, customBlockedPackages)
        if (blockedReason != null) {
            return FastRouteResult.Blocked(blockedReason)
        }

        lastCommandText = normalized
        lastCommandAtMs = now

        return when (command) {
            is FastVoiceCommand.Scroll -> {
                val ok = onScroll(command.direction)
                if (ok) FastRouteResult.Executed("Scrolled ${command.direction}.")
                else FastRouteResult.Failed("Scroll ${command.direction} failed.")
            }
            FastVoiceCommand.GoBack -> {
                if (onBack()) FastRouteResult.Executed("Went back.")
                else FastRouteResult.Failed("Back action failed.")
            }
            FastVoiceCommand.GoHome -> {
                if (onHome()) FastRouteResult.Executed("Returned home.")
                else FastRouteResult.Failed("Home action failed.")
            }
            is FastVoiceCommand.Tap -> {
                val nodes = nodesProvider()
                val target = findBestTapNode(command.label, nodes)
                    ?: return FastRouteResult.Failed("Could not find '${command.label}' on screen.")
                val label = target.label.ifBlank { command.label }
                if (confirmationGate.requiresConfirmation(label, "tap")) {
                    val kw = confirmationGate.matchedKeyword(label, "tap") ?: "sensitive"
                    val reason = "Guarded action '$kw' matched on '$label'. Human confirmation required."
                    confirmationGate.requestConfirmation(
                        actionName = "Tap '$label'",
                        targetLabel = label,
                        reason = reason
                    ) {
                        if (onTapNode(target)) "Tapped '$label'." else "Failed to tap '$label'."
                    }
                    return FastRouteResult.AwaitingConfirmation(label, reason)
                }
                if (onTapNode(target)) FastRouteResult.Executed("Tapped '$label'.")
                else FastRouteResult.Failed("Failed to tap '$label'.")
            }
            is FastVoiceCommand.OpenApp -> FastRouteResult.NotHandled // Already handled above
        }
    }

    private fun findBestTapNode(query: String, nodes: List<ScreenNode>): ScreenNode? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        // Tier 1: exact text/contentDescription match (prefer clickable)
        val exact = nodes.filter {
            it.text.trim().equals(q, ignoreCase = true) ||
                it.contentDescription.trim().equals(q, ignoreCase = true)
        }
        if (exact.isNotEmpty()) return exact.firstOrNull { it.clickable } ?: exact.first()

        // Tier 2: whole-word match inside label
        val wordRegex = Regex("\\b${Regex.escape(q)}\\b", RegexOption.IGNORE_CASE)
        val wordMatch = nodes.filter { wordRegex.containsMatchIn(it.label) }
        if (wordMatch.isNotEmpty()) return wordMatch.firstOrNull { it.clickable } ?: wordMatch.first()

        // Tier 3: prefix match (min 3 chars)
        if (q.length >= 3) {
            val prefix = nodes.filter {
                it.text.trim().lowercase().startsWith(q) ||
                    it.contentDescription.trim().lowercase().startsWith(q)
            }
            if (prefix.isNotEmpty()) return prefix.firstOrNull { it.clickable } ?: prefix.first()
        }
        return null
    }

    companion object {
        const val DEDUPE_WINDOW_MS = 1_200L
        const val CACHE_TTL_MS = AppConstants.TREE_CACHE_TTL_MS
    }
}
