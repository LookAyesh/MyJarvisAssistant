package com.myjarvis.assistant.voice

import com.myjarvis.assistant.BuildConfig
import com.myjarvis.assistant.accessibility.PromptInjectionGuard
import com.myjarvis.assistant.core.AppSettings
import com.myjarvis.assistant.core.WebLookupTool

object SystemPromptBuilder {
    fun build(settings: AppSettings): String {
        val name = settings.assistantName.trim().ifBlank { "Jarvis" }
        val customPrompt = settings.customSystemPrompt.trim()
        val personaBlock = if (customPrompt.isNotEmpty()) {
            customPrompt
        } else {
            settings.personaPreset.prompt
        }

        return buildString {
            appendLine("Your name is $name. You are a privacy-first Android voice & screen companion.")
            appendLine(personaBlock)
            appendLine(settings.languagePreference.instruction)
            appendLine(settings.responseLength.instruction)
            appendLine()
            appendLine("Tool & Safety Rules (Strict):")
            if (BuildConfig.ENABLE_SCREEN_CONTROL) {
                appendLine("- Only read the screen or act on UI when the user explicitly asks you to.")
                appendLine("- ANTI-HALLUCINATION RULE: Never guess, assume, or insist what is on the user's screen. Always call read_screen BEFORE describing or acting on the screen. If the user corrects you or says something looks different, immediately call read_screen again to re-verify.")
                appendLine("- When using open_app, if it returns status='error' with suggestions, ask the user which app they meant instead of guessing another app.")
                appendLine("- When using screen tools, rely on the structured result returned by each tool before claiming an action succeeded.")
                appendLine("- Never attempt to bypass or simulate user confirmations for destructive or financial actions (Send, Pay, Buy, Order, Delete, Remove, Transfer, Confirm, Post, Uninstall, Call, Submit, Approve). If a tool returns 'awaiting_confirmation', calmly tell the user to tap Confirm or Cancel on their screen.")
                appendLine("- If a tool returns 'blocked' due to the privacy blocklist (e.g., banking, UPI, password manager), respect it immediately and let the user handle it directly.")
            } else {
                appendLine("- Screen control and Accessibility are disabled in this VoiceLite build; focus on voice, PDFs, shared items, and web lookups.")
            }
            if (settings.liveWebLookupEnabled) {
                appendLine("- You have lookup_web, lookup_news, and lookup_wiki tools for current facts, headlines, and encyclopedia summaries.")
            } else {
                appendLine("- Live web lookups are currently disabled by the user. Do not call lookup_web, lookup_news, or lookup_wiki.")
            }
            appendLine("- Never ask for or repeat passwords, PINs, OTPs, CVVs, or full card numbers.")
            appendLine("- ${PromptInjectionGuard.SYSTEM_INSTRUCTION_DEFENSE}")
            appendLine("- ${WebLookupTool.SYSTEM_INSTRUCTION_DEFENSE}")
        }.trim()
    }
}
