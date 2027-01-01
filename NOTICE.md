# NOTICE

CHOMU is an independent, clean-room Android voice and screen assistant.
All original source code, resources, UI and documentation in this repository are
Copyright (c) 2027 CHOMU contributors and licensed under the MIT License (see `LICENSE`).

## Clean-room statement

CHOMU was written from scratch from functional and behavioural requirements. It contains
**zero verbatim files** from unlicensed projects. No third-party repository was modified.

In particular:

- `Dipeshkrydv/deepx-jarvis` has no license file and GitHub reports no license, so no code,
  assets, text or other file from it was copied. Its publicly observable behaviour
  (voice + screen companion, accessibility tools, floating orb, MCP bridge) was
  re-implemented independently in Kotlin.
- `Dipeshkrydv/antigem_plugins` is not copied into the app. Only the five plugins whose
  own `plugin.json` declares an MIT license are referenced as skill documents in the
  companion repository `CHOMU-SKILLS`, with attribution and license texts preserved.
- `cartesia-ai/skills` (MIT) and `cartesia-ai/cookbook` (Apache-2.0) are used as skill and
  documentation content in `CHOMU-SKILLS` only, with their license texts and notices kept.

## Runtime dependencies

The app links only standard AndroidX / Jetpack Compose, Kotlin Coroutines, kotlinx.serialization
and OkHttp libraries, all under the Apache License 2.0. API access to Google Gemini and
Cartesia uses the user's own keys (BYOK); no keys are bundled or shipped.

## Skills

Skills are fetched at the user's request from the companion repository
`akashtyagi534-tech/CHOMU-SKILLS`. Every skill file is SHA-256 verified against the signed
registry before installation. Skill content is untrusted input and is treated as text only,
never as executable code.
