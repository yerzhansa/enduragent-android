package icu.enduragent.android

import icu.enduragent.coach.AbsentStarterMint
import icu.enduragent.coach.ChatBearer
import icu.enduragent.coach.ChatID
import icu.enduragent.coach.CivilDate
import icu.enduragent.coach.Clock
import icu.enduragent.coach.Coach
import icu.enduragent.coach.CreditsPort
import icu.enduragent.coach.DeviceID
import icu.enduragent.coach.FakeModelTransport
import icu.enduragent.coach.FixtureCreditsPort
import icu.enduragent.coach.InMemoryRecordLog
import icu.enduragent.coach.IntervalsApiKey
import icu.enduragent.coach.IntervalsClient
import icu.enduragent.coach.IntervalsRestClient
import icu.enduragent.coach.LanguagePreference
import icu.enduragent.coach.MemorySecretStore
import icu.enduragent.coach.ModelTransport
import icu.enduragent.coach.OpenRouterKey
import icu.enduragent.coach.OpenRouterTransport
import icu.enduragent.coach.RecordLog
import icu.enduragent.coach.SecretStore
import icu.enduragent.coach.SlashCommand
import icu.enduragent.coach.StarterMint
import icu.enduragent.coach.SystemClock
import icu.enduragent.coach.UnconnectedIntervalsClient
import okhttp3.OkHttpClient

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

interface SessionStore {
    fun onboardingCompleted(): Boolean
    fun lastChatId(): ChatID?
    fun deviceId(): DeviceID
    fun markOnboardingCompleted(chatId: ChatID)
}

class MemorySessionStore(
    private var completed: Boolean = false,
    private var lastChat: ChatID? = null,
    private val device: DeviceID = DeviceID.allocate(),
) : SessionStore {
    override fun onboardingCompleted(): Boolean = completed
    override fun lastChatId(): ChatID? = lastChat
    override fun deviceId(): DeviceID = device
    override fun markOnboardingCompleted(chatId: ChatID) {
        completed = true
        lastChat = chatId
    }
}

data class ChatIndexEntry(val id: String, val created: String)

class ChatIndex(private val isFixture: Boolean = false) {
    private val entries = mutableListOf<ChatIndexEntry>()

    fun all(): List<ChatIndexEntry> = entries.toList()

    fun add(id: ChatID, created: CivilDate) {
        if (entries.any { it.id == id.raw }) return
        if (isFixture) return
        entries.add(0, ChatIndexEntry(id.raw, created.toString()))
    }
}

data class PhoneGraph(
    val session: SessionStore,
    val chatIndex: ChatIndex,
    val starterMint: StarterMint,
    val persistSession: Boolean = true,
    val credits: CreditsPort = FixtureCreditsPort(),
    val clock: Clock = SystemClock(),
    val records: RecordLog = InMemoryRecordLog(),
    val secrets: SecretStore = MemorySecretStore(),
    var intervals: IntervalsClient = UnconnectedIntervalsClient(),
    var transport: ModelTransport = FakeModelTransport(),
    val newIntervals: (IntervalsApiKey) -> IntervalsClient = { UnconnectedIntervalsClient() },
) {
    var coach: Coach = Coach.cycling(
        transport,
        intervals,
        records,
        clock,
        LanguagePreference("en", null),
    )
        private set

    fun rebuildCoach() {
        coach = Coach.cycling(
            transport,
            intervals,
            records,
            clock,
            LanguagePreference("en", null),
        )
    }
}

fun livePhoneGraph(
    session: SessionStore = MemorySessionStore(),
    starterMint: StarterMint = AbsentStarterMint(),
    secrets: SecretStore = MemorySecretStore(),
    openRouter: OpenRouterKey? = null,
): PhoneGraph {
    val http = OkHttpClient()
    val clock = SystemClock()
    if (openRouter != null && openRouter.secret.isNotEmpty()) {
        secrets.storeOpenRouterKey(openRouter)
    }
    val storedIntervals = secrets.intervalsApiKey()
    return PhoneGraph(
        session = session,
        chatIndex = ChatIndex(),
        starterMint = starterMint,
        clock = clock,
        secrets = secrets,
        intervals = storedIntervals?.let { IntervalsRestClient(it, clock, http) }
            ?: UnconnectedIntervalsClient(),
        transport = OpenRouterTransport(
            bearer = ChatBearer { secrets.openRouterKey() ?: OpenRouterKey("") },
            http = http,
        ),
        newIntervals = { IntervalsRestClient(it, clock, http) },
    )
}
