## Learned User Preferences

- Match the current iOS TestFlight coach shell exactly; do not add Training, Settings, website control-plane, or unused Phrasebook surfaces.
- Ship native Android UI and stack (Kotlin, Jetpack Compose, Material 3, Navigation 3). Do not clone SwiftUI, and do not use KMP, Compose Multiplatform, Flutter, or XML Views for this app.
- Visual contract is B. Messages (mint pills, sheet menu, confirm card that replaces the composer). Do not use A. Ledger or C. Ride brief.
- Starter credits must be a Play Integrity analogue of iOS DeviceCheck minting; do not copy Apple DeviceCheck or POST `/grant`.
- Never print, paste, or commit service-account JSON, API keys, cert digests, or worker secret values; create those locally off-repo and ask the user instead.
- No physical Android device is available; do not assume a local phone, emulator, or Firebase Device Streaming rental for Play Console verification or Play Integrity licensed checks.

## Learned Workspace Facts

- Gradle modules: `:coach` owns the on-device loop; `:host` owns product policy and types; `:app` owns Compose chrome, Play Integrity SDK, and Keystore secret/attempt stores. Application id is `icu.enduragent.app`.
- UI is `ShellSnapshot` plus `ShellIntent` only. `ChatDock` is XOR `Composer | Confirm`. Navigation 3 keys are only `Onboarding` and `Chat`; Credits and History are sheets, not routes.
- Compose must not import Coach, OkHttp, OpenRouter, Play Integrity, or intervals JSON. Athlete-facing chrome copy lives in host `Chrome.kt`. Worker JSON parses in `:host`; Play SDK stays in `:app`.
- Live starter is host `IntegrityStarterMint` posting only `POST /integrity-grant`. Never Apple `POST /grant`. `LoadStarter` only `resolve()` then snapshot; mint writes the OpenRouter key and `ChatBearer` picks it up. `CreditsPort` is catalog/balance only. Pack Buy stays disabled. `/plan` is hidden and blocked with the TestFlight copy. Host tests keep `AbsentStarterMint`. Play cloud project `0` skips the SDK. Debug builds read `play.cloud.project.number` from gitignored `local.properties` or `PLAY_CLOUD_PROJECT_NUMBER`; release stays `0` unless CI injects it.
- Chat turns go on-device to OpenRouter; `OpenRouterTransport` reads `ChatBearer` from `SecretStore` per stream. Calendar writes go to intervals.icu after Add. There is no chat HTTP API. Credits `/grant`, `/claim`, and `/recover` stay Apple-shaped; `/integrity-grant` verifies Play then reuses worker `fundGrant`. Worker Play verify uses off-repo secrets `GOOGLE_PLAY_INTEGRITY_EMAIL`, `GOOGLE_PLAY_INTEGRITY_PRIVATE_KEY`, `ANDROID_PACKAGE_NAME`, and `ANDROID_CERT_DIGEST` (Play App Signing SHA-256, not the debug keystore). Live mint also needs that route deployed; emulator and sideload usually fail Play. Licensed verdicts need a Play-installed Internal Testing build, not an Android Studio sideload.
- Debug OpenRouter keys seed from gitignored `local.properties` (`openrouter.api.key`) or `OPENROUTER_API_KEY`; release builds stay empty.
- iOS (`ios`) is the product spec. Architecture contract is `architecture/rationale.md` and `architecture/sketch.md`. Locked throwaway visual is `scratch/coach-shell`.
