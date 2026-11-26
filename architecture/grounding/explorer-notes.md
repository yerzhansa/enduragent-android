# Explorer notes (Phase A)

Question: How does Enduragent's iPhone coach shell work, and how do credits-worker and intervals.icu bound a native Android app that must match that product and the Messages visual contract?

Explorers: iOS journey [d8d22454](d8d22454-59c3-48d0-b832-f9a19fef1e44), chat/confirm [33b877fe](33b877fe-d6ac-4e6d-aae6-8fac2c5035f2), worker/HTTP [bb563e70](bb563e70-8e69-4f31-bdd7-3f29d2a4c9ed).

Trees: `/Users/yerzhansagyt/projects/enduragent/ios`, `/Users/yerzhansagyt/projects/enduragent/backend/apps/credits-worker`, `/Users/yerzhansagyt/projects/enduragent/android/scratch/coach-shell`.

## Product to match (iOS TestFlight v0.1.0)

Four `ShellRoute` cases only: notice, connect, starter, chat. Credits and History are sheet destinations, not routes.

Journey: notice continue → connect (API key or skip) → starter (`loadStarter` DeviceCheck + POST `/grant`) → Start chatting even if grant failed → new UUID `ChatID` → chat.

Restore: UserDefaults `enduragent.onboardingCompleted` OR `enduragent.lastChatId` OR chat index nonempty → skip onboarding to `.chat`. `appear()` hydrates only on restored chat, not after first `startChatting()`.

Skip connect: no intervals credential; live Coach uses `UnconnectedIntervalsClient` (`not_connected`). Greeting `Hello.` vs `Hello, {first}.` from intervals athlete name.

`/plan` hidden (`VisibleSlash`) and blocked in `ShellModel.send` with `Plans arrive in the next TestFlight.` `/review` `/status` `/workout` `/language` are slash tokens. `/language` emits `.languagePicker` then refresh wipes the optimistic user line; no picker UI.

Buy always `.disabled(true)`. Copy: Testers cannot buy packs yet. StoreKit coordinator is DEBUG only.

Confirm: `ConfirmedPreviewCard` GroupBox + Cancel + Add to calendar. Composer stays visible on iOS. TTL 10 minutes. Cancel is UI-only (pending record remains). Add → `Coach.confirm` → intervals write once; `confirmLine` `Done — {summary}.` is ephemeral shell state, not a stored message.

No Training, Settings, Watch, website zinc, `/plan` product.

## Visual contract (Android, not iOS chrome)

`scratch/coach-shell/README.md` locked B. Messages:

- Mint/teal `#006a60` on `#f4fbf9`, bar `#d6e6e3`
- Pill bubbles (user teal, coach pale)
- Bottom sheet menu: Credits, History
- Pill composer
- Confirm rounded card **replaces** composer until Cancel or Add

iOS ChatView is unstyled `Text`, Form connect, GroupBox confirm with composer still showing. Android must not copy that chrome. Do not add a Fitness/Fatigue/Form chat strip (iOS ChatView does not; HTML C/B extras are not product).

## On-device coach (no chat HTTP API)

`ShellModel` → `Coach.send` → `ChatMailbox` (serial per chatId) → `TurnRunner` → `OpenRouterTransport` SSE `POST https://openrouter.ai/api/v1/chat/completions` Bearer minted athlete key. Model Info.plist `OpenRouterModel` default `deepseek/deepseek-v4.1-flash-20260910`. No Referer / X-OpenRouter-Title.

Gated calendar tools propose only. Write happens on confirm via `IntervalsRESTClient` `POST https://intervals.icu/api/v1/athlete/0/events?upsertOnUid=false` Basic `API_KEY:{key}`. Tag `cycling-coach`, `external_id` `cycling-coach:{date}:{slug}`.

Records: CloudKit synced user/assistant messages; device-local pending proposals. `ChatIndex` is UserDefaults, not CloudKit. History titles first user message or `New chat`.

User+assistant records written together at turn end. Optimistic user line first. `confirmLine` not persisted.

## Credits worker (TestFlight)

Base: `https://enduragent-credits-testflight.yerzhan-st.workers.dev`

| Route | Portable | Notes |
|---|---|---|
| GET `/catalog` | yes | `{ purchasesEnabled, creditsPerUsd, packs }`. Live packs `[]`, purchasesEnabled false |
| GET `/health` | yes | `{ ok: true }` |
| POST `/grant` | **no** | DeviceCheck + Apple API. Body `{ athleteId UUID, deviceCheckToken standard base64 }` |
| POST `/claim` `/recover` | **no** | StoreKit JWS |
| POST `/intervals/token` | **404** | stub |
| POST `/apple` | Apple webhook | not phone UI |

Starter: 200 credits, $2 cap. `grantMinted` stores OpenRouter key. `grantAlreadyGranted` returns no key. Balance: `GET https://openrouter.ai/api/v1/key` floor(`limit_remaining * creditsPerUsd`).

Identities must stay separate: UserDefaults `deviceId` (records), keychain `appAccountToken` (worker athlete UUID, client-generated), intervals athlete `0`.

Android cannot DeviceCheck, cannot share iCloud Keychain/CloudKit. Matching starter credits needs a new worker route (Play Integrity). Ship without starter mint until then, or skip grant and chat with empty key (iOS already allows Start chatting after grant failure).

## intervals.icu (portable)

Connect: GET `/athlete/0` + wellness. Skip allowed. Writes only after confirm. OAuth type exists unused. Worker does not proxy intervals.

## Android repo today

Empty git, no Kotlin. Throwaway HTML only. Fall 2026 stack from prior investigation: Kotlin, Compose, Material 3, Navigation 3, single Activity, UDF/ViewModel/StateFlow, AGP 9, Compose BOM 2026.08, compileSdk 37.

## Constraints for design

1. Product screens and behavior match iOS shell, not desktop.
2. Chrome is Messages contract.
3. Coach loop stays on-device (port EnduragentCoach logic, do not invent a chat worker).
4. Parse Apple/CloudKit/StoreKit/DeviceCheck at the Android boundary; do not put those types on the public Android API.
5. Credits grant/IAP are Apple-shaped today. Android design must make that absence a typed outcome, not a pretend success.
6. KMP later optional for Coach logic; CMP shared UI rejected.
7. Phrasebook leftovers (Training/Settings) are not product. Hardcoded English chrome on iOS is fine to match for v0.
8. `CoachViewModel` in iOS is `fatalError`. Real orchestration is `ShellModel`. Do not port the stub.
