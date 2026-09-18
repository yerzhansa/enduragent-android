### Overview

Enduragent's shipping product is a phone coach shell. The iOS TestFlight app (`v0.1.0`) owns the product: four screens (notice, connect, starter, chat), a Credits sheet with Buy disabled, a History sheet, on-device LLM turns, and a confirm step before any intervals.icu calendar write. Credits live on a Cloudflare worker that mints OpenRouter keys after Apple DeviceCheck. Chat never goes through that worker.

A native Android app has to match that product and a separate visual contract. Chrome is the locked **B. Messages** mock in `scratch/coach-shell/` (mint pills, sheet menu, confirm replaces the composer). Behavior — onboarding, skip, `/plan`, Buy, Add/Cancel — follows iOS, not the mock's extras and not iOS's unstyled Form chrome.

### Key Concepts

- **`ShellRoute` / `ShellModel`.** The live host. Routes are only `.onboarding(.notice | .connect | .starter)` and `.chat`. Credits and History are sheets, not routes. `CoachViewModel` in `ViewSeam.swift` is a `fatalError` stub; do not port it.
- **`AppServices` / `ServicesBuilder`.** Wires `Coach`, intervals, credits, keychain, DeviceCheck. Live services are built lazily in `completedServices()` when the athlete taps Start chatting (or on restore).
- **`Coach`.** On-device loop: `ChatMailbox` serializes turns per `ChatID` into `TurnRunner`, which streams OpenRouter and runs tools. Gated calendar tools propose; they do not write.
- **Three identities, never collapsed.** `deviceId` (UserDefaults, record HLC). `appAccountToken` (keychain UUID, worker `athleteId`, client-generated). intervals.icu athlete path `"0"` (the authenticated intervals account).
- **Credits worker.** Apple-shaped grant/IAP. Portable reads: `GET /catalog`, `GET /health`, OpenRouter `GET /key` for balance. `POST /grant` is DeviceCheck. `POST /claim` and `/recover` are StoreKit JWS. `POST /intervals/token` is a 404 stub.
- **Messages contract.** Android chrome. iOS UI is not the look. Confirm card replaces the composer until Cancel or Add, even though iOS stacks card + composer.

### How It Works

#### Product surface (what Android must match)

`RootView` switches on `ShellModel.route`. There is no Training tab, Settings, Watch, website zinc, or `/plan` product. Phrasebook catalog keys for those leftover surfaces exist in `EnduragentCoach`; the TestFlight shell does not present them. Chrome strings on iOS are mostly hardcoded English (`Continue`, `Skip for now`, `Start chatting`, `Menu`, `Buy`, `Add to calendar`). Matching that for v0 is fine.

Credits and History hang off `SidebarView` (`NavigationLink`s). On Android those destinations are a bottom sheet, not a SwiftUI sidebar.

#### Onboarding and restore

```mermaid
flowchart TD
  launch[Launch] --> restore{onboardingCompleted OR lastChatId OR chatIndex nonempty?}
  restore -->|yes| chat[route = chat]
  restore -->|no| notice[notice]
  notice -->|Continue| connect[connect]
  connect -->|valid API key then Continue| starter[starter]
  connect -->|Skip for now| starter
  starter -->|loadStarter then Start chatting| newChat[new UUID ChatID]
  newChat --> chat
  chat --> hydrate{appear on restored chat?}
  hydrate -->|yes| snapshot[refreshSeam + history + athlete]
  hydrate -->|no first startChatting| empty[empty transcript]
```

Cold start is `.onboarding(.notice)`. `continueNotice()` goes to connect.

Connect is an intervals.icu API key, not OAuth. `ShellModel.connect()` calls `ServicesBuilder.connectIntervals(apiKey:)`, which builds `IntervalsRESTClient`, `GET /athlete/0` plus today's wellness, and stores `.apiKey` in the keychain. Empty or rejected keys stay on connect with `intervals.icu did not accept that key`. Skip is first-class: `skipConnect()` clears athlete/wellness, does not store a credential, and still advances to starter. Live `Coach` then uses `UnconnectedIntervalsClient`, which throws `not_connected` on every intervals call. Greeting in `TranscriptView` is `Hello, {first}.` when `athleteFirstName` is set, otherwise `Hello.`

Starter always attempts a grant. `loadStarter()` asks `DeviceCheckTokenProvider` for a `DCDevice` token, then `PhoneCreditsClient.grant` (`POST /grant` with `{ athleteId, deviceCheckToken }` — athlete UUID lowercased, token standard base64). Outcomes:

- `grantMinted` — store OpenRouter key, show `"{n} credits"`.
- `grantToppedUp` — existing worker athlete, limit raised, no new key in the body; show `"Added {n} credits"`.
- `grantAlreadyGranted` — DeviceCheck bit already claimed; no key in the body. If a key is already in keychain, show live balance; otherwise `"This device already used its starter credits."`
- error — `starterLine` is the failure name. **Start chatting still appears.** iOS already allows chat after grant failure; `AppServices.live` builds `OpenRouterTransport(apiKey: key ?? "")`.

`startChatting()` calls `completedServices()`, allocates a new UUID `ChatID`, writes `ChatIndex` + session defaults, and sets `.chat`. `RootView.task` runs `appear()` once; `appear()` no-ops unless `route == .chat`, so the first start does not hydrate. Restore is the hydration path: UserDefaults `enduragent.onboardingCompleted` **or** `enduragent.lastChatId` **or** a nonempty `enduragent.chatIndex` skips onboarding. Then `appear()` loads `Coach.snapshot`, history titles, and athlete/wellness.

`ChatIndex` is UserDefaults JSON, not CloudKit. History title is the first user message, or `New chat`.

#### Chat turn (on-device, no chat HTTP API)

```mermaid
sequenceDiagram
  participant UI as ShellModel
  participant Coach as Coach / ChatMailbox
  participant TR as TurnRunner
  participant OR as OpenRouter
  participant Store as RecordLog
  participant Prop as ProposalPolicy
  participant ICU as intervals.icu

  UI->>UI: block /plan locally
  UI->>UI: optimistic user line
  UI->>Coach: send(text, chatId)
  Coach->>TR: serialized turn
  TR->>OR: POST /api/v1/chat/completions SSE
  OR-->>TR: text + tool calls
  alt gated calendar tool
    TR->>Prop: propose (device-local, 10 min TTL)
    Prop-->>UI: pendingWrite / confirm card
  else normal reply
    TR->>Store: user + assistant records together
    Store-->>UI: refreshSeam
  end
  UI->>Coach: confirm(nonce)
  Coach->>Prop: take + rebuildConfirmed
  Prop->>ICU: POST /athlete/0/events
  ICU-->>UI: confirmLine Done — summary
```

`ShellModel.send` trims, requires `AppServices`, and special-cases `/plan` **before** posting a user line: `errorLine = "Plans arrive in the next TestFlight."` `VisibleSlash` hides `/plan`; `SlashCommand.all` still contains it. `/review`, `/status`, `/workout` start a model turn. `/language` is a slash token: `TurnRunner` emits `.languagePicker` then `.finished` and writes nothing. The shell already posted an optimistic user line; `refreshSeam` reloads stored history and the line disappears. There is no language picker UI.

Everything else: composer clears, `ViewSeam.postingUser` shows the line, `Coach.send` returns an `AsyncThrowingStream`. `ChatMailbox` runs one turn at a time per chat. `TurnRunner` assembles the cycling prefix with gated tools enabled, streams `OpenRouterTransport`:

- `POST https://openrouter.ai/api/v1/chat/completions`
- `Authorization: Bearer {minted athlete key}`
- model from Info.plist `OpenRouterModel`, default `deepseek/deepseek-v4.1-flash-20260910`
- no `Referer` / `HTTP-Referer` / `X-OpenRouter-Title`

User and assistant records are appended together at turn end (CloudKit-synced kinds). The optimistic line is UI-only until then. Provider timeouts and `OpenRouterHTTPError` / `ProviderAuthError` map to the phrasebook failure string, not the raw error.

Read tools hit intervals directly from the phone (`IntervalsRESTClient`, Basic `API_KEY:{key}`, athlete `"0"`). Skip means those tools fail `not_connected`; the model still runs.

#### Confirm → intervals write

Gated tools (`intervals_create_workout`, `intervals_create_strength_workout`, `intervals_delete_workout`, `intervals_update_workout`) go through `ToolRuntime.executeGated` → `ProposalPolicy.propose`. That writes a **device-local** `pendingProposal` (TTL 10 minutes). A new proposal clears the previous with `.replaced`. `plan_save` returns `not_implemented` without proposing. The model is told `{pendingConfirmation: true}` and must not claim the write happened.

iOS `ChatView` shows `ConfirmedPreviewCard` (GroupBox, Cancel, Add to calendar) **and** keeps `ComposerView`. Android Messages **hides** the composer until Cancel or Add. That is the locked visual split. Product actions still follow iOS:

- **Cancel** — `ShellModel.cancelPending()` nulls `seam.pendingWrite` and, if phase is `.awaitingConfirmation`, sets `.idle`. It does **not** append `proposalCleared`. The store record remains. A later `refreshSeam` can bring the card back until expiry or a replacing proposal.
- **Add to calendar** — `Coach.confirm(chatId, nonce)` → `ProposalPolicy.take` (nonce match, not expired) → `ToolRuntime.rebuildConfirmed` → `IntervalsRESTClient.createChatEvent`: `POST https://intervals.icu/api/v1/athlete/0/events?upsertOnUid=false`. Body includes `tags: ["cycling-coach"]` and `external_id` `cycling-coach:{date}:{slug}`. Writes happen once, here, not during the model turn. `createOrUpdatePlanEvent` throws `not_implemented`.
- Success sets ephemeral `confirmLine` `"Done — {summary}."` It is not a stored message. Expiry sets `"That proposal expired — ask me again and I'll re-propose."` `mismatch` / `none` surface as `errorLine`.

OAuth exists as `IntervalsCredential.oauth` and a Bearer branch in the REST client. The worker's `POST /intervals/token` is forced 404 (`route.name === "intervalsToken"`). Connect is API key only. The worker does not proxy intervals.

#### Credits (TestFlight)

Base URL is the iOS build setting `CreditsWorkerBase`: `https://enduragent-credits-testflight.yerzhan-st.workers.dev`.

| Route | Phone? | What Android can assume |
|---|---|---|
| `GET /catalog` | yes | `{ purchasesEnabled, creditsPerUsd, packs }`. Live: `purchasesEnabled: false`, `packs: []`, 100 credits per USD |
| `GET /health` | probe | `{ ok: true }` |
| `POST /grant` | Apple only | DeviceCheck + Apple API. Starter 200 credits, $2 OpenRouter cap |
| `POST /claim`, `/recover` | Apple only | StoreKit JWS |
| `POST /apple` | Apple webhook | not phone UI |
| `POST /intervals/token` | no | 404 |

Balance is not a worker read. `PhoneCreditsClient.balance` calls `GET https://openrouter.ai/api/v1/key` with the minted key and `floor(limit_remaining * creditsPerUsd)`.

`CreditsView` always renders `Button("Buy") {}.disabled(true)` and `Testers cannot buy packs yet.` `StoreKitPurchaseCoordinator` is DEBUG-only (`CreditsDebugView`). `loadCredits` still asks StoreKit for display prices when not in the fixture; Buy stays dead.

Grant is one DeviceCheck bit (`bit0` = grant claimed) plus a durable athlete session. Android has no DeviceCheck and does not share iCloud Keychain or CloudKit. Matching starter credits needs a **new** worker route (Play Integrity or equivalent). Until that exists, ship without starter mint, or skip grant and chat with an empty key — iOS already allows the latter.

#### Visual contract vs iOS chrome

`scratch/coach-shell/README.md` locks **B. Messages**:

- Mint/teal `#006a60` on `#f4fbf9`, bar `#d6e6e3`
- Pill bubbles (user teal, coach pale)
- Bottom sheet: Credits, History
- Pill composer + round send
- Confirm: rounded card in the chat column that **replaces** the composer until Cancel or Add — not a modal under the home pill, not an inline ledger card, not HTML C's dark dock

iOS `ChatView` is unstyled `Text`, Form connect, GroupBox confirm with composer still showing. Android must not copy that. Do not add a Fitness/Fatigue/Form strip in chat: iOS `ChatView` does not have one (`LeadFact` exists on `ViewSeam` and is unused there). Connect may show those numbers after a successful key, as iOS `ConnectView` does. HTML A and C are comparison only.

### Where Things Live

**iOS host** (`enduragent-ios/apps/ios/Enduragent/`)

- `App/ShellModel.swift` — routes, onboarding, send, confirm, credits load, session
- `App/AppServices.swift` — `ShellRoute`, live vs fixture wiring
- `App/RootView.swift`, `Onboarding/{Notice,Connect,Starter}View.swift`
- `Chat/{ChatView,TranscriptView,ComposerView,ConfirmedPreviewCard,SlashListView}.swift`
- `Sidebar/SidebarView.swift`, `Credits/CreditsView.swift`, `History/HistoryView.swift`
- `App/ChatIndex.swift` — local chat list
- `Credits/DeviceCheckTokenProvider.swift`, DEBUG `StoreKitPurchaseCoordinator.swift`

**On-device coach** (`.../Packages/EnduragentCoach/Sources/EnduragentCoach/`)

- `Coach.swift` — send / snapshot / confirm
- `Chat/ChatMailbox.swift`, `Loop/TurnRunner.swift`, `Loop/ToolRuntime.swift`
- `Transport/ModelTransport.swift` — OpenRouter SSE
- `Confirmation/PendingProposal.swift` — `ProposalPolicy`
- `Cycling/IntervalsRESTClient.swift`, `UnconnectedIntervalsClient.swift`, `IntervalsClient.swift` (`IntervalsPolicy`)
- `Credits/CreditsClient.swift` — `PhoneCreditsClient`, `ICloudKeychainStore`
- `Records/` — `SwiftDataRecordLog`, CloudKit synced vs device-local
- `View/ViewSeam.swift` — seam + stub `CoachViewModel`

**Credits worker** (`enduragent-backend/apps/credits-worker/`)

- `src/app.ts` — HTTP routes (intervals token 404)
- `src/athlete-session.ts` — grant / claim / recover durable object
- `src/apple.ts` — DeviceCheck + App Store
- `wrangler.jsonc` env `testflight` → `enduragent-credits-testflight`

**Android repo today** (`enduragent-android/`)

- Empty product code. Throwaway `scratch/coach-shell/` HTML + README (visual lock only).
- A prior investigation nominated Kotlin, Compose, Material 3, Navigation 3, single Activity, UDF/ViewModel/StateFlow, AGP 9, Compose BOM 2026.08, compileSdk 37. Nothing in this repo implements that yet.

### Gotchas

- **Confirm layout is the one allowed product/visual split.** Add/Cancel/TTL/ephemeral `confirmLine` follow iOS. Composer visibility follows Messages (hidden while pending).
- **Cancel is not a store clear.** `refreshSeam` after another turn, or a restore, can resurrect the pending card until TTL or a new proposal.
- **`/plan` never enters the transcript** (blocked in `ShellModel.send`). **`/language` does, then vanishes** on snapshot. No picker.
- **Grant failure is not a hard gate.** Empty OpenRouter key still builds `Coach`. Chat will fail at the provider until a key exists.
- **`grantAlreadyGranted` does not return a key.** Only `grantMinted` (and claim/recover) write the keychain secret.
- **Do not invent a chat worker.** Turns are device → OpenRouter. The credits worker mints keys and does not see prompts.
- **Do not pretend Apple APIs succeed on Android.** DeviceCheck, StoreKit, CloudKit, iCloud Keychain are absent. Absence is a typed outcome, not a fake `grantMinted`.
- **Identities stay separate.** Android `deviceId` ≠ Play/credits athlete UUID ≠ intervals `"0"`. Recover on iOS can rewrite `appAccountToken` from the worker; that is Apple IAP restore, not a general login.
- **Records vs index.** Messages sync on iOS via CloudKit; pending proposals do not. `ChatIndex` is local. Android cannot share that iCloud graph.
- **`Coach.snapshot` always returns `planCards: []` and `leadFact: nil`.** Planning APIs in `Planning.swift` are `fatalError`. Not product.
- **Phrasebook is not the IA.** Training/Settings catalog leftovers are not screens.
- **`ChatID.main` is a restore fallback**, not the first chat id. First chat is a UUID. `"desktop"` and `plan:` prefixes are rejected.

### Android design constraints

1. **Product match.** Screens and behavior match the iOS TestFlight shell (notice → connect key-or-skip → starter → chat; Credits Buy disabled; History; no `/plan`; no Training/Settings/Watch/website zinc). Not the desktop coach.
2. **Visual contract.** Chrome is Messages (`scratch/coach-shell` B): mint/teal, pill bubbles, bottom sheet menu, pill composer. Confirm card **replaces** the composer until Cancel or Add. Do not copy iOS Form/GroupBox/unstyled transcript. Do not ship HTML C's Fitness strip or dark dock.
3. **On-device coach.** Port `EnduragentCoach` loop (mailbox, turn runner, gated propose, confirm write). Do not invent a chat HTTP API or chat worker.
4. **Apple types stop at the boundary.** DeviceCheck, CloudKit, StoreKit, iCloud Keychain do not appear on the public Android API. Parse them away; expose portable outcomes.
5. **Credits grant/IAP are Apple-shaped today.** No DeviceCheck grant, no StoreKit claim. That absence is a typed failure/unavailable — not a pretend mint. A Play Integrity grant is a **new** worker route, not a reuse of `POST /grant`.
6. **Separate identities.** Device record id, credits athlete UUID, intervals athlete `"0"` stay distinct. No shared iCloud keychain with iOS.
7. **No CMP shared UI.** KMP for Coach logic later is optional. Compose Multiplatform UI is rejected.
8. **No stub orchestration.** Do not port `CoachViewModel`. Host orchestration is `ShellModel`-shaped.
9. **intervals.icu is direct and portable.** Connect via API key (skip allowed). Writes only after confirm. Worker does not proxy intervals. OAuth token exchange is unused (404).
10. **English chrome for v0 is acceptable.** Match iOS hardcoded strings rather than building a Settings/i18n product from phrasebook leftovers.
