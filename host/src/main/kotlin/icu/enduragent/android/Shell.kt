package icu.enduragent.android

import icu.enduragent.coach.ChatID
import icu.enduragent.coach.ChatMessage
import icu.enduragent.coach.Role
import icu.enduragent.coach.SlashCommand
import icu.enduragent.coach.SlashRouting
import icu.enduragent.coach.TurnPhase
import icu.enduragent.coach.PendingProposal
import kotlinx.coroutines.runBlocking

class Shell(private val graph: PhoneGraph) {
    private var snapshot: ShellSnapshot = restoreInitial()
    private var starterLoaded: Boolean = false
    private var coachReady: Boolean = false

    fun state(): ShellSnapshot = snapshot

    fun showConfirm(pending: PendingProposal) {
        snapshot = snapshot.copy(
            chat = snapshot.chat.copy(
                dock = ChatDock.Confirm(pending),
                phase = TurnPhase.AwaitingConfirmation,
            ),
        )
    }

    fun dispatch(intent: ShellIntent) {
        when (intent) {
            ShellIntent.ContinueNotice,
            ShellIntent.ContinueConnect,
            ShellIntent.SkipConnect,
            is ShellIntent.EditConnectKey,
            is ShellIntent.EditComposer,
            is ShellIntent.FillSlash,
            is ShellIntent.OpenSheet,
            ShellIntent.DismissSheet,
            ShellIntent.CancelPending,
            ShellIntent.Back,
            -> applyLocal(intent)
            else -> runBlocking { applyIo(intent) }
        }
    }

    private fun restoreInitial(): ShellSnapshot {
        val start = ShellSnapshot.initial()
        if (!graph.persistSession) return start
        val session = graph.session
        if (!session.onboardingCompleted() && session.lastChatId() == null && graph.chatIndex.all().isEmpty()) {
            return start
        }
        val chatId = session.lastChatId()
            ?: graph.chatIndex.all().firstOrNull()?.let { ChatID.parse(it.id) }
            ?: ChatID.MAIN
        return start.copy(route = ShellRoute.Chat, chat = start.chat.copy(chatId = chatId))
    }

    private fun applyLocal(intent: ShellIntent) {
        snapshot = when (intent) {
            ShellIntent.ContinueNotice -> snapshot.copy(route = ShellRoute.Connect, errorLine = null)
            ShellIntent.ContinueConnect ->
                if (snapshot.connect.accepted) snapshot.copy(route = ShellRoute.Starter, errorLine = null)
                else snapshot
            ShellIntent.SkipConnect -> snapshot.copy(
                route = ShellRoute.Starter,
                connect = snapshot.connect.copy(
                    accepted = false,
                    athlete = null,
                    todayWellness = null,
                    error = null,
                ),
                chat = snapshot.chat.copy(greetingFirstName = null),
                errorLine = null,
            )
            is ShellIntent.EditConnectKey -> snapshot.copy(
                connect = snapshot.connect.copy(keyField = intent.key, error = null),
            )
            is ShellIntent.EditComposer -> {
                val dock = snapshot.chat.dock
                if (dock !is ChatDock.Composer) snapshot
                else snapshot.copy(
                    chat = snapshot.chat.copy(dock = composerFrom(intent.draft)),
                    errorLine = null,
                )
            }
            is ShellIntent.FillSlash -> {
                if (intent.command !in SlashCommand.visible) snapshot
                else snapshot.copy(
                    chat = snapshot.chat.copy(dock = composerFrom(intent.command.token + " ")),
                    errorLine = null,
                )
            }
            ShellIntent.CancelPending -> {
                val draft = when (val dock = snapshot.chat.dock) {
                    is ChatDock.Composer -> dock.draft
                    is ChatDock.Confirm -> ""
                }
                val phase =
                    if (snapshot.chat.phase == TurnPhase.AwaitingConfirmation) TurnPhase.Idle
                    else snapshot.chat.phase
                snapshot.copy(
                    chat = snapshot.chat.copy(dock = composerFrom(draft), phase = phase),
                )
            }
            is ShellIntent.OpenSheet -> snapshot.copy(sheet = intent.sheet)
            ShellIntent.DismissSheet -> snapshot.copy(sheet = null)
            ShellIntent.Back -> when (snapshot.route) {
                ShellRoute.Connect -> snapshot.copy(route = ShellRoute.Notice)
                ShellRoute.Starter -> snapshot.copy(route = ShellRoute.Connect)
                ShellRoute.Notice, ShellRoute.Chat -> snapshot
            }
            else -> snapshot
        }
    }

    private suspend fun applyIo(intent: ShellIntent) {
        when (intent) {
            ShellIntent.LoadStarter -> {
                if (starterLoaded) return
                starterLoaded = true
                val grant = graph.starterMint.resolve()
                snapshot = snapshot.copy(starter = StarterSnapshot(grant, resolved = true))
            }
            ShellIntent.StartChatting -> {
                if (!snapshot.starter.resolved) return
                val chatId = ChatID.allocate()
                graph.session.markOnboardingCompleted(chatId)
                coachReady = true
                snapshot = snapshot.copy(
                    route = ShellRoute.Chat,
                    chat = ChatSnapshot(chatId = chatId),
                    errorLine = null,
                )
            }
            ShellIntent.Send -> {
                val dock = snapshot.chat.dock
                if (dock !is ChatDock.Composer) return
                if (!coachReady) return
                val text = dock.draft.trim()
                if (text.isEmpty()) return
                if (SlashRouting.parse(text) == SlashCommand.Plan) {
                    snapshot = snapshot.copy(errorLine = Chrome.PLANS_NEXT_TESTFLIGHT)
                    return
                }
                val user = ChatMessage(Role.User, text)
                snapshot = snapshot.copy(
                    chat = snapshot.chat.copy(
                        transcript = snapshot.chat.transcript + user,
                        dock = composerFrom(""),
                        phase = TurnPhase.Streaming,
                        isWaitingForCoach = true,
                    ),
                    errorLine = null,
                )
            }
            else -> Unit
        }
    }
}
