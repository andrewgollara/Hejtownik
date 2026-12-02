package pl.hejtownik.android.messages

import pl.hejtownik.core.repo.MessagingProblem
import kotlin.time.Instant

sealed interface PendingState {
    data object Sending : PendingState

    data class Failed(val problem: MessagingProblem, val outcomeUnknown: Boolean) : PendingState
}

class PendingMessage(val localId: String, val text: String, val startedAt: Instant, val state: PendingState) {
    fun copy(state: PendingState = this.state): PendingMessage = PendingMessage(localId, text, startedAt, state)

    override fun toString(): String = "PendingMessage(id=$localId)"
}
