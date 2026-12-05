package pl.hejtownik.android.messages

import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.core.repo.MessagingProblem
import kotlin.time.Instant

sealed interface PendingState {
    data object Sending : PendingState

    data class Failed(val problem: MessagingProblem, val outcomeUnknown: Boolean, val upload: UploadFailure? = null) : PendingState
}

class PendingMessage(
    val localId: String,
    val text: String,
    val startedAt: Instant,
    val state: PendingState,
    val images: List<AttachedImage> = emptyList(),
) {
    fun copy(state: PendingState = this.state, images: List<AttachedImage> = this.images): PendingMessage =
        PendingMessage(localId, text, startedAt, state, images)

    override fun toString(): String = "PendingMessage(id=$localId)"
}
