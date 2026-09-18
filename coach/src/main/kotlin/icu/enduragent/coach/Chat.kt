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

sealed interface TurnPhase {
    data object Idle : TurnPhase
    data object Streaming : TurnPhase
    data object AwaitingConfirmation : TurnPhase
    data class Failed(val message: String) : TurnPhase
}

data class CoachSnapshot(
    val transcript: List<ChatMessage>,
    val streamingText: String,
    val pendingWrite: PendingProposal?,
    val phase: TurnPhase,
) {
    companion object {
        val Empty: CoachSnapshot = CoachSnapshot(emptyList(), "", null, TurnPhase.Idle)
    }
}
