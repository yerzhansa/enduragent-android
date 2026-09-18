package icu.enduragent.coach

import java.time.Instant
import kotlin.time.Duration.Companion.minutes

data class ProposalBody(
    val chatId: ChatID,
    val nonce: Nonce,
    val tool: String,
    val toolInput: GatedToolInput,
    val summary: String,
    val description: String,
    val expiresAt: Instant,
)

sealed interface GatedToolInput {
    data class CreateWorkout(
        val date: CivilDate,
        val name: String,
        val description: String,
        val draft: ChatCalendarCreate,
    ) : GatedToolInput

    data class CreateStrengthWorkout(
        val date: CivilDate,
        val name: String,
        val description: String,
        val draft: ChatCalendarCreate,
    ) : GatedToolInput

    data class DeleteWorkout(val eventId: EventID) : GatedToolInput

    data class UpdateWorkout(
        val eventId: EventID,
        val date: CivilDate?,
        val name: String?,
        val description: String?,
    ) : GatedToolInput
}

sealed interface ProposalLookup {
    data class Found(val body: ProposalBody) : ProposalLookup
    data object Expired : ProposalLookup
    data object Mismatch : ProposalLookup
    data object None : ProposalLookup
}

object ProposalPolicy {
    val ttl = 10.minutes

    suspend fun propose(
        chatId: ChatID,
        tool: String,
        input: GatedToolInput,
        summary: String,
        description: String,
        now: Instant,
        store: RecordLog,
        clock: Clock,
    ): PendingProposal {
        val records = store.fetch(
            RecordQuery(
                kinds = setOf(RecordKind.PendingProposal, RecordKind.ProposalCleared),
                chatId = chatId,
                deviceLocalOnly = true,
            ),
        )
        var last = records.maxOfOrNull { it.hlc }
        val live = pendingProposal(records, chatId, now)
        if (live != null) {
            last = appendRecord(
                RecordBody.ProposalCleared(chatId, live.nonce, ClearedReason.Replaced),
                store,
                clock,
                last,
            )
        }
        val nonce = Nonce.allocate()
        val expiresAt = now.plusSeconds(ttl.inWholeSeconds)
        val body = ProposalBody(chatId, nonce, tool, input, summary, description, expiresAt)
        appendRecord(RecordBody.PendingProposal(body), store, clock, last)
        return PendingProposal(chatId, nonce, summary, description, expiresAt)
    }

    suspend fun take(
        chatId: ChatID,
        nonce: Nonce,
        store: RecordLog,
        clock: Clock,
        run: suspend (GatedToolInput) -> Unit,
    ): ProposalLookup {
        val records = store.fetch(
            RecordQuery(
                kinds = setOf(RecordKind.PendingProposal, RecordKind.ProposalCleared),
                chatId = chatId,
                deviceLocalOnly = true,
            ),
        )
        val now = clock.now()
        val live = pendingProposal(records, chatId, now)
        if (live != null) {
            if (live.nonce != nonce) return ProposalLookup.Mismatch
            val last = records.maxOfOrNull { it.hlc }
            appendRecord(
                RecordBody.ProposalCleared(chatId, nonce, ClearedReason.Executed),
                store,
                clock,
                last,
            )
            run(live.toolInput)
            return ProposalLookup.Found(live)
        }
        if (latestUncleared(records, chatId) != null) return ProposalLookup.Expired
        return ProposalLookup.None
    }

    fun summary(forInput: GatedToolInput): String = when (forInput) {
        is GatedToolInput.CreateWorkout ->
            "Create workout \"${forInput.name}\" on ${forInput.date.raw}"
        is GatedToolInput.CreateStrengthWorkout ->
            "Create strength workout \"${forInput.name}\" on ${forInput.date.raw}"
        is GatedToolInput.DeleteWorkout -> "Delete a workout"
        is GatedToolInput.UpdateWorkout -> {
            val fields = buildList {
                if (forInput.date != null) add("date to ${forInput.date.raw}")
                if (forInput.name != null) add("name to \"${forInput.name}\"")
                if (forInput.description != null) add("description")
            }
            val detail = fields.ifEmpty { listOf("selected fields") }.joinToString(", ")
            "Update workout — $detail"
        }
    }
}
