package icu.enduragent.coach

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ChatMailbox(
    val chatId: ChatID,
    private val runner: TurnRunner,
    private val store: RecordLog,
    private val clock: Clock,
    private val transport: ModelTransport,
) {
    private val gate = Mutex()
    private var current: Job? = null

    @Volatile
    var busy: Boolean = false
        private set

    fun send(text: String, language: LanguagePreference): Flow<CoachEvent> = channelFlow {
        gate.withLock {
            current = currentCoroutineContext()[Job]
            busy = true
            try {
                runner.run(text, chatId, language) { event -> send(event) }
            } finally {
                busy = false
                current = null
            }
        }
    }

    fun stop() {
        current?.cancel()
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
    ) {
        val slash = SlashRouting.parse(text)
        if (slash == SlashCommand.Language) {
            emit(CoachEvent.LanguagePicker)
            emit(CoachEvent.Finished)
            return
        }
        if (slash == SlashCommand.Plan) {
            emit(CoachEvent.Finished)
            return
        }
        var assistant = ""
        try {
            val history = loadHistory(chatId)
            val prompt = TurnPrompt(
                messages = history + ChatMessage(Role.User, text, CivilDates.today(clock)),
                systemPrefix = "",
                gatedCalendarTools = true,
                deadline = 600.seconds,
            )
            transport.stream(prompt).collect { event ->
                when (event) {
                    is TransportEvent.TextDelta -> {
                        if (event.delta.isEmpty()) return@collect
                        assistant += event.delta
                        emit(CoachEvent.TextDelta(event.delta))
                    }
                    is TransportEvent.ToolCall -> {
                        emit(CoachEvent.ToolStarted(event.name, event.id))
                        when (val outcome = tools.execute(event.name, event.arguments, chatId)) {
                            is ToolOutcome.Pending -> emit(CoachEvent.ProposalPending(outcome.pending))
                            is ToolOutcome.Result -> Unit
                        }
                        emit(CoachEvent.ToolFinished(event.name, event.id))
                    }
                    TransportEvent.Heartbeat -> Unit
                    is TransportEvent.Finished -> Unit
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            emit(CoachEvent.Interrupted(assistant))
            throw e
        } catch (_: ProviderAuthError) {
            emit(CoachEvent.Failed(AthleteFacingErrors.CHAT_PROVIDER_ERROR))
            return
        } catch (_: OpenRouterHTTPError) {
            emit(CoachEvent.Failed(AthleteFacingErrors.CHAT_PROVIDER_ERROR))
            return
        } catch (_: Exception) {
            emit(CoachEvent.Failed(AthleteFacingErrors.CHAT_PROVIDER_ERROR))
            return
        }
        val last = lastClock()
        val userHlc = appendRecord(
            RecordBody.UserMessage(chatId, text),
            store,
            clock,
            last,
        )
        if (assistant.isNotBlank()) {
            appendRecord(
                RecordBody.AssistantMessage(chatId, assistant),
                store,
                clock,
                userHlc,
            )
        }
        emit(CoachEvent.Finished)
    }

    private suspend fun loadHistory(chatId: ChatID): List<ChatMessage> {
        val records = store.fetch(
            RecordQuery(
                kinds = setOf(RecordKind.UserMessage, RecordKind.AssistantMessage, RecordKind.WindowStart),
                chatId = chatId,
            ),
        )
        return conversation(records, chatId)
    }

    private suspend fun lastClock(): HybridLogicalClock? {
        val durable = store.fetch(
            RecordQuery(kinds = setOf(RecordKind.UserMessage, RecordKind.AssistantMessage, RecordKind.WindowStart)),
        )
        val local = store.fetch(
            RecordQuery(
                kinds = setOf(RecordKind.PendingProposal, RecordKind.ProposalCleared),
                deviceLocalOnly = true,
            ),
        )
        return (durable + local).maxOfOrNull { it.hlc }
    }
}

internal sealed interface ToolOutcome {
    data class Result(val json: JsonValue) : ToolOutcome
    data class Pending(val pending: PendingProposal) : ToolOutcome
}

internal class ToolRuntime(
    private val intervals: IntervalsClient,
    private val store: RecordLog,
    private val clock: Clock,
) {
    suspend fun execute(name: String, arguments: String, chatId: ChatID): ToolOutcome {
        if (name == PLAN_SAVE_TOOL) {
            return ToolOutcome.Result(
                JsonValue.Obj(
                    mapOf(
                        "error" to JsonValue.Str("not_implemented"),
                        "details" to JsonValue.Str("Saving a plan is not available yet."),
                    ),
                ),
            )
        }
        val gated = parseGated(name, arguments)
        if (gated != null) {
            val pending = ProposalPolicy.propose(
                chatId = chatId,
                tool = name,
                input = gated,
                summary = ProposalPolicy.summary(gated),
                description = gatedDescription(gated),
                now = clock.now(),
                store = store,
                clock = clock,
            )
            return ToolOutcome.Pending(pending)
        }
        return ToolOutcome.Result(executeRead(name, arguments))
    }

    suspend fun rebuildConfirmed(input: GatedToolInput) {
        when (input) {
            is GatedToolInput.CreateWorkout -> intervals.createChatEvent(input.draft)
            is GatedToolInput.CreateStrengthWorkout -> intervals.createChatEvent(input.draft)
            is GatedToolInput.DeleteWorkout -> intervals.deleteEvent(input.eventId)
            is GatedToolInput.UpdateWorkout -> intervals.updateEvent(
                input.eventId,
                input.name,
                input.description,
                input.date,
            )
        }
    }

    private suspend fun executeRead(name: String, arguments: String): JsonValue {
        val json = try {
            JsonValue.parse(arguments)
        } catch (_: Exception) {
            JsonValue.Obj(emptyMap())
        }
        val fields = json.fields
        return try {
            when (name) {
                "intervals_fetch_athlete" -> {
                    val athlete = intervals.fetchAthlete()
                    JsonValue.Obj(
                        mapOf(
                            "id" to JsonValue.Str(athlete.id),
                            "name" to JsonValue.Str(athlete.name),
                            "ftp" to (athlete.ftp?.let { JsonValue.Number(it.toDouble()) } ?: JsonValue.Null),
                        ),
                    )
                }
                "intervals_fetch_wellness" -> {
                    val oldest = CivilDate.parse(fields["oldest"]?.str ?: "") ?: return errorJson("invalid_date")
                    val newest = CivilDate.parse(fields["newest"]?.str ?: "") ?: return errorJson("invalid_date")
                    val days = intervals.fetchWellness(oldest, newest)
                    JsonValue.Arr(
                        days.map { day ->
                            JsonValue.Obj(
                                mapOf(
                                    "date" to JsonValue.Str(day.date.raw),
                                    "fitness" to (day.fitness?.let { JsonValue.Number(it) } ?: JsonValue.Null),
                                    "fatigue" to (day.fatigue?.let { JsonValue.Number(it) } ?: JsonValue.Null),
                                    "form" to (day.form?.let { JsonValue.Number(it) } ?: JsonValue.Null),
                                ),
                            )
                        },
                    )
                }
                "intervals_fetch_activities" -> {
                    val oldest = CivilDate.parse(fields["oldest"]?.str ?: "") ?: return errorJson("invalid_date")
                    val newest = CivilDate.parse(fields["newest"]?.str ?: "") ?: return errorJson("invalid_date")
                    intervals.fetchActivities(oldest, newest)
                }
                "intervals_fetch_activity" -> {
                    val id = fields["id"]?.str ?: return errorJson("invalid_activity_id")
                    intervals.fetchActivity(id)
                }
                "intervals_fetch_streams" -> {
                    val id = fields["id"]?.str ?: return errorJson("invalid_activity_id")
                    intervals.fetchStreams(id)
                }
                "intervals_list_events" -> {
                    val oldest = CivilDate.parse(fields["oldest"]?.str ?: "") ?: return errorJson("invalid_date")
                    val newest = CivilDate.parse(fields["newest"]?.str ?: "") ?: return errorJson("invalid_date")
                    val events = intervals.listEvents(oldest, newest)
                    JsonValue.Arr(
                        events.map { event ->
                            JsonValue.Obj(
                                mapOf(
                                    "id" to JsonValue.Number(event.id.raw.toDouble()),
                                    "name" to JsonValue.Str(event.name),
                                    "start_date_local" to JsonValue.Str(event.startDateLocal),
                                    "coachCreated" to JsonValue.Bool(event.coachCreated),
                                ),
                            )
                        },
                    )
                }
                else -> errorJson("unknown_tool")
            }
        } catch (error: IntervalsError) {
            JsonValue.Obj(
                mapOf(
                    "error" to JsonValue.Str(error.code),
                    "details" to JsonValue.Str(error.details),
                ),
            )
        }
    }
}

private fun errorJson(code: String): JsonValue =
    JsonValue.Obj(mapOf("error" to JsonValue.Str(code)))

private fun parseGated(name: String, arguments: String): GatedToolInput? {
    val json = try {
        JsonValue.parse(arguments)
    } catch (_: Exception) {
        return null
    }
    val fields = json.fields
    return when (name) {
        CREATE_WORKOUT_TOOL, CREATE_STRENGTH_TOOL -> {
            val date = CivilDate.parse(fields["date"]?.str ?: return null) ?: return null
            val workout = fields["workout"]?.fields
            val nameField = fields["name"]?.str ?: workout?.get("name")?.str ?: return null
            val description = fields["description"]?.str ?: ""
            val type = if (name == CREATE_STRENGTH_TOOL) CalendarEventType.WeightTraining else CalendarEventType.Ride
            val slugName = if (name == CREATE_STRENGTH_TOOL) "strength $nameField" else nameField
            val draft = ChatCalendarCreate(
                date = date,
                name = nameField,
                description = description,
                type = type,
                externalId = ChatExternalID(date, ChatExternalID.slugify(slugName)),
                tags = listOf(IntervalsPolicy.COACH_TAG),
            )
            if (name == CREATE_STRENGTH_TOOL) {
                GatedToolInput.CreateStrengthWorkout(date, nameField, description, draft)
            } else {
                GatedToolInput.CreateWorkout(date, nameField, description, draft)
            }
        }
        DELETE_WORKOUT_TOOL -> {
            val eventId = fields["eventId"]?.int() ?: return null
            GatedToolInput.DeleteWorkout(EventID(eventId))
        }
        UPDATE_WORKOUT_TOOL -> {
            val eventId = fields["eventId"]?.int() ?: return null
            val changes = fields["changes"]?.fields ?: fields
            GatedToolInput.UpdateWorkout(
                eventId = EventID(eventId),
                date = changes["date"]?.str?.let { CivilDate.parse(it) },
                name = changes["name"]?.str,
                description = changes["description"]?.str,
            )
        }
        else -> null
    }
}

private fun gatedDescription(input: GatedToolInput): String = when (input) {
    is GatedToolInput.CreateWorkout -> input.description
    is GatedToolInput.CreateStrengthWorkout -> input.description
    is GatedToolInput.DeleteWorkout -> ""
    is GatedToolInput.UpdateWorkout -> input.description ?: ""
}

internal fun conversation(records: List<AthleteRecord>, chatId: ChatID): List<ChatMessage> {
    val ordered = records.sortedBy { it.hlc }
    val start = ordered.asReversed().firstNotNullOfOrNull { record ->
        val body = record.body
        if (body is RecordBody.WindowStart && body.chatId == chatId) body.firstIncludedUlid else null
    }
        return ordered.mapNotNull { record ->
        if (start != null && record.ulid.raw < start.raw) return@mapNotNull null
        when (val body = record.body) {
            is RecordBody.UserMessage ->
                if (body.chatId == chatId) ChatMessage(Role.User, body.athleteText, record.civilDate) else null
            is RecordBody.AssistantMessage ->
                if (body.chatId == chatId) ChatMessage(Role.Assistant, body.text, record.civilDate) else null
            else -> null
        }
    }
}

class Coach(
    private val transport: ModelTransport,
    private val intervals: IntervalsClient,
    private val store: RecordLog,
    private val clock: Clock,
    private val language: LanguagePreference,
) {
    private val tools = ToolRuntime(intervals, store, clock)
    private val runner = TurnRunner(transport, intervals, store, clock, tools)
    private val mailboxes = mutableMapOf<ChatID, ChatMailbox>()

    fun send(text: String, chatId: ChatID): Flow<CoachEvent> =
        mailbox(chatId).send(text, language)

    suspend fun history(chatId: ChatID): List<ChatMessage> = conversation(
        store.fetch(
            RecordQuery(
                kinds = setOf(RecordKind.UserMessage, RecordKind.AssistantMessage, RecordKind.WindowStart),
                chatId = chatId,
            ),
        ),
        chatId,
    )

    suspend fun confirm(chatId: ChatID, nonce: Nonce): ConfirmOutcome =
        try {
            when (
                val lookup = ProposalPolicy.take(chatId, nonce, store, clock) { input ->
                    tools.rebuildConfirmed(input)
                }
            ) {
                is ProposalLookup.Found -> ConfirmOutcome.Executed(lookup.body.summary)
                ProposalLookup.Expired -> ConfirmOutcome.Expired
                ProposalLookup.Mismatch -> ConfirmOutcome.Mismatch
                ProposalLookup.None -> ConfirmOutcome.None
            }
        } catch (error: IntervalsError) {
            ConfirmOutcome.Refused(error.details)
        } catch (error: Exception) {
            ConfirmOutcome.Failed(error.message ?: "failed")
        }

    suspend fun snapshot(chatId: ChatID): CoachSnapshot {
        val transcript = history(chatId)
        val pending = livePending(chatId)
        val phase = when {
            mailbox(chatId).busy -> TurnPhase.Streaming
            pending != null -> TurnPhase.AwaitingConfirmation
            else -> TurnPhase.Idle
        }
        return CoachSnapshot(transcript, "", SlashCommand.all, pending, phase)
    }

    suspend fun stop(chatId: ChatID) {
        mailbox(chatId).stop()
    }

    private suspend fun livePending(chatId: ChatID): PendingProposal? {
        val records = store.fetch(
            RecordQuery(
                kinds = setOf(RecordKind.PendingProposal, RecordKind.ProposalCleared),
                chatId = chatId,
                deviceLocalOnly = true,
            ),
        )
        val body = pendingProposal(records, chatId, clock.now()) ?: return null
        return PendingProposal(body.chatId, body.nonce, body.summary, body.description, body.expiresAt)
    }

    private fun mailbox(chatId: ChatID): ChatMailbox = synchronized(mailboxes) {
        mailboxes.getOrPut(chatId) {
            ChatMailbox(chatId, runner, store, clock, transport)
        }
    }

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
