package icu.enduragent.android

import icu.enduragent.coach.ChatID
import icu.enduragent.coach.CivilDate
import icu.enduragent.coach.DeviceID
import icu.enduragent.coach.SlashCommand
import icu.enduragent.coach.StarterMint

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
)
