package pl.hejtownik.android.profile

import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.useractions.ActionRefusal

sealed interface ProfileTarget {
    data class User(val username: String) : ProfileTarget

    data object Own : ProfileTarget
}

sealed interface ProfileHeaderState {
    data object Loading : ProfileHeaderState
    data class Content(val profile: ProfileHeaderUi) : ProfileHeaderState

    data object NotFound : ProfileHeaderState
    data class Error(val kind: FeedError) : ProfileHeaderState
}

data class NoteEditorUi(
    val draft: String,
    val hasNote: Boolean,
    val busy: Boolean = false,
    val refusal: ActionRefusal? = null,
) {

    override fun toString(): String = "NoteEditorUi(draftLength=${draft.length}, hasNote=$hasNote, busy=$busy, refusal=$refusal)"
}

data class ProfileUiState(
    val isOwn: Boolean,
    val header: ProfileHeaderState = ProfileHeaderState.Loading,
    val relation: RelationState = RelationState(),
    val list: PostListState = PostListState(),
    val noteEditor: NoteEditorUi? = null,
)
