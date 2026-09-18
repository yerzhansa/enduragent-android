package icu.enduragent.coach

import java.time.Instant

enum class Role { User, Assistant }

data class ChatMessage(val role: Role, val text: String, val civilDate: CivilDate? = null)

data class PendingProposal(
    val chatId: ChatID,
    val nonce: Nonce,
    val summary: String,
    val description: String,
    val expiresAt: Instant,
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
