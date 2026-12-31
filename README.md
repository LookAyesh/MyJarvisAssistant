# MyJarvis Assistant (`com.myjarvis.assistant`)

A clean, original, privacy-first Android AI Voice & Screen Companion built from scratch in **Kotlin + Jetpack Compose (Material 3)** with **Gradle Kotlin DSL**.

<p align="left">
  <a href="https://github.com/LookAyesh/MyJarvisAssistant/releases/latest/download/MyJarvis-Full.apk">
    <img alt="Download Full APK" src="https://img.shields.io/badge/Download%20Full%20APK-Voice%20%2B%20Screen%20%2B%20PDF-38BDF8?style=for-the-badge&logo=android&logoColor=white" />
  </a>
  &nbsp;
  <a href="https://github.com/LookAyesh/MyJarvisAssistant/releases/latest/download/MyJarvis-VoiceLite.apk">
    <img alt="Download VoiceLite APK" src="https://img.shields.io/badge/Download%20VoiceLite%20APK-Voice%20%2B%20PDF%20Only-34D399?style=for-the-badge&logo=android&logoColor=white" />
  </a>
</p>

- **Full APK (`com.myjarvis.assistant`)**: Voice + Manual Screen Control (Accessibility + Floating Pill) + PDF Reader + Live Web/News/Wiki Lookup.
- **VoiceLite APK (`com.myjarvis.assistant.voicelite`)**: Voice + PDF Reader + Live Web/News/Wiki Lookup **only** — strips `SYSTEM_ALERT_WINDOW`, `FloatingPillService`, and `JarvisAccessibilityService` completely (zero Accessibility warnings).

## What's New in v1.2.0
- **Speaker-First Audio Routing (`AudioRoutingManager`):** Defaults Gemini Live output to the main loudspeaker (or connected Bluetooth/wired headset) using `MODE_IN_COMMUNICATION` + API 31+ `setCommunicationDevice`, with a live **Audio Output** switcher (`Speaker` / `Earpiece` / `Auto`) in Settings that applies without restarting the session.
- **Ultra-Low Latency GA Gemini Live Protocol:** 40 ms PCM16 audio chunks, GA `realtimeInput.audio` / `realtimeInput.video` packets, `thinkingBudget: 0`, and high-sensitivity end-of-speech detection (`380 ms` silence).
- **Instant Local Fast-Path Router (`FastVoiceRouter`):** Handles unambiguous scroll, back, home, tap, and open-app commands (English + Hindi/Hinglish) locally in ~100 ms while still strictly enforcing `PrivacyBlocklist` and the human `ConfirmationGate`.
- **Real Live Screen Vision & Strict App Launching:** Streams screenshot frames over `realtimeInput.video` during `read_screen`, adds an opt-in **Live Eye** toggle (1.5 s downscaled frames, auto-pauses on blocklisted apps), replaces loose substring matching with strict 4-tier `matchAppStrict` returning closest suggestions on miss/ambiguity, and adds anti-hallucination prompt rules.
- **Obsidian Glassmorphic Companion UI & Upgraded Overlay:** Swipeable 6-companion carousel (**Cyber Orb**, **3D-Style Dog**, **3D-Style Cat**, **Visor Bot**, **Audio Wave**, and **Custom** via zero-permission Android Photo Picker), rock-steady 60/120 fps RMS halo/equalizer animations, and switchable **Circular Floating Companion** / **Minimal Pill** overlay with expandable quick menu.
- **1-Tap Banking Mode (Pause) & Non-Debuggable Release APKs:** Pauses voice, hides the overlay, and calls `disableSelf()` on Accessibility in one tap so banking/UPI apps open cleanly. GitHub Actions now always outputs signed, non-debuggable release APKs (`isDebuggable = false`).

## What's New in v1.1.1
- **Fixed HTTP 404 Gemini API Errors:** Replaced deprecated `2.5`/`2.0`/`1.5` & 2025 preview fallback models with active GA defaults (`gemini-live-1`, `gemini-4-live`, `gemini-3.8-flash`, `gemini-3.5-flash-lite`, `gemini-3.5-flash`), updated model discovery ranking & deprecated filtering, added automatic model discovery + HTTP 404 model fallback on REST and Live, parsed redacted Gemini `error.message` details with model names, and added single `?key=` WebSocket upgrade retry if header auth fails with 401/403/404.
- **1-Tap Direct APK Downloads:** Top buttons now download `MyJarvis-Full.apk` and `MyJarvis-VoiceLite.apk` directly without opening the Releases page.

## What's New in v1.1.0
- **Live Web, News & Wikipedia Tool (No API Key Needed):** `lookup_web` (DuckDuckGo Instant Answer), `lookup_news` (Google News RSS via safe `XmlPullParser`), and `lookup_wiki` (Wikipedia REST summary) with strict HTTPS, 5s timeout, 128 KB response cap, `<untrusted_web_data>` prompt-injection delimiters, and a **Live Web Lookup** Settings toggle (default ON).
- **`voiceLite` Product Flavor:** Zero Accessibility / Overlay APK built alongside `full` in GitHub Actions.
- **Quick-Action Chips:** Flavor-adapted 1-tap chips on `HomeVoiceScreen` (`Read Screen`, `Summarize PDF`, `Today's News`, `Ask Anything` in `full`; `Summarize PDF`, `Today's News`, `Translate`, `Ask Anything` in `voiceLite`).
- **Share-to-MyJarvis (`ACTION_SEND`):** Share text or screenshots from any app directly to MyJarvis to explain or summarize.
- **Encrypted Short-Term Conversation Memory:** Saves the last 8 turns encrypted with `AndroidKeyStore` (`AES/GCM/NoPadding`), excluded from backup, restored on Gemini Live reconnect, and wiped on Clear Memory or Reset.
- **On-Device ML Kit OCR Fallback:** Extracts English & Devanagari/Hindi text from scanned PDFs before falling back to Vision JPEGs.
- **Automated Dual-APK Releases:** GitHub Actions builds, tests, checksums, and attaches both `MyJarvis-Full-v<version>.apk` and `MyJarvis-VoiceLite-v<version>.apk` (+ `.sha256` files).

## Screenshots
| Onboarding | Live Voice | Settings Studio | PDF Reader |
| :---: | :---: | :---: | :---: |
| ![OnboardingScreen](docs/screenshots/preview_onboarding.png) | ![HomeVoiceScreen](docs/screenshots/preview_home_voice.png) | ![SettingsScreen](docs/screenshots/preview_settings.png) | ![PdfReaderScreen](docs/screenshots/preview_pdf_reader.png) |

## Install on Android (4 Steps)
1. **Download APK** — Open [Releases (Latest)](https://github.com/LookAyesh/MyJarvisAssistant/releases/latest) and pick **Full** or **VoiceLite**.
2. **Allow unknown apps** — Tap the downloaded APK and grant "Install unknown apps" for your browser/file manager once.
3. **Paste Gemini API key** — Open the app, enter your key from Google AI Studio (`aistudio.google.com/apikey`), and tap **Test & Save** (stored encrypted in `AndroidKeyStore`).
4. **Full APK only (Android 13–16 Restricted Settings):** If Accessibility is grayed out, open **Settings → Apps → MyJarvis → `⋮` → Allow restricted settings**, confirm your PIN/fingerprint, then toggle **MyJarvis Screen Companion** ON.

---

## Key Features
- **Real-Time Duplex Voice Engine (Gemini Live API)**
  - WebSocket streaming to `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent` with `x-goog-api-key` header authentication.
  - Dynamic model discovery via `GET /v1beta/models` (ranks `bidiGenerateContent` native-audio live models newest-first, with graceful fallback to `gemini-live-1` / `gemini-4-live` and REST `streamGenerateContent?alt=sse` on Live failure or HTTP 429).
  - 16 kHz mono PCM16 `AudioRecord` uplink (safely attaches `AcousticEchoCanceler`, `NoiseSuppressor`, `AutomaticGainControl` when available) + 24 kHz mono PCM16 `AudioTrack` downlink.
  - Instant barge-in (`AudioTrack.flush()` + generation gating + zero local TTS overlap).
- **Buttery Smooth Motion & Customization Studio**
  - Physics-based `spring()` transitions, `@Immutable` UI state, `derivedStateOf`, `graphicsLayer`, and GPU-friendly 60/120 fps `Canvas` visualizer (Orb, Waveform, Concentric Rings, Minimal Dot) driven by smoothed RMS amplitude.
  - Live themes (Dynamic Material You on Android 12+, AMOLED Black, Dark, Light), accent presets + custom hex color picker, glow/size sliders, font/bubble density, haptics toggle, Reduce Motion toggle.
  - Draggable floating pill overlay (`full` flavor) with velocity-aware damped spring snap-to-edge physics, customizable size/opacity/auto-fade/buttons, Quick Settings Tile, and 1-tap Kill Switch.
  - Persona presets (Friendly Friend, Concise Pro, Tutor, Hinglish Buddy), custom system prompt, assistant name, voice selector, language preference (English/Hindi/Hinglish/Auto), and response length.
- **Safety & Privacy Architecture**
  - Minimal permissions only (`INTERNET`, `ACCESS_NETWORK_STATE`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `WAKE_LOCK`, plus `SYSTEM_ALERT_WINDOW` in `full` only). No SMS, contacts, call logs, broad storage, install-packages, or notification-listener permissions.
  - `AndroidKeyStore` `AES/GCM/NoPadding` encrypted API key and short-term memory storage (fresh random IV per write, zero plaintext fallback, redacting logger).
  - Fail-closed privacy blocklist (banking, UPI, payment apps, password managers, authenticators, system security packages + user-editable additions).
  - Password/PIN node skipping, regex masking for OTPs/cards/CVVs/PINs/API tokens, `<untrusted_screen_text>` and `<untrusted_web_data>` prompt-injection delimiters, 10-action per-session limit, 5-second step timeout, and single-use expiring human confirmation gate for destructive/financial verbs.
  - Manifest hardened (`allowBackup="false"`, `usesCleartextTraffic="false"`, strict `network_security_config.xml`).
- **Zero-Permission PDF & Document Reader**
  - Uses Android's `ACTION_OPEN_DOCUMENT` picker, `PdfRenderer` visual previews, bounded pure-Kotlin PDF text extraction, and on-device ML Kit OCR (English + Devanagari/Hindi) before falling back to Vision JPEGs.

---

## Building & Signing Locally

Keep your release keystore **outside** this repository (`.gitignore` already blocks `*.jks`, `*.keystore`, `key.properties`, and `.env`).

```bash
mkdir -p ~/android-keys
keytool -genkeypair -v \
  -keystore ~/android-keys/myjarvis-release.jks \
  -alias myjarvis \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000
```

Build both flavors locally:
```bash
./gradlew testFullDebugUnitTest testVoiceLiteDebugUnitTest
./gradlew lintFullDebug
./gradlew assembleFullDebug assembleVoiceLiteDebug
```

For automated signed releases on GitHub Actions, optionally add repository secrets:
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. (If unset, the workflow generates an ephemeral 4096-bit RSA release keystore and signs both release APKs so they are never `debuggable=true`.)

---

## Verification & Physical-Device Testing Notes
- **Verified build & security checks (`v1.2.0`):**
  - `./gradlew testFullDebugUnitTest testVoiceLiteDebugUnitTest`: **49/49 passed on both flavors** (0 failures, 0 errors, 0 skipped across 11 test suites).
  - `./gradlew lintFullDebug`: **0 errors**, 40 non-critical warnings (`UseKtx`, `ImplicitSamInstance`, `UseTomlInstead`, `UnusedAttribute`, `OldTargetApi`, `ObsoleteSdkInt`).
  - `./gradlew assembleFullRelease assembleVoiceLiteRelease`: Built minified, non-debuggable release APKs — `app-full-release-unsigned.apk` (2.3 MB) and `app-voiceLite-release-unsigned.apk` (2.2 MB), `versionCode=4`, `versionName=1.2.0`, `lintVital` passed.
  - `aapt2 dump badging` / `aapt2 dump permissions` & merged manifest audit: **neither APK is debuggable**; **zero** forbidden permissions leaked (including from ML Kit OCR); `voiceLite` completely strips `SYSTEM_ALERT_WINDOW`, `FloatingPillService`, and `JarvisAccessibilityService`; both enforce `allowBackup="false"` and `usesCleartextTraffic="false"`; zero `ClipboardManager`, `System.load`, or hardcoded API keys.
- **Recommended checks on a real phone:**
  - Hardware acoustic echo cancellation / barge-in behavior on speakerphone vs Bluetooth headsets.
  - OEM background battery managers keeping the floating pill overlay alive (`full` flavor).
  - Scanned English & Hindi/Devanagari PDF OCR via Play Services ML Kit model download on first run.
  - Live Web Lookup connectivity (Wikipedia, DuckDuckGo, Google News RSS) and Gemini Live latency/quota with your own API key.
