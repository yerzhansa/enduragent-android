## Learned User Preferences

- Match the current iOS TestFlight coach shell exactly; do not add Training, Settings, website control-plane, or unused Phrasebook surfaces.
- Ship native Android UI and stack (Kotlin, Jetpack Compose, Material 3, Navigation 3). Do not clone SwiftUI, and do not use KMP, Compose Multiplatform, Flutter, or XML Views for this app.
- Visual contract is B. Messages (mint pills, sheet menu, confirm card that replaces the composer). Do not use A. Ledger or C. Ride brief.

## Learned Workspace Facts

- Gradle modules: `:coach` owns the on-device loop; `:host` owns product policy and types; `:app` owns Compose chrome.
- UI is `ShellSnapshot` plus `ShellIntent` only. `ChatDock` is XOR `Composer | Confirm`. Navigation 3 keys are only `Onboarding` and `Chat`; Credits and History are sheets, not routes.
- Compose must not import Coach, OkHttp, OpenRouter, or intervals JSON. Athlete-facing chrome copy lives in host `Chrome.kt`.
- Starter mint is `AbsentStarterMint` until a Play Integrity worker exists; never POST `/grant`. Pack Buy stays disabled. `/plan` is hidden and blocked with the TestFlight copy.
- Chat turns go on-device to OpenRouter; calendar writes go to intervals.icu after Add. There is no chat HTTP API. Credits `/grant`, `/claim`, and `/recover` are Apple-shaped.
- iOS (`enduragent-ios`) is the product spec. Architecture contract is `architecture/rationale.md` and `architecture/sketch.md`. Locked throwaway visual is `scratch/coach-shell`.
