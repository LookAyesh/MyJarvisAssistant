# MyJarvis Assistant (`com.myjarvis.assistant`)

A clean, original, privacy-first Android AI Voice & Screen Companion built from scratch in **Kotlin + Jetpack Compose (Material 3)** with **Gradle Kotlin DSL**.

## Screenshots
| Onboarding | Live Voice | Settings Studio | PDF Reader |
| :---: | :---: | :---: | :---: |
| ![OnboardingScreen](docs/screenshots/preview_onboarding.png) | ![HomeVoiceScreen](docs/screenshots/preview_home_voice.png) | ![SettingsScreen](docs/screenshots/preview_settings.png) | ![PdfReaderScreen](docs/screenshots/preview_pdf_reader.png) |

## Key Features
- **Real-Time Duplex Voice Engine (Gemini Live API)**
  - WebSocket streaming to `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent` with `x-goog-api-key` header authentication.
  - Dynamic model discovery via `GET /v1beta/models` (ranks `bidiGenerateContent` native-audio live models newest-first, with graceful fallback to `gemini-2.5-flash-native-audio-preview-12-2025` and REST `streamGenerateContent?alt=sse` on Live failure or HTTP 429).
  - 16 kHz mono PCM16 `AudioRecord` uplink (safely attaches `AcousticEchoCanceler`, `NoiseSuppressor`, `AutomaticGainControl` when available) + 24 kHz mono PCM16 `AudioTrack` downlink.
  - Instant barge-in (`AudioTrack.flush()` + generation gating + zero local TTS overlap).
- **Buttery Smooth Motion & Customization Studio**
  - Physics-based `spring()` transitions, `@Immutable` UI state, `derivedStateOf`, `graphicsLayer`, and GPU-friendly 60/120 fps `Canvas` visualizer (Orb, Waveform, Concentric Rings, Minimal Dot) driven by smoothed RMS amplitude.
  - Live themes (Dynamic Material You on Android 12+, AMOLED Black, Dark, Light), accent presets + custom hex color picker, glow/size sliders, font/bubble density, haptics toggle, Reduce Motion toggle.
  - Draggable floating pill overlay with velocity-aware damped spring snap-to-edge physics, customizable size/opacity/auto-fade/buttons, Quick Settings Tile, and 1-tap Kill Switch.
  - Persona presets (Friendly Friend, Concise Pro, Tutor, Hinglish Buddy), custom system prompt, assistant name, voice selector, language preference (English/Hindi/Hinglish/Auto), and response length.
- **Safety & Privacy Architecture**
  - Minimal permissions only (`INTERNET`, `ACCESS_NETWORK_STATE`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `SYSTEM_ALERT_WINDOW`, `WAKE_LOCK`). No SMS, contacts, call logs, broad storage, install-packages, or notification-listener permissions.
  - `AndroidKeyStore` `AES/GCM/NoPadding` encrypted API key storage (fresh random IV per write, zero plaintext fallback, redacting logger).
  - Fail-closed privacy blocklist (banking, UPI, payment apps, password managers, authenticators, system security packages + user-editable additions).
  - Password/PIN node skipping, regex masking for OTPs/cards/CVVs/PINs/API tokens, `<untrusted_screen_text>` prompt-injection delimiters, 10-action per-session limit, 5-second step timeout, and single-use expiring human confirmation gate for destructive/financial verbs.
  - Manifest hardened (`allowBackup="false"`, `usesCleartextTraffic="false"`, strict `network_security_config.xml`).
- **Zero-Permission PDF & Document Reader**
  - Uses Android's `ACTION_OPEN_DOCUMENT` picker, `PdfRenderer` visual previews, and bounded pure-Kotlin PDF text stream extraction (no storage permissions).

---

## Building & Signing a Release APK Locally

Keep your release keystore **outside** this repository (`.gitignore` already blocks `*.jks`, `*.keystore`, `key.properties`, and `.env`).

### 1. Generate your local release keystore (`keytool`)
```bash
mkdir -p ~/android-keys
keytool -genkeypair -v \
  -keystore ~/android-keys/myjarvis-release.jks \
  -alias myjarvis \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000
```

### 2. Sign your release APK
Option A — Build unsigned release APK, then sign with `apksigner`:
```bash
./gradlew assembleRelease
$ANDROID_HOME/build-tools/35.0.0/apksigner sign \
  --ks ~/android-keys/myjarvis-release.jks \
  --ks-key-alias myjarvis \
  --out app/build/outputs/apk/release/MyJarvis-release-signed.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
$ANDROID_HOME/build-tools/35.0.0/apksigner verify \
  app/build/outputs/apk/release/MyJarvis-release-signed.apk
```

Option B — Configure local signing in Gradle using environment variables (never commit passwords!).

---

## Installing on Your Phone

### Via ADB
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
*(Or replace with your signed release APK path.)*

### Standard APK Install
Copy the APK to your device, tap it in your file manager, and allow installation from that source once.

---

## Enabling Accessibility on Android 13–16 (Restricted Settings)

When sideloaded (not installed from an app store), Android disables Accessibility toggles until you explicitly allow Restricted Settings:

1. Open **Settings → Apps → MyJarvis** (or tap **Restricted Settings Guide → Open App Info** inside the app — any floating pill overlay is auto-hidden first).
2. Tap the **⋮** menu in the top-right corner.
3. Tap **Allow restricted settings** and verify with your PIN / fingerprint.
4. Go back to **Settings → Accessibility → MyJarvis Screen Companion** and toggle it **ON**.

---

## Verification & Physical-Device Testing Notes

- **Verified build & security checks:**
  - `./gradlew testDebugUnitTest`: **22/22 passed** (`PrivacyBlocklistTest`: 6, `SensitiveTextMaskerTest`: 5, `ConfirmationGateTest`: 5, `GeminiModelDiscoveryTest`: 3, `PromptInjectionGuardTest`: 3).
  - `./gradlew lintDebug`: **0 errors**, 23 non-critical warnings (primarily `UseKtx` style suggestions, `OldTargetApi` for `targetSdk = 35`, API 30/33 XML attributes, and `ObsoleteSdkInt` on `mipmap-anydpi-v26`).
  - `./gradlew assembleDebug`: Built `app/build/outputs/apk/debug/app-debug.apk` (17 MB).
  - `aapt2 dump permissions` & merged manifest audit: confirmed only the 9 minimal requested permissions (plus AndroidX's internal `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`), zero forbidden permissions, `allowBackup="false"`, `usesCleartextTraffic="false"`, and zero hardcoded API keys.
- **Recommended checks on a real phone:**
  - Hardware acoustic echo cancellation / barge-in behavior on speakerphone vs Bluetooth headsets (varies by OEM HAL).
  - OEM background battery managers (Xiaomi MIUI/HyperOS, Samsung One UI, Oppo/OnePlus/Vivo) may pause the floating pill overlay when swiped from recents unless set to "Unrestricted".
  - `takeScreenshot()` behavior on Android 11+ (API 30+) vs tree-only fallback on Android 8–10 (API 26–29).
  - Live API latency and quota behavior with your personal Google AI Studio API key.
  - Scanned/image-only PDFs and Devanagari/Hindi font rendering inside `PdfRenderer`.
