# CHOMU architecture

## Layers

1. **UI (Compose)** — `MainActivity` hosts `HomeScreen`, `SkillsScreen`, `MemoryScreen`,
   `SettingsScreen`. State comes from `AssistantController` flows and `ChomuPrefs.state`.
2. **Brain** — `AssistantController` routes each message:
   - `SafetyGate` pending approval → affirm/deny/route as new request
   - `CommandRouter` deterministic offline commands (open app, flashlight, call, etc.)
   - tool-calling loop against `GeminiClient` when a key is configured
   - fallback to built-in skills / offline reply
3. **Tools** — `ToolExecutor` is the single entry point for phone actions, used by chat,
   Gemini Live function calls and the MCP bridge. Sensitive calls create a
   `PendingApproval` through `SafetyGate` and only run after confirmation.
4. **Android integrations**
   - `ChomuAccessibilityService`: screen snapshot (compact node list), tap, type, scroll,
     global actions, app launch.
   - `FloatingOrbService`: overlay orb / captions / guidance highlight (foreground service).
   - `VoiceCallService`: Gemini Live full-duplex call (foreground, microphone type).
   - `McpService`: runs `LocalMcpServer` on loopback with bearer auth.
5. **Data** — `ChomuPrefs` (SharedPreferences; keys encrypted via `SecureStore` using
   Android Keystore AES-GCM), `MemoryDb` (SQLiteOpenHelper: messages, facts), installed
   skills stored under `filesDir/skills/<id>/<version>/`.
6. **Skills** — `SkillManager` fetches `registry.json` (schema_version 1), validates, then
   downloads each `SKILL.md`, checks the SHA-256 from the registry and installs atomically.

## Voice pipeline

- Input: Android `SpeechRecognizer` or Gemini Live audio (PCM 16 kHz mic → Live websocket).
- Output: `VoiceEngine` picks Cartesia HTTP TTS when a Cartesia key is set, otherwise
  Android `TextToSpeech`; Live sessions play PCM 24 kHz audio through `PcmAudio`.
- Language: auto / English / Hindi / Hinglish for the persona and TTS locale.

## Safety model

`SafetyGate` classifies tool calls: anything that sends, posts, calls, pays, deletes or
otherwise leaves the phone as an externally visible action requires explicit confirmation.
Pending approvals expire. The gate is enforced inside `ToolExecutor`, not only in the UI, so
MCP and Live callers cannot bypass it.

## Clean-room boundary

No source file, asset, font or text from unlicensed repositories. The only third-party
content is referenced through the companion `CHOMU-SKILLS` repository, which contains only
MIT/Apache-2.0 licensed material with attribution and license texts.
