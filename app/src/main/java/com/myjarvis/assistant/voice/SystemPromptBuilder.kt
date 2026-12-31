package com.myjarvis.assistant.voice

import com.myjarvis.assistant.accessibility.PromptInjectionGuard
import com.myjarvis.assistant.core.AppSettings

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
            appendLine("- Only read the screen or act on UI when the user explicitly asks you to.")
            appendLine("- When using screen tools, rely on the structured result returned by each tool before claiming an action succeeded.")
            appendLine("- Never attempt to bypass or simulate user confirmations for destructive or financial actions (Send, Pay, Buy, Order, Delete, Remove, Transfer, Confirm, Post, Uninstall, Call, Submit, Approve). If a tool returns 'awaiting_confirmation', calmly tell the user to tap Confirm or Cancel on their screen.")
            appendLine("- If a tool returns 'blocked' due to the privacy blocklist (e.g., banking, UPI, password manager), respect it immediately and let the user handle it directly.")
            appendLine("- Never ask for or repeat passwords, PINs, OTPs, CVVs, or full card numbers.")
            appendLine("- ${PromptInjectionGuard.SYSTEM_INSTRUCTION_DEFENSE}")
        }.trim()
    }
}
