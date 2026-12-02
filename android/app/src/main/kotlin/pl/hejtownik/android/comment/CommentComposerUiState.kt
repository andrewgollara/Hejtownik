package pl.hejtownik.android.comment

import pl.hejtownik.designsystem.text.CharacterBudget

data class ReplyTarget(val commentId: String, val authorName: String)

data class EditTarget(val commentId: String, val parent: String?, val imageUuids: List<String>, val source: pl.hejtownik.core.repo.EditableText = pl.hejtownik.core.repo.EditableText.of(""))

data class CommentEditDraft(
    val commentId: String,
    val text: String,
    val parent: String?,
    val imageUuids: List<String>,
    val source: pl.hejtownik.core.repo.EditableText,
)

enum class ComposerMode {

    Writing,

    LoginRequired,

    CommentsDisabled,
}

data class CommentComposerUiState(
    val mode: ComposerMode = ComposerMode.Writing,
    val draft: String = "",
    val replyTo: ReplyTarget? = null,
    val sending: Boolean = false,
    val draftResets: Int = 0,
    val focusRequests: Int = 0,

    val editing: EditTarget? = null,

    val draftLoads: Int = 0,

    val editProblem: pl.hejtownik.android.owncontent.EditProblem? = null,
) {

    val budget: CharacterBudget get() = CharacterBudget.of(draft, CommentComposerViewModel.MAX_LENGTH)

    val canSend: Boolean
        get() = mode == ComposerMode.Writing && !sending && budget.length > 0 && !budget.isOver
}
