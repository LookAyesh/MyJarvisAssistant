package com.myjarvis.assistant.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local SharedPreferences store for non-secret appearance, voice, pill, and privacy settings.
 * Emits updates live via StateFlow so Compose and overlay services react immediately without restart.
 */
class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings
        get() = _settings.value

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        save(next)
    }

    fun resetAll() {
        prefs.edit().clear().apply()
        _settings.value = AppSettings()
    }

    private fun load(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            onboardingComplete = prefs.getBoolean("onboardingComplete", defaults.onboardingComplete),
            themeMode = enumOrDefault(prefs.getString("themeMode", null), defaults.themeMode),
            accentHex = prefs.getLong("accentHex", defaults.accentHex),
            visualizerStyle = enumOrDefault(prefs.getString("visualizerStyle", null), defaults.visualizerStyle),
            companionStyle = enumOrDefault(prefs.getString("companionStyle", null), defaults.companionStyle),
            customCompanionPath = prefs.getString("customCompanionPath", defaults.customCompanionPath).orEmpty(),
            glowIntensity = prefs.getFloat("glowIntensity", defaults.glowIntensity).coerceIn(0f, 1f),
            visualizerSize = prefs.getFloat("visualizerSize", defaults.visualizerSize).coerceIn(0.6f, 1.4f),
            reduceMotion = prefs.getBoolean("reduceMotion", defaults.reduceMotion),
            hapticFeedbackEnabled = prefs.getBoolean("hapticFeedbackEnabled", defaults.hapticFeedbackEnabled),
            showLiveTranscript = prefs.getBoolean("showLiveTranscript", defaults.showLiveTranscript),
            startupGreeting = prefs.getBoolean("startupGreeting", defaults.startupGreeting),
            densityMode = enumOrDefault(prefs.getString("densityMode", null), defaults.densityMode),
            audioOutputMode = enumOrDefault(prefs.getString("audioOutputMode", null), defaults.audioOutputMode),
            floatingPillEnabled = prefs.getBoolean("floatingPillEnabled", defaults.floatingPillEnabled),
            overlayStyle = enumOrDefault(prefs.getString("overlayStyle", null), defaults.overlayStyle),
            pillSize = prefs.getFloat("pillSize", defaults.pillSize).coerceIn(0.75f, 1.35f),
            pillOpacity = prefs.getFloat("pillOpacity", defaults.pillOpacity).coerceIn(0.35f, 1.0f),
            pillAutoFade = prefs.getBoolean("pillAutoFade", defaults.pillAutoFade),
            pillEdgeSnap = enumOrDefault(prefs.getString("pillEdgeSnap", null), defaults.pillEdgeSnap),
            pillShowReadScreen = prefs.getBoolean("pillShowReadScreen", defaults.pillShowReadScreen),
            pillShowKillSwitch = prefs.getBoolean("pillShowKillSwitch", defaults.pillShowKillSwitch),
            assistantName = prefs.getString("assistantName", defaults.assistantName).orEmpty().ifBlank { defaults.assistantName },
            personaPreset = enumOrDefault(prefs.getString("personaPreset", null), defaults.personaPreset),
            customSystemPrompt = prefs.getString("customSystemPrompt", defaults.customSystemPrompt).orEmpty(),
            selectedVoice = prefs.getString("selectedVoice", defaults.selectedVoice).orEmpty().ifBlank { defaults.selectedVoice },
            languagePreference = enumOrDefault(prefs.getString("languagePreference", null), defaults.languagePreference),
            responseLength = enumOrDefault(prefs.getString("responseLength", null), defaults.responseLength),
            liveWebLookupEnabled = prefs.getBoolean("liveWebLookupEnabled", defaults.liveWebLookupEnabled),
            customBlockedPackages = prefs.getStringSet("customBlockedPackages", emptySet())?.toSet().orEmpty()
        )
    }

    private fun save(s: AppSettings) {
        prefs.edit()
            .putBoolean("onboardingComplete", s.onboardingComplete)
            .putString("themeMode", s.themeMode.name)
            .putLong("accentHex", s.accentHex)
            .putString("visualizerStyle", s.visualizerStyle.name)
            .putString("companionStyle", s.companionStyle.name)
            .putString("customCompanionPath", s.customCompanionPath)
            .putFloat("glowIntensity", s.glowIntensity)
            .putFloat("visualizerSize", s.visualizerSize)
            .putBoolean("reduceMotion", s.reduceMotion)
            .putBoolean("hapticFeedbackEnabled", s.hapticFeedbackEnabled)
            .putBoolean("showLiveTranscript", s.showLiveTranscript)
            .putBoolean("startupGreeting", s.startupGreeting)
            .putString("densityMode", s.densityMode.name)
            .putString("audioOutputMode", s.audioOutputMode.name)
            .putBoolean("floatingPillEnabled", s.floatingPillEnabled)
            .putString("overlayStyle", s.overlayStyle.name)
            .putFloat("pillSize", s.pillSize)
            .putFloat("pillOpacity", s.pillOpacity)
            .putBoolean("pillAutoFade", s.pillAutoFade)
            .putString("pillEdgeSnap", s.pillEdgeSnap.name)
            .putBoolean("pillShowReadScreen", s.pillShowReadScreen)
            .putBoolean("pillShowKillSwitch", s.pillShowKillSwitch)
            .putString("assistantName", s.assistantName.trim().ifBlank { "Jarvis" })
            .putString("personaPreset", s.personaPreset.name)
            .putString("customSystemPrompt", s.customSystemPrompt)
            .putString("selectedVoice", s.selectedVoice)
            .putString("languagePreference", s.languagePreference.name)
            .putString("responseLength", s.responseLength.name)
            .putBoolean("liveWebLookupEnabled", s.liveWebLookupEnabled)
            .putStringSet("customBlockedPackages", s.customBlockedPackages)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(value: String?, default: T): T {
        return value?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
    }

    companion object {
        private const val PREFS_NAME = "myjarvis_prefs"
    }
}
