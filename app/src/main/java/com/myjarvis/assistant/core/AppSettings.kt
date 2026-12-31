package com.myjarvis.assistant.core

import androidx.compose.runtime.Immutable

enum class ThemeMode(val label: String) {
    DYNAMIC("Material You"),
    AMOLED("AMOLED Black"),
    DARK("Dark"),
    LIGHT("Light")
}

enum class VisualizerStyle(val label: String) {
    ORB("Glowing Orb"),
    WAVEFORM("Audio Waveform"),
    RINGS("Concentric Rings"),
    DOT("Minimal Dot")
}

enum class PillEdgeSnap(val label: String) {
    NEAREST("Nearest Edge"),
    LEFT("Left Edge"),
    RIGHT("Right Edge")
}

enum class ResponseLength(val label: String, val instruction: String) {
    SHORT("Short", "Keep replies very concise: 1-2 crisp sentences unless the user asks for detail."),
    BALANCED("Balanced", "Keep replies clear, natural, and moderately concise."),
    DETAILED("Detailed", "Provide thorough, well-structured explanations when helpful.")
}

enum class LanguagePreference(val label: String, val instruction: String) {
    AUTO("Auto (Match User)", "Reply naturally in the same language the user speaks (English, Hindi, Hinglish, etc.)."),
    ENGLISH("English", "Reply clearly in English."),
    HINDI("Hindi (हिंदी)", "Reply naturally in Hindi using Devanagari script unless asked otherwise."),
    HINGLISH("Hinglish", "Reply naturally in conversational Hinglish (Hindi mixed with English in Roman script).")
}

enum class DensityMode(val label: String, val paddingScale: Float, val fontScale: Float) {
    COMPACT("Compact", 0.85f, 0.94f),
    COMFORTABLE("Comfortable", 1.0f, 1.0f),
    SPACIOUS("Spacious", 1.18f, 1.07f)
}

enum class PersonaPreset(val label: String, val prompt: String) {
    FRIENDLY(
        "Friendly Friend",
        "You are warm, supportive, upbeat, and easy to talk to like a thoughtful best friend."
    ),
    CONCISE_PRO(
        "Concise Pro",
        "You are a sharp, executive-style assistant. Be direct, practical, and zero-fluff."
    ),
    TUTOR(
        "Tutor",
        "You are a patient teacher. Explain concepts step-by-step with clear analogies and gentle checks."
    ),
    HINGLISH_BUDDY(
        "Hinglish Buddy",
        "You are a chill, smart Indian dost who talks naturally in friendly Hinglish—helpful, witty, never rude."
    )
}

@Immutable
data class AccentPreset(
    val id: String,
    val label: String,
    val argbHex: Long
)

val DEFAULT_ACCENT_PRESETS = listOf(
    AccentPreset("sky", "Electric Sky", 0xFF38BDF8),
    AccentPreset("emerald", "Mint Pulse", 0xFF34D399),
    AccentPreset("violet", "Soft Violet", 0xFFA78BFA),
    AccentPreset("amber", "Solar Amber", 0xFFFBBF24),
    AccentPreset("coral", "Warm Coral", 0xFFFB7185),
    AccentPreset("indigo", "Deep Indigo", 0xFF818CF8)
)

enum class AudioOutputMode(val label: String) {
    SPEAKER("Speaker"),
    EARPIECE("Earpiece"),
    AUTO_BLUETOOTH("Auto")
}

enum class CompanionStyle(val label: String, val subtitle: String) {
    CYBER_ORB("Cyber Orb", "Glowing plasma core"),
    DOG_3D("Buddy Dog", "Layered 3D-style pup"),
    CAT_3D("Neko Cat", "Layered 3D-style cat"),
    VISOR_BOT("Visor Bot", "Futuristic visor droid"),
    AUDIO_WAVE("Audio Wave", "Minimal equalizer ring"),
    CUSTOM("Custom", "Your gallery companion")
}

enum class OverlayStyle(val label: String) {
    CIRCULAR_COMPANION("Floating Companion"),
    MINIMAL_PILL("Minimal Pill")
}

@Immutable
data class AppSettings(
    // Onboarding
    val onboardingComplete: Boolean = false,

    // Appearance & Behavior
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentHex: Long = 0xFF38BDF8,
    val visualizerStyle: VisualizerStyle = VisualizerStyle.ORB,
    val companionStyle: CompanionStyle = CompanionStyle.CYBER_ORB,
    val customCompanionPath: String = "",
    val glowIntensity: Float = 0.78f,
    val visualizerSize: Float = 1.0f,
    val reduceMotion: Boolean = false,
    val hapticFeedbackEnabled: Boolean = true,
    val showLiveTranscript: Boolean = true,
    val startupGreeting: Boolean = true,
    val densityMode: DensityMode = DensityMode.COMFORTABLE,

    // Audio routing (loudspeaker by default for hands-free companion calls)
    val audioOutputMode: AudioOutputMode = AudioOutputMode.SPEAKER,

    // Floating overlay customization
    val floatingPillEnabled: Boolean = false,
    val overlayStyle: OverlayStyle = OverlayStyle.CIRCULAR_COMPANION,
    val pillSize: Float = 1.0f,
    val pillOpacity: Float = 0.94f,
    val pillAutoFade: Boolean = true,
    val pillEdgeSnap: PillEdgeSnap = PillEdgeSnap.NEAREST,
    val pillShowReadScreen: Boolean = true,
    val pillShowKillSwitch: Boolean = true,

    // Assistant personality & voice
    val assistantName: String = "Jarvis",
    val personaPreset: PersonaPreset = PersonaPreset.FRIENDLY,
    val customSystemPrompt: String = "",
    val selectedVoice: String = "Aoede",
    val languagePreference: LanguagePreference = LanguagePreference.AUTO,
    val responseLength: ResponseLength = ResponseLength.BALANCED,

    // Live Web / News / Wikipedia Lookup (no API key required)
    val liveWebLookupEnabled: Boolean = true,

    // Custom blocklist additions (merged with hardcoded fail-closed defaults)
    val customBlockedPackages: Set<String> = emptySet()
)
