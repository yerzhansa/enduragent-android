# Android coach shell — type sketch

Matches `rationale.md` usage: `:app` collects `ShellViewModel.state` and calls `dispatch`. Compose never talks to `Coach` or HTTP.

Bodies are `throw NotImplementedError()` or `TODO("pseudocode")`. Wire, Apple, StoreKit, DeviceCheck, CloudKit types do not appear on these public signatures.

```
enduragent-android/
  settings.gradle.kts          include(":coach", ":app")
  gradle/libs.versions.toml    AGP 9, Compose BOM 2026.08, compileSdk 37, Kotlin 2.2+
  coach/                       kotlin("jvm") 21
    src/main/kotlin/icu/enduragent/coach/
  app/                         com.android.application, compileSdk 37, minSdk 29
    src/main/kotlin/icu/enduragent/android/
```

`:coach` owns identities, records, turn loop, intervals, portable credits. `:app` owns Compose Messages chrome, Navigation 3, ViewModel, Room, EncryptedSharedPreferences, DataStore. No `commonMain`. No Compose Multiplatform.

Call chain target: screen → `dispatch` → `Coach`/`CreditsPort`/`IntervalsClient`. Not four facades.

---

## Module map

| Module | Owns | Deliberately does not own |
|---|---|---|
| `:coach` | `DeviceID`, `CreditsAthleteId`, `IntervalsAthletePath`, `ChatID`, `Coach`, mailbox, `TurnRunner`, `ProposalPolicy`, `RecordLog`, `ModelTransport`, `IntervalsClient`, `CreditsPort` | Compose, Nav3, Room, Keystore, Play Integrity, worker grant/claim |
| `:app` | `MainActivity`, `ShellViewModel`, `ShellSnapshot` chrome, Nav3 keys, sheets, `RoomRecordLog`, `AndroidSecretStore`, `SessionStore` | OpenRouter wire parsing, tool gating, intervals JSON, Apple APIs |

`:app` depends on `:coach`. `:coach` depends on coroutines, OkHttp, kotlinx.serialization. Not on Android.

---

## `:coach` — identities (never collapsed)

```kotlin
package icu.enduragent.coach

@JvmInline
value class DeviceID(val raw: String) {
  companion object {
    fun allocate(): DeviceID = DeviceID(java.util.UUID.randomUUID().toString())
  }
}

/** Worker `athleteId`. Client-generated. Not DeviceID. Not intervals `"0"`. Unused on the wire until a Play Integrity grant route exists. */
@JvmInline
value class CreditsAthleteId(val uuid: java.util.UUID) {
  fun lowercased(): String = uuid.toString().lowercase()
  companion object {
    fun allocate(): CreditsAthleteId = CreditsAthleteId(java.util.UUID.randomUUID())
    fun parse(raw: String): CreditsAthleteId? = TODO("pseudocode: UUID.fromString, null on junk")
  }
}

@JvmInline
value class IntervalsAthletePath private constructor(val raw: String) {
  companion object {
    /** Authenticated intervals account path. Always `"0"`. */
    val ACCOUNT: IntervalsAthletePath = IntervalsAthletePath("0")
  }
}

data class PhoneIdentities(
  val recordDeviceId: DeviceID,
  val creditsAthleteId: CreditsAthleteId,
  val intervalsAthletePath: IntervalsAthletePath,
)

@JvmInline
value class ChatID private constructor(val raw: String) {
  companion object {
    val MAIN: ChatID = ChatID("main")

    /** First chat and New chat: fresh UUID, never MAIN. */
    fun allocate(): ChatID = ChatID(java.util.UUID.randomUUID().toString().lowercase())

    /** Rejects empty, `"desktop"`, and `plan:` prefix. */
    fun parse(raw: String): ChatID? {
      if (raw.isEmpty() || raw == "desktop" || raw.startsWith("plan:")) return null
      return ChatID(raw)
    }
  }
}

@JvmInline
value class Nonce(val raw: java.util.UUID) {
  companion object {
    fun allocate(): Nonce = Nonce(java.util.UUID.randomUUID())
  }
}

@JvmInline
value class CivilDate private constructor(val raw: String) : Comparable<CivilDate> {
  override fun compareTo(other: CivilDate): Int = raw.compareTo(other.raw)
  fun adding(days: Int): CivilDate = throw NotImplementedError()
  companion object {
    fun parse(raw: String): CivilDate? = TODO("pseudocode: POSIX yyyy-MM-dd, non-lenient")
  }
}

@JvmInline
value class ULID private constructor(val raw: String) {
  companion object {
    fun parse(raw: String): ULID? = throw NotImplementedError()
    fun generate(at: java.time.Instant): ULID = throw NotImplementedError()
  }
}

data class HybridLogicalClock(val wall: java.time.Instant, val count: Int, val deviceId: DeviceID) : Comparable<HybridLogicalClock> {
  override fun compareTo(other: HybridLogicalClock): Int = throw NotImplementedError()
  companion object {
    fun tick(now: java.time.Instant, deviceId: DeviceID, last: HybridLogicalClock?): HybridLogicalClock =
      throw NotImplementedError()
  }
}

interface Clock {
  fun now(): java.time.Instant
  fun zone(): java.time.ZoneId
}

class SystemClock : Clock {
  override fun now(): java.time.Instant = throw NotImplementedError()
  override fun zone(): java.time.ZoneId = throw NotImplementedError()
}

object CivilDates {
  fun today(clock: Clock): CivilDate = throw NotImplementedError()
}
```

---

## `:coach` — secrets and credentials (no iCloud, no OAuth case)

```kotlin
package icu.enduragent.coach

@JvmInline
value class OpenRouterKey(val secret: String) {
  override fun toString(): String = "OpenRouterKey(redacted)"
}

@JvmInline
value class IntervalsApiKey(val secret: String) {
  override fun toString(): String = "IntervalsApiKey(redacted)"
}

interface SecretStore {
  fun creditsAthleteId(): CreditsAthleteId
  fun openRouterKey(): OpenRouterKey?
  fun storeOpenRouterKey(key: OpenRouterKey)
  fun intervalsApiKey(): IntervalsApiKey?
  fun storeIntervalsApiKey(key: IntervalsApiKey)
}

class MemorySecretStore : SecretStore {
  override fun creditsAthleteId(): CreditsAthleteId = throw NotImplementedError()
  override fun openRouterKey(): OpenRouterKey? = throw NotImplementedError()
  override fun storeOpenRouterKey(key: OpenRouterKey): Unit = throw NotImplementedError()
  override fun intervalsApiKey(): IntervalsApiKey? = throw NotImplementedError()
  override fun storeIntervalsApiKey(key: IntervalsApiKey): Unit = throw NotImplementedError()
}
```

---

## `:coach` — credits port (Apple routes are not on this type)

```kotlin
package icu.enduragent.coach

@JvmInline
value class Credits(val units: Int) : Comparable<Credits> {
  override fun compareTo(other: Credits): Int = units.compareTo(other.units)
}

@JvmInline
value class CreditScale(val creditsPerUsd: Int)

data class CreditPack(val id: String, val credits: Credits)

data class PackCatalog(
  val purchasesEnabled: Boolean,
  val scale: CreditScale,
  val packs: List<CreditPack>,
)

@JvmInline
value class CreditBalance(val credits: Credits)

enum class GrantAbsence { NoPlayIntegrityWorkerRoute }

sealed interface StarterGrant {
  data object Checking : StarterGrant
  data class Line(val text: String, val credits: Credits?) : StarterGrant
  data class Unavailable(
    val reason: GrantAbsence,
    val athleteLine: String = "Starter credits are not available on this device yet.",
  ) : StarterGrant
}

sealed class CreditsFailure(message: String) : RuntimeException(message) {
  data object NoAthleteKey : CreditsFailure("noAthleteKey")
  data object Unavailable : CreditsFailure("unavailable")
  data class UnexpectedResponse(val status: Int) : CreditsFailure("unexpected $status")
}

/**
 * Portable credits. There is no grant(deviceCheck), claim(jws), recover(jws), or resolveStarter.
 * Catalog GET /catalog. Balance GET openrouter /key. Play Integrity is a new type later, never grant() here.
 */
interface CreditsPort {
  suspend fun catalog(): PackCatalog
  suspend fun balance(scale: CreditScale): CreditBalance
}

class LiveCreditsPort(
  private val secrets: SecretStore,
  private val workerBase: java.net.URI,
  private val openRouterBase: java.net.URI = java.net.URI("https://openrouter.ai/api/v1"),
  private val http: okhttp3.OkHttpClient,
) : CreditsPort {
  override suspend fun catalog(): PackCatalog = TODO("pseudocode: GET worker /catalog → PackCatalog; never re-export CatalogWire")
  override suspend fun balance(scale: CreditScale): CreditBalance =
    TODO("pseudocode: Bearer openRouterKey; floor(limit_remaining * scale.creditsPerUsd); throw NoAthleteKey if missing")
}

class FixtureCreditsPort(
  private val catalog: PackCatalog = PackCatalog(false, CreditScale(100), emptyList()),
  private val held: CreditBalance = CreditBalance(Credits(200)),
) : CreditsPort {
  override suspend fun catalog(): PackCatalog = catalog
  override suspend fun balance(scale: CreditScale): CreditBalance = held
}

interface StarterMint {
  suspend fun resolve(): StarterGrant
}

/** v0 live mint. Does not HTTP. Does not call POST /grant. */
class AbsentStarterMint : StarterMint {
  override suspend fun resolve(): StarterGrant =
    StarterGrant.Unavailable(GrantAbsence.NoPlayIntegrityWorkerRoute)
}

class FixtureStarterMint(
  private val grant: StarterGrant = StarterGrant.Line("200 credits", Credits(200)),
) : StarterMint {
  override suspend fun resolve(): StarterGrant = grant
}
```

Worker base (TestFlight): `https://enduragent-credits-testflight.yerzhan-st.workers.dev`. Default model: `deepseek/deepseek-v4.1-flash-20260910`. No `Referer` / `X-OpenRouter-Title`.

---

## `:coach` — chat domain and coach events

```kotlin
package icu.enduragent.coach

enum class Role { User, Assistant }

data class ChatMessage(val role: Role, val text: String, val civilDate: CivilDate?)

enum class SlashCommand(val token: String) {
  Review("/review"),
  Status("/status"),
  Workout("/workout"),
  Plan("/plan"),
  Language("/language");

  val startsModelTurn: Boolean
    get() = this == Review || this == Status || this == Workout

  companion object {
    val all: List<SlashCommand> = entries
    val visible: List<SlashCommand> = entries.filter { it != Plan }
  }
}

object SlashRouting {
  fun parse(text: String): SlashCommand? = TODO("pseudocode: first whitespace token → SlashCommand")
}

data class PendingProposal(
  val chatId: ChatID,
  val nonce: Nonce,
  val summary: String,
  val description: String,
  val expiresAt: java.time.Instant,
)

sealed interface CoachEvent {
  data class TextDelta(val delta: String) : CoachEvent
  data class ToolStarted(val name: String, val callId: String) : CoachEvent
  data class ToolFinished(val name: String, val callId: String) : CoachEvent
  data class ProposalPending(val pending: PendingProposal) : CoachEvent
  data object LanguagePicker : CoachEvent
  data object Finished : CoachEvent
  data class Failed(val message: String) : CoachEvent
  data class Interrupted(val text: String) : CoachEvent
}

sealed interface TurnPhase {
  data object Idle : TurnPhase
  data object Streaming : TurnPhase
  data object AwaitingConfirmation : TurnPhase
  data class Failed(val message: String) : TurnPhase
}

/** Coach-facing read model. No leadFact, no planCards. Host maps this into ChatDock. */
data class CoachSnapshot(
  val transcript: List<ChatMessage>,
  val streamingText: String,
  val commands: List<SlashCommand>,
  val pendingWrite: PendingProposal?,
  val phase: TurnPhase,
) {
  companion object {
    val Empty: CoachSnapshot = CoachSnapshot(emptyList(), "", SlashCommand.all, null, TurnPhase.Idle)
  }
}

sealed interface ConfirmOutcome {
  data class Executed(val summary: String) : ConfirmOutcome
  data class Refused(val message: String) : ConfirmOutcome
  data class Failed(val message: String) : ConfirmOutcome
  data object Expired : ConfirmOutcome
  data object Mismatch : ConfirmOutcome
  data object None : ConfirmOutcome
}

data class LanguagePreference(val ui: String, val coachReply: String?)
```

---

## `:coach` — records

```kotlin
package icu.enduragent.coach

enum class RecordLocality { Durable, DeviceLocal }

enum class RecordKind(val locality: RecordLocality) {
  UserMessage(RecordLocality.Durable),
  AssistantMessage(RecordLocality.Durable),
  WindowStart(RecordLocality.Durable),
  PendingProposal(RecordLocality.DeviceLocal),
  ProposalCleared(RecordLocality.DeviceLocal),
  CompactionSummary(RecordLocality.Durable),
  MemorySection(RecordLocality.Durable),
  CoachReplyLanguage(RecordLocality.Durable);
  // Planning/mirror kinds exist on iOS and stay unimplemented here; do not surface as product.
}

data class RecordQuery(
  val kinds: Set<RecordKind>,
  val chatId: ChatID? = null,
  val from: CivilDate? = null,
  val to: CivilDate? = null,
  val deviceLocalOnly: Boolean = false,
)

sealed interface RecordBody {
  data class UserMessage(val athleteText: String) : RecordBody
  data class AssistantMessage(val text: String) : RecordBody
  data class WindowStart(val firstIncludedUlid: ULID) : RecordBody
  data class PendingProposal(val body: ProposalBody) : RecordBody
  data class ProposalCleared(val chatId: ChatID, val nonce: Nonce, val reason: ClearedReason) : RecordBody
}

enum class ClearedReason { Replaced, Executed }

data class AthleteRecord(
  val ulid: ULID,
  val deviceId: DeviceID,
  val hlc: HybridLogicalClock,
  val civilDate: CivilDate,
  val body: RecordBody,
) {
  val locality: RecordLocality
    get() = when (body) {
      is RecordBody.PendingProposal, is RecordBody.ProposalCleared -> RecordLocality.DeviceLocal
      else -> RecordLocality.Durable
    }
}

interface RecordLog {
  val deviceId: DeviceID
  suspend fun append(record: AthleteRecord)
  suspend fun fetch(query: RecordQuery): List<AthleteRecord>
}

class InMemoryRecordLog(override val deviceId: DeviceID = DeviceID.allocate()) : RecordLog {
  override suspend fun append(record: AthleteRecord): Unit =
    TODO("pseudocode: reject DeviceLocal rows whose deviceId != log.deviceId")
  override suspend fun fetch(query: RecordQuery): List<AthleteRecord> = throw NotImplementedError()
}

data class ForeignDeviceLocalRecord(val recordDeviceId: DeviceID, val logDeviceId: DeviceID) : RuntimeException()
data class MixedRecordLocalityQuery(val kinds: Set<RecordKind>) : RuntimeException()
```

---

## `:coach` — intervals (direct; worker does not proxy)

```kotlin
package icu.enduragent.coach

data class AthleteProfile(val id: String, val name: String, val ftp: Int?)

data class WellnessDay(
  val date: CivilDate,
  val fitness: Double?,
  val fatigue: Double?,
  val form: Double?,
)

@JvmInline value class EventID(val raw: Int)

data class ChatExternalID(val date: CivilDate, val slug: String) {
  val raw: String get() = "cycling-coach:${date.raw}:$slug"
  companion object {
    fun slugify(name: String): String = throw NotImplementedError()
  }
}

data class ChatCalendarCreate(
  val date: CivilDate,
  val name: String,
  val description: String,
  val type: CalendarEventType,
  val externalId: ChatExternalID,
  val tags: List<String>,
)

enum class CalendarEventType(val wire: String) { Ride("Ride"), WeightTraining("WeightTraining") }

data class CalendarEvent(
  val id: EventID,
  val startDateLocal: String,
  val name: String,
  val category: String,
  val externalId: String?,
  val tags: List<String>,
  val coachCreated: Boolean,
)

data class IntervalsError(val code: String, val details: String, val status: Int? = null) : RuntimeException(details)

sealed interface JsonValue {
  data object Null : JsonValue
  data class Bool(val value: Boolean) : JsonValue
  data class Number(val value: Double) : JsonValue
  data class Str(val value: String) : JsonValue
  data class Arr(val items: List<JsonValue>) : JsonValue
  data class Obj(val fields: Map<String, JsonValue>) : JsonValue
}

interface IntervalsClient {
  suspend fun fetchAthlete(): AthleteProfile
  suspend fun fetchWellness(oldest: CivilDate, newest: CivilDate): List<WellnessDay>
  suspend fun fetchActivities(oldest: CivilDate, newest: CivilDate): JsonValue
  suspend fun fetchActivity(id: String): JsonValue
  suspend fun fetchStreams(id: String): JsonValue
  suspend fun listEvents(oldest: CivilDate, newest: CivilDate): List<CalendarEvent>
  suspend fun createChatEvent(draft: ChatCalendarCreate): CalendarEvent
  suspend fun updateEvent(id: EventID, name: String?, description: String?, date: CivilDate?): CalendarEvent
  suspend fun deleteEvent(id: EventID)
}

object IntervalsPolicy {
  const val ATHLETE_PATH: String = "0"
  val BASE: java.net.URI = java.net.URI("https://intervals.icu/api/v1")
  const val COACH_TAG: String = "cycling-coach"
  fun chatCreateQuery(): String = "upsertOnUid=false"
}

class IntervalsRestClient(
  private val credential: IntervalsApiKey,
  private val clock: Clock,
  private val http: okhttp3.OkHttpClient,
) : IntervalsClient {
  override suspend fun fetchAthlete(): AthleteProfile =
    TODO("pseudocode: GET /athlete/0 Basic API_KEY:{key}; parse to AthleteProfile; path is IntervalsAthletePath.ACCOUNT")
  override suspend fun fetchWellness(oldest: CivilDate, newest: CivilDate): List<WellnessDay> = throw NotImplementedError()
  override suspend fun fetchActivities(oldest: CivilDate, newest: CivilDate): JsonValue = throw NotImplementedError()
  override suspend fun fetchActivity(id: String): JsonValue = throw NotImplementedError()
  override suspend fun fetchStreams(id: String): JsonValue = throw NotImplementedError()
  override suspend fun listEvents(oldest: CivilDate, newest: CivilDate): List<CalendarEvent> = throw NotImplementedError()
  override suspend fun createChatEvent(draft: ChatCalendarCreate): CalendarEvent =
    TODO("pseudocode: POST /athlete/0/events?upsertOnUid=false tags cycling-coach external_id cycling-coach:{date}:{slug}")
  override suspend fun updateEvent(id: EventID, name: String?, description: String?, date: CivilDate?): CalendarEvent =
    throw NotImplementedError()
  override suspend fun deleteEvent(id: EventID): Unit = throw NotImplementedError()
}

class UnconnectedIntervalsClient : IntervalsClient {
  private fun n(): Nothing = throw IntervalsError("not_connected", "not_connected")
  override suspend fun fetchAthlete(): AthleteProfile = n()
  override suspend fun fetchWellness(oldest: CivilDate, newest: CivilDate): List<WellnessDay> = n()
  override suspend fun fetchActivities(oldest: CivilDate, newest: CivilDate): JsonValue = n()
  override suspend fun fetchActivity(id: String): JsonValue = n()
  override suspend fun fetchStreams(id: String): JsonValue = n()
  override suspend fun listEvents(oldest: CivilDate, newest: CivilDate): List<CalendarEvent> = n()
  override suspend fun createChatEvent(draft: ChatCalendarCreate): CalendarEvent = n()
  override suspend fun updateEvent(id: EventID, name: String?, description: String?, date: CivilDate?): CalendarEvent = n()
  override suspend fun deleteEvent(id: EventID): Unit = n()
}

class FakeIntervalsClient(
  private val athleteName: String,
  private val ftp: Int,
) : IntervalsClient {
  override suspend fun fetchAthlete(): AthleteProfile = throw NotImplementedError()
  override suspend fun fetchWellness(oldest: CivilDate, newest: CivilDate): List<WellnessDay> = throw NotImplementedError()
  override suspend fun fetchActivities(oldest: CivilDate, newest: CivilDate): JsonValue = JsonValue.Arr(emptyList())
  override suspend fun fetchActivity(id: String): JsonValue = JsonValue.Obj(emptyMap())
  override suspend fun fetchStreams(id: String): JsonValue = JsonValue.Obj(emptyMap())
  override suspend fun listEvents(oldest: CivilDate, newest: CivilDate): List<CalendarEvent> = emptyList()
  override suspend fun createChatEvent(draft: ChatCalendarCreate): CalendarEvent = throw NotImplementedError()
  override suspend fun updateEvent(id: EventID, name: String?, description: String?, date: CivilDate?): CalendarEvent =
    throw NotImplementedError()
  override suspend fun deleteEvent(id: EventID): Unit = throw NotImplementedError()
}
```

---

## `:coach` — transport (OpenRouter JSON stays inside the impl)

```kotlin
package icu.enduragent.coach

/** Domain prompt. OpenRouter wire messages are built inside OpenRouterTransport, not here. */
data class TurnPrompt(
  val messages: List<ChatMessage>,
  val systemPrefix: String,
  val gatedCalendarTools: Boolean,
  val deadline: kotlin.time.Duration,
)

sealed interface TransportEvent {
  data class TextDelta(val delta: String) : TransportEvent
  data class ToolCall(val id: String, val name: String, val arguments: String) : TransportEvent
  data object Heartbeat : TransportEvent
  data class Finished(val reason: String) : TransportEvent
}

interface ModelTransport {
  fun stream(prompt: TurnPrompt): kotlinx.coroutines.flow.Flow<TransportEvent>
}

class OpenRouterTransport(
  private val apiKey: OpenRouterKey,
  private val model: String = OpenRouterTransport.DEFAULT_MODEL,
  private val http: okhttp3.OkHttpClient,
) : ModelTransport {
  override fun stream(prompt: TurnPrompt): kotlinx.coroutines.flow.Flow<TransportEvent> =
    TODO("pseudocode: map TurnPrompt → OpenRouter SSE privately; POST /api/v1/chat/completions; Bearer; no Referer")

  companion object {
    const val DEFAULT_MODEL: String = "deepseek/deepseek-v4.1-flash-20260910"
  }
}

class FakeModelTransport : ModelTransport {
  var script: List<TransportEvent> = emptyList()
  override fun stream(prompt: TurnPrompt): kotlinx.coroutines.flow.Flow<TransportEvent> =
    throw NotImplementedError()
}

object AthleteFacingErrors {
  const val CHAT_FAILURE: String = "CHAT_PROVIDER_PHRASE" // replace with iOS phrasebook English at fill-in
  fun fromProvider(message: String): String = TODO("pseudocode: timeouts, OpenRouterHTTPError, ProviderAuthError → CHAT_FAILURE")
}
```

Host and Compose never import `TurnPrompt`. `ServicesBuilder` constructs `OpenRouterTransport`; only `TurnRunner` calls `stream`.

---

## `:coach` — proposal policy and coach

```kotlin
package icu.enduragent.coach

data class ProposalBody(
  val chatId: ChatID,
  val nonce: Nonce,
  val tool: String,
  val toolInput: GatedToolInput,
  val summary: String,
  val description: String,
  val expiresAt: java.time.Instant,
)

sealed interface GatedToolInput {
  data class CreateWorkout(val date: CivilDate, val name: String, val description: String, val draft: ChatCalendarCreate) : GatedToolInput
  data class CreateStrengthWorkout(val date: CivilDate, val name: String, val description: String, val draft: ChatCalendarCreate) : GatedToolInput
  data class DeleteWorkout(val eventId: EventID) : GatedToolInput
  data class UpdateWorkout(val eventId: EventID, val date: CivilDate?, val name: String?, val description: String?) : GatedToolInput
}

sealed interface ProposalLookup {
  data class Found(val body: ProposalBody) : ProposalLookup
  data object Expired : ProposalLookup
  data object Mismatch : ProposalLookup
  data object None : ProposalLookup
}

object ProposalPolicy {
  val ttl: kotlin.time.Duration = kotlin.time.Duration.parse("10m")

  suspend fun propose(
    chatId: ChatID,
    tool: String,
    input: GatedToolInput,
    summary: String,
    description: String,
    now: java.time.Instant,
    store: RecordLog,
    clock: Clock,
  ): PendingProposal =
    TODO("pseudocode: if live pending, append proposalCleared(replaced); append pendingProposal TTL 10m; return PendingProposal")

  suspend fun take(
    chatId: ChatID,
    nonce: Nonce,
    store: RecordLog,
    clock: Clock,
    run: suspend (GatedToolInput) -> Unit,
  ): ProposalLookup =
    TODO("pseudocode: nonce match + not expired → cleared(executed) then run; expired uncleared → Expired; else None/Mismatch")
}

internal class ChatMailbox(
  val chatId: ChatID,
  private val runner: TurnRunner,
  private val store: RecordLog,
  private val clock: Clock,
  private val transport: ModelTransport,
) {
  private val gate = kotlinx.coroutines.sync.Mutex()
  @Volatile var busy: Boolean = false
    private set

  fun send(text: String, language: LanguagePreference): kotlinx.coroutines.flow.Flow<CoachEvent> =
    TODO("pseudocode: serialize with mutex per chat; busy=true during turn; cancel stops current")

  fun stop() {
    throw NotImplementedError()
  }
}

internal class TurnRunner(
  private val transport: ModelTransport,
  private val intervals: IntervalsClient,
  private val store: RecordLog,
  private val clock: Clock,
  private val tools: ToolRuntime,
) {
  suspend fun run(
    text: String,
    chatId: ChatID,
    language: LanguagePreference,
    emit: suspend (CoachEvent) -> Unit,
  ): Unit = TODO("pseudocode: gated cycling prefix; stream OpenRouter; gated calendar tools propose only; user+assistant records together at end; plan_save → not_implemented no propose; /language → LanguagePicker then Finished, write nothing")
}

internal class ToolRuntime(
  private val intervals: IntervalsClient,
  private val store: RecordLog,
  private val clock: Clock,
) {
  suspend fun rebuildConfirmed(input: GatedToolInput): Unit =
    TODO("pseudocode: create/update/delete via IntervalsClient; writes only here")
}

class Coach(
  private val transport: ModelTransport,
  private val intervals: IntervalsClient,
  private val store: RecordLog,
  private val clock: Clock,
  private val language: LanguagePreference,
) {
  private val mailboxes = mutableMapOf<ChatID, ChatMailbox>()

  fun send(text: String, chatId: ChatID): kotlinx.coroutines.flow.Flow<CoachEvent> = throw NotImplementedError()

  suspend fun history(chatId: ChatID): List<ChatMessage> =
    TODO("pseudocode: fetch user/assistant/windowStart; HLC order; windowStart trims")

  suspend fun confirm(chatId: ChatID, nonce: Nonce): ConfirmOutcome =
    TODO("pseudocode: ProposalPolicy.take → Executed/Expired/Mismatch/None; IntervalsError → Refused")

  suspend fun snapshot(chatId: ChatID): CoachSnapshot =
    TODO("pseudocode: history + pending; phase streaming if mailbox busy else awaitingConfirmation if pending else idle; streamingText empty")

  suspend fun stop(chatId: ChatID): Unit = throw NotImplementedError()

  companion object {
    fun cycling(
      transport: ModelTransport,
      intervals: IntervalsClient,
      store: RecordLog,
      clock: Clock,
      language: LanguagePreference,
    ): Coach = Coach(transport, intervals, store, clock, language)
  }
}
```

`plan_save` is not a `GatedToolInput`. The runner returns `not_implemented` without proposing.

---

## `:app` — product snapshot (usage spec)

```kotlin
package icu.enduragent.android

import icu.enduragent.coach.*

sealed interface ShellRoute {
  data object Notice : ShellRoute
  data object Connect : ShellRoute
  data object Starter : ShellRoute
  data object Chat : ShellRoute
}

sealed interface ShellSheet {
  data object Credits : ShellSheet
  data object History : ShellSheet
}

sealed interface ChatDock {
  data class Composer(val draft: String, val slashListVisible: Boolean) : ChatDock
  data class Confirm(val pending: PendingProposal) : ChatDock
}

data class ConnectSnapshot(
  val keyField: String,
  val error: String?,
  val accepted: Boolean,
  val athlete: AthleteProfile?,
  val todayWellness: WellnessDay?,
)

data class StarterSnapshot(
  val grant: StarterGrant,
  val resolved: Boolean,
)

sealed interface CreditsBuy {
  data class Disabled(val reason: String) : CreditsBuy
}

data class CreditsSnapshot(
  val balance: Credits?,
  val catalog: PackCatalog?,
  val buy: CreditsBuy,
)

data class ChatSummary(
  val id: ChatID,
  val title: String,
  val civilDate: CivilDate,
)

data class ChatSnapshot(
  val chatId: ChatID,
  val transcript: List<ChatMessage>,
  val streamingText: String,
  val dock: ChatDock,
  val greetingFirstName: String?,
  val confirmLine: String?,
  val slashSuggestions: List<SlashCommand>,
  val isWaitingForCoach: Boolean,
  val phase: TurnPhase,
)

data class ShellSnapshot(
  val route: ShellRoute,
  val sheet: ShellSheet?,
  val connect: ConnectSnapshot,
  val starter: StarterSnapshot,
  val chat: ChatSnapshot,
  val credits: CreditsSnapshot,
  val history: List<ChatSummary>,
  val errorLine: String?,
) {
  /** Navigation 3 projector. Two keys only. Onboarding steps are not back-stack entries. */
  fun navKeys(): List<NavKey> = when (route) {
    ShellRoute.Notice, ShellRoute.Connect, ShellRoute.Starter -> listOf(OnboardingKey)
    ShellRoute.Chat -> listOf(ChatKey)
  }

  companion object {
    fun initial(chatId: ChatID = ChatID.MAIN): ShellSnapshot = ShellSnapshot(
      route = ShellRoute.Notice,
      sheet = null,
      connect = ConnectSnapshot("", null, false, null, null),
      starter = StarterSnapshot(StarterGrant.Checking, resolved = false),
      chat = ChatSnapshot(
        chatId = chatId,
        transcript = emptyList(),
        streamingText = "",
        dock = ChatDock.Composer("", false),
        greetingFirstName = null,
        confirmLine = null,
        slashSuggestions = SlashCommand.visible,
        isWaitingForCoach = false,
        phase = TurnPhase.Idle,
      ),
      credits = CreditsSnapshot(null, null, CreditsBuy.Disabled(Chrome.TESTERS_CANNOT_BUY)),
      history = emptyList(),
      errorLine = null,
    )
  }
}

object Chrome {
  const val CONTINUE: String = "Continue"
  const val SKIP_FOR_NOW: String = "Skip for now"
  const val START_CHATTING: String = "Start chatting"
  const val MENU: String = "Menu"
  const val BUY: String = "Buy"
  const val ADD_TO_CALENDAR: String = "Add to calendar"
  const val CANCEL: String = "Cancel"
  const val PLANS_NEXT_TESTFLIGHT: String = "Plans arrive in the next TestFlight."
  const val CONNECT_REJECTED: String = "intervals.icu did not accept that key"
  const val TESTERS_CANNOT_BUY: String = "Testers cannot buy packs yet."
  const val NEW_CHAT: String = "New chat"
  const val HELLO: String = "Hello."
  fun hello(first: String?): String = if (first.isNullOrEmpty()) HELLO else "Hello, $first."
  fun done(summary: String): String = "Done — $summary."
  const val PROPOSAL_EXPIRED: String = "That proposal expired — ask me again and I'll re-propose."
}

sealed interface ShellIntent {
  data object ContinueNotice : ShellIntent
  data class EditConnectKey(val key: String) : ShellIntent
  data object SubmitIntervalsKey : ShellIntent
  data object ContinueConnect : ShellIntent
  data object SkipConnect : ShellIntent
  data object LoadStarter : ShellIntent
  data object StartChatting : ShellIntent
  data object Appear : ShellIntent
  data class EditComposer(val draft: String) : ShellIntent
  data class FillSlash(val command: SlashCommand) : ShellIntent
  data object Send : ShellIntent
  data object AddToCalendar : ShellIntent
  data object CancelPending : ShellIntent
  data object NewChat : ShellIntent
  data class OpenChat(val id: ChatID) : ShellIntent
  data class OpenSheet(val sheet: ShellSheet) : ShellIntent
  data object DismissSheet : ShellIntent
  data object LoadCredits : ShellIntent
  data object Back : ShellIntent
}
```

`CreditsBuy` has no `Enabled` case in v0. Pack display prices from StoreKit do not exist.

---

## `:app` — Navigation 3 keys (derived, not owned)

```kotlin
package icu.enduragent.android

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object OnboardingKey : NavKey
@Serializable data object ChatKey : NavKey
```

---

## `:app` — session, chat index, services

```kotlin
package icu.enduragent.android

import icu.enduragent.coach.*

interface SessionStore {
  fun onboardingCompleted(): Boolean
  fun lastChatId(): ChatID?
  fun deviceId(): DeviceID
  fun markOnboardingCompleted(chatId: ChatID)
}

data class ChatIndexEntry(val id: String, val created: String)

class ChatIndex(private val isFixture: Boolean, private val persist: (List<ChatIndexEntry>) -> Unit) {
  fun all(): List<ChatIndexEntry> = throw NotImplementedError()
  fun add(id: ChatID, created: CivilDate): Unit =
    TODO("pseudocode: insert-at-0 if unseen; skip persist when fixture")
}

data class AppServices(
  val coach: Coach,
  val intervals: IntervalsClient,
  val credits: CreditsPort,
  val secrets: SecretStore,
  val clock: Clock,
  val isFixture: Boolean,
  internal val fixtureTransport: FakeModelTransport?,
)

class ServicesBuilder(
  val secrets: SecretStore,
  val credits: CreditsPort,
  val starterMint: StarterMint,
  val clock: Clock,
  val isFixture: Boolean,
  private val http: okhttp3.OkHttpClient,
  private val openRouterModel: String = OpenRouterTransport.DEFAULT_MODEL,
  private val store: RecordLog,
  private val identities: PhoneIdentities,
) {
  private var intervals: IntervalsClient = UnconnectedIntervalsClient()
  private var services: AppServices? = null

  suspend fun connectIntervals(apiKey: String): ConnectOutcome {
    TODO("pseudocode: empty → EmptyKey; REST GET athlete/0 + wellness; store key; swap intervals; Accepted or Rejected")
  }

  fun skipIntervals() {
    TODO("pseudocode: intervals = UnconnectedIntervalsClient(); do not store a credential")
  }

  fun completedServices(): AppServices {
    TODO(
      """
      pseudocode: if services != null return it
      key = secrets.openRouterKey() ?: OpenRouterKey("")
      transport = OpenRouterTransport(key, openRouterModel, http) or fixture
      intervals = secrets.intervalsApiKey()?.let { IntervalsRestClient(it, clock, http) } ?: UnconnectedIntervalsClient()
      coach = Coach.cycling(transport, intervals, store, clock, LanguagePreference("en", null))
      """.trimIndent()
    )
  }
}

sealed interface ConnectOutcome {
  data class Accepted(val athlete: AthleteProfile, val wellness: WellnessDay?) : ConnectOutcome
  data object EmptyKey : ConnectOutcome
  data object Rejected : ConnectOutcome
}

class AndroidSecretStore(
  private val prefs: android.content.SharedPreferences,
) : SecretStore {
  override fun creditsAthleteId(): CreditsAthleteId =
    TODO("pseudocode: read or allocate UUID; never use DeviceID")
  override fun openRouterKey(): OpenRouterKey? = throw NotImplementedError()
  override fun storeOpenRouterKey(key: OpenRouterKey): Unit = throw NotImplementedError()
  override fun intervalsApiKey(): IntervalsApiKey? = throw NotImplementedError()
  override fun storeIntervalsApiKey(key: IntervalsApiKey): Unit = throw NotImplementedError()
}

class DataStoreSessionStore(
  private val dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>,
) : SessionStore {
  override fun onboardingCompleted(): Boolean = throw NotImplementedError()
  override fun lastChatId(): ChatID? = throw NotImplementedError()
  override fun deviceId(): DeviceID = TODO("pseudocode: persist enduragent.deviceId")
  override fun markOnboardingCompleted(chatId: ChatID): Unit =
    TODO("pseudocode: onboardingCompleted=true, lastChatId=chatId.raw")
}

class RoomRecordLog(
  override val deviceId: DeviceID,
  private val db: AthleteRecordDb,
) : RecordLog {
  override suspend fun append(record: AthleteRecord): Unit = throw NotImplementedError()
  override suspend fun fetch(query: RecordQuery): List<AthleteRecord> =
    TODO("pseudocode: refuse MixedRecordLocalityQuery; Durable vs DeviceLocal column; HLC sort")
}
```

Restore keys (same strings as iOS): `enduragent.onboardingCompleted`, `enduragent.lastChatId`, `enduragent.chatIndex`, `enduragent.deviceId`.

---

## `:app` — ShellViewModel (host; not CoachViewModel)

```kotlin
package icu.enduragent.android

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import icu.enduragent.coach.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ShellViewModel(
  private val builder: ServicesBuilder,
  private val session: SessionStore,
  private val chatIndex: ChatIndex,
  private val persistSession: Boolean = !builder.isFixture,
) : ViewModel() {
  private val _state = MutableStateFlow(restoreInitial())
  val state: StateFlow<ShellSnapshot> = _state.asStateFlow()
  private val ioGate = Mutex()
  private var starterLoaded: Boolean = false

  fun dispatch(intent: ShellIntent) {
    when (intent) {
      is ShellIntent.EditConnectKey, is ShellIntent.EditComposer, is ShellIntent.FillSlash,
      is ShellIntent.OpenSheet, ShellIntent.DismissSheet, ShellIntent.CancelPending,
      ShellIntent.ContinueNotice, ShellIntent.ContinueConnect, ShellIntent.SkipConnect,
      ShellIntent.Back -> applyLocal(intent)
      else -> viewModelScope.launch { ioGate.withLock { applyIo(intent) } }
    }
  }

  private fun restoreInitial(): ShellSnapshot {
    TODO(
      """
      pseudocode:
      start = ShellSnapshot.initial()
      if !persistSession return start
      if !(session.onboardingCompleted() || session.lastChatId()!=null || chatIndex.all().isNotEmpty()) return start
      chatId = session.lastChatId() ?: chatIndex.all().firstOrNull()?.let { ChatID.parse(it.id) } ?: ChatID.MAIN
      return start.copy(route = Chat, chat = start.chat.copy(chatId = chatId))
      """.trimIndent()
    )
  }

  private fun applyLocal(intent: ShellIntent) {
    TODO(
      """
      pseudocode:
      ContinueNotice → route=Connect
      ContinueConnect → only if connect.accepted → route=Starter
      SkipConnect → clear athlete/wellness/accepted; builder.skipIntervals(); route=Starter
      EditComposer → if dock is Composer, copy draft; slashListVisible = draft.startsWith('/') && no whitespace
      FillSlash → only SlashCommand.visible; Composer(command.token + ' ', false)
      CancelPending → dock=Composer(currentDraft or ""); if phase AwaitingConfirmation → Idle; do not touch RecordLog
      OpenSheet/DismissSheet → sheet field
      Back → Notice←Connect←Starter; Chat does not return to onboarding
      """.trimIndent()
    )
  }

  private suspend fun applyIo(intent: ShellIntent) {
    TODO(
      """
      pseudocode:
      SubmitIntervalsKey → connectIntervals(connect.keyField); Accepted fills athlete/wellness; else CONNECT_REJECTED
      LoadStarter → once: grant = builder.starterMint.resolve(); starter.resolved=true (Unavailable on live)
      StartChatting → require starter.resolved; completedServices(); beginChat(ChatID.allocate()); saveSession; route=Chat; empty transcript; do not Appear
      Appear → if persist && route==Chat: refresh from coach.snapshot (pending may resurrect Confirm dock); history; athlete
      Send → no-op if dock is Confirm; trim composer draft; empty return; no services return
            if SlashRouting.parse == Plan → errorLine=PLANS_NEXT_TESTFLIGHT; no user row
            postingUser; collect coach.send; Finished/Interrupted → refresh snapshot (language line vanishes)
            Failed → phrasebook-equivalent CHAT_FAILURE for provider errors
      AddToCalendar → dock must be Confirm; Coach.confirm(nonce); Executed→confirmLine Done; Expired→PROPOSAL_EXPIRED; then refresh
      NewChat → allocate ChatID, empty dock Composer, clear lines
      OpenChat → chatId, refresh snapshot
      LoadCredits → catalog+balance; buy stays Disabled; no StoreKit prices
      """.trimIndent()
    )
  }

  private fun postingUser(text: String): ChatSnapshot {
    TODO("pseudocode: append user ChatMessage today; streamingText=''; phase=Streaming; dock stays Composer until ProposalPending")
  }

  private fun bindCoachSnapshot(raw: CoachSnapshot, draft: String, confirmLine: String?): ChatSnapshot {
    TODO(
      """
      pseudocode:
      dock = if (raw.pendingWrite != null) Confirm(raw.pendingWrite) else Composer(draft, slashFrom(draft))
      isWaitingForCoach = raw.phase==Streaming && raw.streamingText.isEmpty()
      slashSuggestions = SlashCommand.visible
      """.trimIndent()
    )
  }

  companion object {
    val Factory: androidx.lifecycle.ViewModelProvider.Factory = throw NotImplementedError()
  }
}
```

Invariant: `ChatDock.Confirm` iff the host is showing a live pending write in the snapshot. Cancel clears the dock without `proposalCleared`. `Appear` / post-turn `Coach.snapshot` may set `Confirm` again until TTL or a replacing proposal.

`StartChatting` does not hydrate. Empty transcript. Restore is the hydration path.

---

## `:app` — Compose chrome (Messages B, not iOS Form)

```kotlin
package icu.enduragent.android

import androidx.compose.runtime.Composable

object MessagesTokens {
  const val Mint: Long = 0xFF006A60
  const val Canvas: Long = 0xFFF4FBF9
  const val Bar: Long = 0xFFD6E6E3
}

@Composable
fun EnduragentTheme(content: @Composable () -> Unit): Unit = throw NotImplementedError()

@Composable
fun ShellHost(snapshot: ShellSnapshot, onIntent: (ShellIntent) -> Unit): Unit =
  TODO(
    """
    pseudocode:
    NavDisplay(backStack = snapshot.navKeys(), onBack = { onIntent(Back) }) {
      OnboardingKey → when (snapshot.route) Notice / Connect / Starter
      ChatKey → ChatScreen
    }
    if snapshot.sheet != null ModalBottomSheet Credits | History
    """.trimIndent()
  )

@Composable
fun ChatScreen(snapshot: ShellSnapshot, onIntent: (ShellIntent) -> Unit): Unit =
  TODO(
    """
    pseudocode:
    mint pills: user teal, coach pale
    greeting Chrome.hello(greetingFirstName) when transcript empty
    confirmLine ephemeral banner, not a stored message
    when (dock) Composer → pill field + round send + VisibleSlash list
                Confirm → rounded card in chat column; Cancel; Add to calendar; composer absent
    Menu opens sheet; no Fitness strip; no iOS Form/GroupBox
    """.trimIndent()
  )

class MainActivity : androidx.activity.ComponentActivity() {
  override fun onCreate(savedInstanceState: android.os.Bundle?) {
    super.onCreate(savedInstanceState)
    TODO("pseudocode: viewModel(ShellViewModel.Factory); setContent collectAsStateWithLifecycle → ShellHost")
  }
}
```

---

## Access patterns (structure must serve these)

1. **Cold start** → Notice. Continue → Connect. Valid key → wellness on connect. Skip → starter with `UnconnectedIntervalsClient`. `LoadStarter` → `Unavailable`. `StartChatting` → new UUID `ChatID`, empty transcript, `Coach` with possibly empty OpenRouter key.
2. **Restore** → chat if any of the three flags. `Appear` → `Coach.snapshot` (pending card may return). `ChatID.MAIN` only if completed-but-no-id.
3. **Turn** → host blocks `/plan` before optimistic line. Mailbox serializes. SSE on device. Gated tools propose. User+assistant persisted together. `/language` optimistic then wiped.
4. **Confirm** → Add writes intervals once via `take`. Cancel is UI. Second Add on same nonce cannot rewrite.
5. **Credits sheet** → catalog + OpenRouter balance. Buy disabled. No grant HTTP.
6. **History** → local index; title = first user message or `New chat`. No CloudKit graph with iOS.

---

## Gradle pins (fill-in, not product types)

```kotlin
// app/build.gradle.kts
android {
  namespace = "icu.enduragent.android"
  compileSdk = 37
  defaultConfig { minSdk = 29; targetSdk = 37 }
}
// Compose BOM 2026.08, navigation3-ui, lifecycle-viewmodel-compose,
// datastore-preferences, security-crypto, room, okhttp
```
