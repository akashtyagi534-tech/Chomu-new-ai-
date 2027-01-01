# CHOMU

**CHOMU** is an independent, clean-room Android voice and screen assistant:
talk to it, let it see the screen, and let it act on your phone with your approval.

- Package: `com.chomu.app`
- Version: `1.0.0` (versionCode 1)
- Stack: Kotlin 2.0.21, Jetpack Compose (Material 3), minSdk 26, target/compileSdk 35
- License: MIT (original work; see `LICENSE` and `NOTICE.md`)
- Skills store: [akashtyagi534-tech/CHOMU-SKILLS](https://github.com/akashtyagi534-tech/CHOMU-SKILLS)

> CHOMU is built from scratch. It does not copy unlicensed third-party code and it does not
> modify any other repository. See `NOTICE.md`.

## Features

- **Chat assistant** — text chat with Gemini using your own API key (BYOK), stored encrypted
  on device (`SecureStore`).
- **Voice** — Android system TTS or Cartesia TTS (optional), speech recognition, and
  full-duplex **Gemini Live** voice calls in a foreground service.
- **Screen control** — an Accessibility service exposes the current screen as a compact
  node tree; CHOMU can read it, tap, type, scroll, open apps and navigate back. A
  floating orb shows status, live captions and highlights the target being guided.
- **Safety gate** — consequential actions (sending messages, payments, deleting, posting,
  calls, etc.) pause for explicit confirmation with a short summary before running.
- **Memory** — on-device SQLite memory of conversation history and user facts.
- **Skills** — versioned `CHOMU-SKILLS` registry fetched over HTTPS; every `SKILL.md` is
  SHA-256 verified before install. Built-in skills work offline.
- **MCP bridge** — loopback-only (`127.0.0.1:8789`) Streamable HTTP MCP server with a bearer
  token, exposing phone tools to desktop/terminal agents.
- **Updates** — checks the GitHub Releases feed for newer versions.
- **UI** — Home (chat + voice orb), Skills, Memory and Settings screens in a dark
  midnight/amber theme.

## Project layout

```
app/src/main/java/com/chomu/app/
  brain/         AssistantController, CommandRouter, GeminiClient, ToolExecutor, Persona
  voice/         VoiceEngine (system TTS + Cartesia), SpeechInput, GeminiLiveClient, LiveProtocol, PcmAudio
  accessibility/ ChomuAccessibilityService, NodeMatcher
  overlay/       FloatingOrbService, OrbView
  service/       VoiceCallService, McpService, OrbActionReceiver, ChomuNotifications
  mcp/           LocalMcpServer, McpProtocol, ChomuMcpTools
  skills/        SkillManager, SkillModels
  data/          MemoryDb
  core/          Models, ChomuPrefs, SecureStore, SafetyGate, TextTools, AppUpdateChecker
  ui/            Theme, HomeScreen, SkillsScreen, MemoryScreen, SettingsScreen
app/src/test/    JVM unit tests (routing, safety, matching, protocol, registry, MCP)
docs/            Architecture notes
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for details.

## Build

Requirements: JDK 17 and Android SDK (platform 35, build-tools 35.x).

```bash
./gradlew testDebugUnitTest          # 56 JVM unit tests
./gradlew assembleDebug              # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease            # minified release APK
```

Release signing is configured through environment variables (never committed):

| Variable | Meaning |
| --- | --- |
| `CHOMU_KEYSTORE_PATH` | path to the PKCS12/JKS release keystore |
| `CHOMU_KEYSTORE_PASSWORD` | store password |
| `CHOMU_KEY_ALIAS` | key alias (`chomu`) |
| `CHOMU_KEY_PASSWORD` | key password |

Without these variables a release build falls back to debug signing.

GitHub Actions (`.github/workflows/android.yml`) runs the tests and builds on every push,
and publishes a signed APK to GitHub Releases when a `v*` tag is pushed.

## Permissions

- `INTERNET`, `ACCESS_NETWORK_STATE` — Gemini / Cartesia / skills registry / update check
- `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS` — voice input and Live calls
- `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE*` — voice call, floating orb and MCP services
- `SYSTEM_ALERT_WINDOW` — optional floating orb overlay
- `CAMERA` — flashlight tool
- Accessibility service — opt-in from Android Settings; can be turned off anytime

## Privacy

- API keys are encrypted at rest with an Android Keystore-backed AES key.
- Chat history, memory facts and installed skills stay on the device.
- The MCP bridge binds only to `127.0.0.1` and requires a per-install bearer token.
- No analytics, no ads, no bundled API keys.
