## Problem

Android has to match the iOS TestFlight shell (notice → connect key-or-skip → starter → chat; Credits Buy dead; History; `/plan` blocked) with Messages chrome, while turns stay on-device to OpenRouter. The repo is empty. Host orchestration is `ShellModel`, not the `fatalError` `CoachViewModel`. Grant/claim are DeviceCheck and StoreKit; CloudKit and iCloud Keychain are absent. Three identities must not collapse. Confirm replaces the composer. The non-obvious part is the public names: porting `CreditsClient` / `ViewSeam` / CloudKit records would leak Apple types and invite a fake `POST /grant`.

## Usage (caller's view)

One activity, one snapshot, one `dispatch`. Nav3 is derived from `route`. Sheets are not routes.

```kotlin
val snapshot by vm.state.collectAsStateWithLifecycle()
ShellHost(snapshot, onIntent = vm::dispatch)
```

```kotlin
onIntent(ShellIntent.SubmitIntervalsKey)
onIntent(ShellIntent.SkipConnect)
LaunchedEffect(Unit) { onIntent(ShellIntent.LoadStarter) } // Unavailable; Start chatting still shown
onIntent(ShellIntent.StartChatting)

when (val dock = snapshot.chat.dock) {
  is ChatDock.Composer -> ComposerBar(dock, onIntent)
  is ChatDock.Confirm -> ConfirmCard(dock.pending,
    onAdd = { onIntent(ShellIntent.AddToCalendar) },
    onCancel = { onIntent(ShellIntent.CancelPending) })
}
```

```kotlin
onIntent(ShellIntent.Send) // /plan → errorLine, no transcript row
onIntent(ShellIntent.OpenSheet(ShellSheet.Credits))
// snapshot.credits.buy is CreditsBuy.Disabled("Testers cannot buy packs yet.")
```

## Shape

Two modules, no KMP, no CMP. `:coach` is Kotlin JVM (identities, records, mailbox, turn runner, gated propose, OpenRouter SSE, intervals REST, `CreditsPort`). `:app` is compileSdk 37 Compose / Material 3 / Navigation 3 (`ShellViewModel`, Messages chrome, Room, EncryptedSharedPreferences, DataStore). iOS Swift is the spec; first-week fixtures are the shared artifact. KMP would put expect/actual on `RecordLog`, `SecretStore`, and SSE while iOS stays Swift. Against KMP for v0.

`ShellSnapshot` is the only UI state. `ChatDock` is `Composer | Confirm`, so Messages cannot compile as card-plus-composer. `CreditsPort` is `catalog` / `balance` / `resolveStarter` — not `grant`/`claim`/`recover` — so live starter is `StarterGrant.Unavailable(NoPlayIntegrityWorkerRoute)` and nothing can POST `/grant`. Identities: `DeviceID` (DataStore, HLC), `CreditsAthleteId` (secret-store UUID, minted, not sent), `IntervalsAthletePath.ACCOUNT` (`"0"`). Intervals credential is an API-key value class; no OAuth case. `Coach`: `send` / `history` / `confirm` / `snapshot` / `stop`. No `leadFact`, `planCards`, phrasebook Training leftovers, or `ViewSeam`. Wire JSON parses behind ports, per boundary-discipline.

`dispatch` owns product policy: restore (completed OR last chat OR nonempty index → chat; `Appear` hydrates only then), `/plan` before any user row, `/language` wipe on refresh, empty OpenRouter key still builds `Coach`, Cancel is UI-only (later `snapshot` may resurrect `Confirm` until TTL or replace), Add is `Coach.confirm` then one intervals write. Mailboxes serialize per `ChatID`; the ViewModel is the only snapshot writer; merge at `Coach.snapshot`, per separate-before-serializing-shared-state. `ProposalPolicy.take` is nonce-idempotent.

Callers learn `state` + `dispatch`. Hidden: SSE, gating, TTL, HLC, Basic `API_KEY` to `"0"`, `floor(limit_remaining * creditsPerUsd)`. Exposed: route, dock, starter line, disabled Buy, history titles, error/confirm lines. Navigation 3 has two keys (`Onboarding`, `Chat`); onboarding steps and Credits/History are not destinations. Connect may show wellness; chat has no Fitness strip.

`PortableCredits` is `catalog` and `balance` only. Starter mint is `AbsentStarterMint` (no HTTP). Play Integrity is a new client later, never `grant` on the credits port. `plan_save` is not a gated write. Records keep Durable vs DeviceLocal. `PhoneSession` keeps `Coach` uncallable until `complete()`. `FillSlash` only accepts `SlashCommand.visible`. `RecordLog.commitTurn` writes user and assistant together.

## Synthesis decision

Arena N=4 with one dropout. Candidate 2 (`gpt-5.6-sol-xhigh`) did not run (Other Models usage limit). Candidates 1 (grok), 3 (fable), and 4 (opus) converged on Kotlin-only `:coach` + `:app`, XOR confirm dock, typed grant absence, two-module host, no KMP.

Base is candidate-1 (grok). Cross-judge scored it 28 / 27 / 26 over opus / fable. It is the only sketch that keeps `plan_save` out of `GatedToolInput` and Durable vs DeviceLocal on `RecordLog`, and it waits for starter to resolve before Start chatting.

Grafted from opus: two-key Nav3, `PortableCredits` without `resolveStarter`, `AbsentStarterMint`, `VisibleSlash`, private `PhoneSession`. Grafted from fable: `commitTurn`, Play Integrity as a new type never `grant` on credits, `CreditsBuy` with no Enabled case.

Rejected: KMP v0, screen-scoped ViewModels, throwing Apple `CreditsClient`, Credits/History as nav destinations, `PlanSave` as a gated tool, Android `Context` inside `:coach`, Start chatting before starter resolves.

## Tradeoffs accepted

- We accept a Kotlin port of the coach loop, not KMP, in exchange for shipping without three expect/actual seams and without an iOS rewrite.
- We accept minting `CreditsAthleteId` and never sending it, in exchange for a stable worker UUID later — not a collapsed `deviceId`.
- We accept `Durable` vs `DeviceLocal` Room rows with no replica sync, in exchange for Cancel not clearing the stored proposal.
- We accept starter copy iOS does not have, in exchange for typed absence instead of a pretend mint.
- We accept English chrome constants, in exchange for not turning phrasebook leftovers into Settings.

## Alternatives considered

- **KMP `commonMain` coach.** Looks deep; hard decisions leak as expect/actual. Lost for v0.
- **`ShellModel` var bag + `CreditsClient` grant/claim that throw.** Matches iOS reading order; Apple methods stay callable; Compose can show composer and confirm together. Lost.
- **Nav3 destinations for Credits and History.** Larger graph than the product (sheets). Lost.
- **Chat HTTP worker.** Forbidden; wrong boundary for the on-device loop.

## Open questions and risks

- Is Unavailable starter copy required, or a silent Start chatting with no extra line?
- When Play Integrity exists, does `resolveStarter()` gain a new implementation only — never DeviceCheck parameters?
- System back on chat: finish the activity, or no-op?
- Paste iOS `chatNoticeResponseFailure` English now, or leave a constant that can drift?

## Next implementation step

Encode the identity newtypes, `ChatDock`, `StarterGrant`, and `ShellSnapshot`, then `ShellViewModel` restore, skip-connect, `/plan`, and Cancel-without-store-clear against in-memory fakes — before OkHttp or Compose.
