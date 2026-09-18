package icu.enduragent.android

import icu.enduragent.coach.AthleteProfile
import icu.enduragent.coach.ChatID
import icu.enduragent.coach.ChatMessage
import icu.enduragent.coach.CivilDate
import icu.enduragent.coach.Credits
import icu.enduragent.coach.PackCatalog
import icu.enduragent.coach.PendingProposal
import icu.enduragent.coach.SlashCommand
import icu.enduragent.coach.StarterGrant
import icu.enduragent.coach.TurnPhase
import icu.enduragent.coach.WellnessDay
import icu.enduragent.coach.slashListVisible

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

sealed interface NavKey {
    data object Onboarding : NavKey
    data object Chat : NavKey
}

sealed interface ChatDock {
    data class Composer(val draft: String, val slashListVisible: Boolean) : ChatDock
    data class Confirm(val pending: PendingProposal) : ChatDock
}

data class ConnectSnapshot(
    val keyField: String = "",
    val error: String? = null,
    val accepted: Boolean = false,
    val athlete: AthleteProfile? = null,
    val todayWellness: WellnessDay? = null,
)

data class StarterSnapshot(
    val grant: StarterGrant = StarterGrant.Checking,
    val resolved: Boolean = false,
)

sealed interface CreditsBuy {
    data class Disabled(val reason: String) : CreditsBuy
}

data class CreditsSnapshot(
    val balance: Credits? = null,
    val catalog: PackCatalog? = null,
    val buy: CreditsBuy = CreditsBuy.Disabled(Chrome.TESTERS_CANNOT_BUY),
)

data class ChatSummary(
    val id: ChatID,
    val title: String,
    val civilDate: CivilDate,
)

data class ChatSnapshot(
    val chatId: ChatID,
    val transcript: List<ChatMessage> = emptyList(),
    val streamingText: String = "",
    val dock: ChatDock = ChatDock.Composer("", false),
    val greetingFirstName: String? = null,
    val confirmLine: String? = null,
    val slashSuggestions: List<SlashCommand> = SlashCommand.visible,
    val isWaitingForCoach: Boolean = false,
    val phase: TurnPhase = TurnPhase.Idle,
)

data class ShellSnapshot(
    val route: ShellRoute,
    val sheet: ShellSheet? = null,
    val connect: ConnectSnapshot = ConnectSnapshot(),
    val starter: StarterSnapshot = StarterSnapshot(),
    val chat: ChatSnapshot,
    val credits: CreditsSnapshot = CreditsSnapshot(),
    val history: List<ChatSummary> = emptyList(),
    val errorLine: String? = null,
) {
    fun navKeys(): List<NavKey> = when (route) {
        ShellRoute.Notice, ShellRoute.Connect, ShellRoute.Starter -> listOf(NavKey.Onboarding)
        ShellRoute.Chat -> listOf(NavKey.Chat)
    }

    companion object {
        fun initial(chatId: ChatID = ChatID.MAIN): ShellSnapshot = ShellSnapshot(
            route = ShellRoute.Notice,
            chat = ChatSnapshot(chatId = chatId),
        )
    }
}

fun composerFrom(draft: String): ChatDock.Composer =
    ChatDock.Composer(draft, slashListVisible(draft))
