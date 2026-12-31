package com.myjarvis.assistant.core

object AppConstants {
    const val GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com"
    const val GEMINI_MODELS_URL = "$GEMINI_API_BASE_URL/v1beta/models?pageSize=1000"
    const val GEMINI_LIVE_WS_URL =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

    const val HEADER_API_KEY = "x-goog-api-key"

    val LIVE_FALLBACK_MODELS = listOf(
        "gemini-live-1",
        "gemini-4-live",
        "gemini-3.8-live",
        "gemini-3.1-flash-live-preview"
    )

    val REST_FALLBACK_MODELS = listOf(
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash"
    )

    val GEMINI_VOICES = listOf(
        "Aoede",
        "Puck",
        "Charon",
        "Kore",
        "Fenrir",
        "Leda",
        "Orus",
        "Zephyr"
    )

    // Audio formats required by Gemini Live API (40ms chunks for ultra-low latency)
    const val AUDIO_INPUT_SAMPLE_RATE = 16_000
    const val AUDIO_OUTPUT_SAMPLE_RATE = 24_000
    const val AUDIO_CHUNK_MS = 40

    // Safety limits for tool execution
    const val MAX_CONSECUTIVE_ACTIONS = 10
    const val TOOL_STEP_TIMEOUT_MS = 5_000L
    const val CONFIRMATION_TTL_MS = 60_000L
    const val TREE_CACHE_TTL_MS = 1_500L

    // Vision payload bounds
    const val SCREENSHOT_MAX_LONG_EDGE_PX = 1024
    const val SCREENSHOT_JPEG_QUALITY = 70
    const val LIVE_EYE_INTERVAL_MS = 1_500L
    const val LIVE_EYE_MAX_EDGE_PX = 640
    const val LIVE_EYE_JPEG_QUALITY = 55
    const val MAX_PRUNED_NODES = 120
    const val MAX_SCREEN_TEXT_CHARS = 8_000

    // Reconnect policy
    const val MAX_RECONNECT_ATTEMPTS = 4
    const val INITIAL_BACKOFF_MS = 1_000L
    const val MAX_BACKOFF_MS = 12_000L

    // Notifications & Intents
    const val VOICE_NOTIFICATION_CHANNEL_ID = "myjarvis_voice_channel"
    const val VOICE_NOTIFICATION_ID = 1001
    const val ACTION_START_VOICE = "com.myjarvis.assistant.action.START_VOICE"
    const val ACTION_STOP_VOICE = "com.myjarvis.assistant.action.STOP_VOICE"
    const val ACTION_READ_SCREEN = "com.myjarvis.assistant.action.READ_SCREEN"
    const val ACTION_BANKING_PAUSE = "com.myjarvis.assistant.action.BANKING_PAUSE"
    const val ACTION_KILL_ALL = "com.myjarvis.assistant.action.KILL_ALL"
    const val ACTION_HIDE_PILL_FOR_SETTINGS = "com.myjarvis.assistant.action.HIDE_PILL_FOR_SETTINGS"
    const val ACTION_SHOW_PILL = "com.myjarvis.assistant.action.SHOW_PILL"

    // Live web lookup bounds (HTTPS-only, zero API key)
    const val WEB_LOOKUP_TIMEOUT_SECONDS = 5L
    const val WEB_LOOKUP_MAX_BYTES = 128 * 1024
    const val WEB_LOOKUP_MAX_CHARS = 3_500

    // Encrypted short-term conversation memory
    const val MAX_MEMORY_TURNS = 8

    // AI Studio help link hint
    const val AI_STUDIO_KEY_URL = "https://aistudio.google.com/apikey"
}
