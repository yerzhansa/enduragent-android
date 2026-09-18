package icu.enduragent.android

import icu.enduragent.coach.AthleteFacingErrors
import icu.enduragent.coach.ChatID
import icu.enduragent.coach.ChatMessage
import icu.enduragent.coach.CivilDate
import icu.enduragent.coach.CivilDates
import icu.enduragent.coach.CoachEvent
import icu.enduragent.coach.ConfirmOutcome
import icu.enduragent.coach.IntervalsApiKey
import icu.enduragent.coach.PendingProposal
import icu.enduragent.coach.Role
import icu.enduragent.coach.SlashCommand
import icu.enduragent.coach.SlashRouting
import icu.enduragent.coach.TurnPhase
import icu.enduragent.coach.UnconnectedIntervalsClient
import kotlinx.coroutines.runBlocking

class Shell(private val graph: PhoneGraph) {
    var onSnapshot: (ShellSnapshot) -> Unit = {}
    private var snapshot: ShellSnapshot = restoreInitial()
        set(value) {
            field = value
            onSnapshot(value)
        }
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
        coachReady = true
        return start.copy(
            route = ShellRoute.Chat,
            chat = start.chat.copy(chatId = chatId),
            history = historyRows(),
        )
    }

    private fun applyLocal(intent: ShellIntent) {
        snapshot = when (intent) {
            ShellIntent.ContinueNotice -> snapshot.copy(route = ShellRoute.Connect, errorLine = null)
            ShellIntent.ContinueConnect ->
                if (snapshot.connect.accepted) snapshot.copy(route = ShellRoute.Starter, errorLine = null)
                else snapshot
            ShellIntent.SkipConnect -> {
                graph.intervals = UnconnectedIntervalsClient()
                graph.rebuildCoach()
                snapshot.copy(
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
            }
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
                rememberChat(chatId)
                coachReady = true
                snapshot = snapshot.copy(
                    route = ShellRoute.Chat,
                    chat = ChatSnapshot(chatId = chatId),
                    history = historyRows(),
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
                val chatId = snapshot.chat.chatId
                snapshot = snapshot.copy(
                    chat = snapshot.chat.copy(
                        transcript = snapshot.chat.transcript + user,
                        dock = composerFrom(""),
                        streamingText = "",
                        phase = TurnPhase.Streaming,
                        isWaitingForCoach = true,
                    ),
                    errorLine = null,
                )
                graph.coach.send(text, chatId).collect { event ->
                    when (event) {
                        is CoachEvent.TextDelta -> {
                            snapshot = snapshot.copy(
                                chat = snapshot.chat.copy(
                                    streamingText = snapshot.chat.streamingText + event.delta,
                                    isWaitingForCoach = false,
                                    phase = TurnPhase.Streaming,
                                ),
                            )
                        }
                        is CoachEvent.ProposalPending -> {
                            snapshot = snapshot.copy(
                                chat = snapshot.chat.copy(
                                    dock = ChatDock.Confirm(event.pending),
                                    phase = TurnPhase.AwaitingConfirmation,
                                    isWaitingForCoach = false,
                                ),
                            )
                        }
                        is CoachEvent.Failed -> {
                            snapshot = snapshot.copy(
                                chat = snapshot.chat.copy(
                                    streamingText = "",
                                    isWaitingForCoach = false,
                                    phase = TurnPhase.Failed(event.message),
                                    dock = composerFrom(""),
                                ),
                                errorLine = AthleteFacingErrors.fromProvider(event.message),
                            )
                        }
                        CoachEvent.Finished, is CoachEvent.Interrupted -> bindCoachSnapshot()
                        else -> Unit
                    }
                }
            }
            ShellIntent.Appear -> {
                coachReady = true
                bindCoachSnapshot(keepError = true)
                snapshot = snapshot.copy(history = historyRows())
            }
            is ShellIntent.OpenChat -> {
                snapshot = snapshot.copy(
                    chat = ChatSnapshot(chatId = intent.id),
                    sheet = null,
                    errorLine = null,
                )
                bindCoachSnapshot()
            }
            ShellIntent.AddToCalendar -> {
                val dock = snapshot.chat.dock
                if (dock !is ChatDock.Confirm) return
                when (val outcome = graph.coach.confirm(snapshot.chat.chatId, dock.pending.nonce)) {
                    is ConfirmOutcome.Executed -> {
                        bindCoachSnapshot(confirmLine = Chrome.done(outcome.summary))
                    }
                    ConfirmOutcome.Expired -> {
                        bindCoachSnapshot()
                        snapshot = snapshot.copy(errorLine = Chrome.PROPOSAL_EXPIRED)
                    }
                    else -> bindCoachSnapshot()
                }
            }
            ShellIntent.SubmitIntervalsKey -> {
                val raw = snapshot.connect.keyField.trim()
                if (raw.isEmpty()) {
                    snapshot = snapshot.copy(
                        connect = snapshot.connect.copy(error = Chrome.CONNECT_REJECTED, accepted = false),
                    )
                    return
                }
                try {
                    val client = graph.newIntervals(IntervalsApiKey(raw))
                    val athlete = client.fetchAthlete()
                    val today = CivilDates.today(graph.clock)
                    val wellness = runCatching { client.fetchWellness(today, today).firstOrNull() }.getOrNull()
                    graph.secrets.storeIntervalsApiKey(IntervalsApiKey(raw))
                    graph.intervals = client
                    graph.rebuildCoach()
                    val first = athlete.name.substringBefore(' ').ifBlank { null }
                    snapshot = snapshot.copy(
                        connect = snapshot.connect.copy(
                            accepted = true,
                            athlete = athlete,
                            todayWellness = wellness,
                            error = null,
                        ),
                        chat = snapshot.chat.copy(greetingFirstName = first),
                    )
                } catch (_: Exception) {
                    snapshot = snapshot.copy(
                        connect = snapshot.connect.copy(
                            error = Chrome.CONNECT_REJECTED,
                            accepted = false,
                            athlete = null,
                            todayWellness = null,
                        ),
                    )
                }
            }
            ShellIntent.NewChat -> {
                val chatId = ChatID.allocate()
                graph.session.markOnboardingCompleted(chatId)
                rememberChat(chatId)
                snapshot = snapshot.copy(
                    chat = ChatSnapshot(chatId = chatId),
                    history = historyRows(),
                    sheet = null,
                    errorLine = null,
                )
            }
            ShellIntent.LoadCredits -> {
                val catalog = graph.credits.catalog()
                val held = graph.credits.balance(catalog.scale)
                snapshot = snapshot.copy(
                    credits = CreditsSnapshot(
                        balance = held.credits,
                        catalog = catalog,
                        buy = CreditsBuy.Disabled(Chrome.TESTERS_CANNOT_BUY),
                    ),
                )
            }
            else -> Unit
        }
    }

    private suspend fun bindCoachSnapshot(
        draft: String = "",
        confirmLine: String? = snapshot.chat.confirmLine,
        keepError: Boolean = false,
    ) {
        val raw = graph.coach.snapshot(snapshot.chat.chatId)
        val pending = raw.pendingWrite
        val dock = if (pending != null) {
            ChatDock.Confirm(pending)
        } else {
            composerFrom(draft)
        }
        snapshot = snapshot.copy(
            chat = snapshot.chat.copy(
                transcript = raw.transcript,
                streamingText = raw.streamingText,
                dock = dock,
                confirmLine = confirmLine,
                slashSuggestions = SlashCommand.visible,
                isWaitingForCoach = raw.phase == TurnPhase.Streaming && raw.streamingText.isEmpty(),
                phase = raw.phase,
            ),
            errorLine = if (keepError) snapshot.errorLine else null,
        )
    }

    private fun rememberChat(chatId: ChatID) {
        graph.chatIndex.add(chatId, CivilDates.today(graph.clock))
    }

    private fun historyRows(): List<ChatSummary> =
        graph.chatIndex.all().mapNotNull { entry ->
            val id = ChatID.parse(entry.id) ?: return@mapNotNull null
            val date = CivilDate.parse(entry.created) ?: return@mapNotNull null
            ChatSummary(id, Chrome.NEW_CHAT, date)
        }
}
