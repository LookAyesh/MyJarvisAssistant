package com.myjarvis.assistant.core

import android.annotation.SuppressLint
import android.content.Context
import com.myjarvis.assistant.accessibility.AccessibilityBridge
import com.myjarvis.assistant.accessibility.ConfirmationGate
import com.myjarvis.assistant.pdf.DocumentReader
import com.myjarvis.assistant.voice.AssistantController

/**
 * Lightweight manual service locator initialized once with applicationContext.
 */
@SuppressLint("StaticFieldLeak")
object ServiceLocator {
    @Volatile
    private var initialized = false

    lateinit var appContext: Context
        private set
    lateinit var securePreferences: SecurePreferences
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var conversationMemoryStore: ConversationMemoryStore
        private set
    lateinit var accessibilityBridge: AccessibilityBridge
        private set
    lateinit var confirmationGate: ConfirmationGate
        private set
    lateinit var assistantController: AssistantController
        private set
    lateinit var documentReader: DocumentReader
        private set

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val ctx = context.applicationContext
            appContext = ctx
            securePreferences = SecurePreferences(ctx)
            settingsRepository = SettingsRepository(ctx)
            conversationMemoryStore = ConversationMemoryStore(ctx)
            accessibilityBridge = AccessibilityBridge()
            confirmationGate = ConfirmationGate()
            assistantController = AssistantController(
                context = ctx,
                securePreferences = securePreferences,
                settingsRepository = settingsRepository,
                conversationMemoryStore = conversationMemoryStore,
                accessibilityBridge = accessibilityBridge,
                confirmationGate = confirmationGate
            )
            documentReader = DocumentReader(ctx)
            initialized = true
        }
    }
}
