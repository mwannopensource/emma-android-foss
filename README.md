# Emma for Android (`com.wannlabs.emma`)

Native Kotlin + Jetpack Compose Android AI Assistant powered by **Wannlabs Emma** (`https://build.wannlabs.com/api`).

## Features

- **System Default Digital Assistant (`VoiceInteractionService` + `ACTION_ASSIST`)**
  - Replace Gemini / Google Assistant in Android Settings → Default apps → Digital assistant app.
  - Long-press the power button or swipe up from the bottom corner to summon Emma's translucent overlay over any app.
  - Captures on-screen text (`AssistStructure`), active URL (`AssistContent`), and screenshot so you can tap **"Ask about this screen"** or **"Summarize screen"**.
- **Native Android Phone Actions**
  - Alarms & Timers (`set_alarm`, `set_timer`)
  - Launch any installed app (`open_app`)
  - Calls, SMS & WhatsApp (`call_contact`, `send_sms`, `send_whatsapp` — always confirmed before sending)
  - Google Maps turn-by-turn navigation (`navigate`)
  - Play songs/podcasts via Spotify / YouTube Music (`play_media`)
  - Flashlight, volume, media playback, Do Not Disturb, Wi-Fi / Bluetooth settings panels (`toggle_flashlight`, `device_control`)
  - Direct **Wannlabs Calendar** schedule inspection & event creation (`calendar_list`, `calendar_create`)
- **Opt-In Agentic UI Control (`EmmaAccessibilityService`)**
  - Inspects live screen UI elements and executes multi-step taps, typing, and scrolling inside third-party apps.
  - Displays a translucent floating **Emma Working · STOP** pill at all times.
  - Built-in safety gate pauses for explicit approval before clicking any payment, checkout, send, delete, or submit action.
- **Hands-Free Live Voice Mode**
  - Animated Wannlabs Ember orb responding in real time to microphone amplitude.
  - Dual voice engine: Wannlabs Whisper STT + Kokoro TTS (`/voice/transcribe`, `/voice/speak`) or Android on-device speech recognition & TTS.
- **Full Wannlabs Cloud Capabilities**
  - Live WebSocket streaming (`/wlchat/ws`) with automatic SSE fallback, conversation history, model picker, camera/gallery/PDF attachments, and all Emma server tools (Web Search, Drive, Docs, Slides, Sheets, Image Generation, Emma Brain).
- **Everywhere Entry Points**
  - Quick Settings Tile (**Ask Emma**)
  - Home Screen Widget (**Emma AI Bar**)
  - Android Share Sheet target (**Ask Emma** for text, links, images, and PDFs)

## Build & Install

```bash
chmod +x scripts/build-apk.sh
./scripts/build-apk.sh
```

The signed release APK is written to `releases/Emma-Android-1.0.0.apk` and `releases/Emma-Android-latest.apk`.

To install directly onto a USB/Wi-Fi connected Android phone:

```bash
adb install -r releases/Emma-Android-latest.apk
```
