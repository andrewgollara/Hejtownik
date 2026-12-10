package pl.hejtownik.android.comment

import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.core.model.ReplyPlan
import pl.hejtownik.designsystem.text.CharacterBudget

data class ReplyTarget(
    val commentId: String,
    val authorName: String,
    val parentId: String = commentId,
    val mention: Boolean = false,
)

data class EditTarget(
    val commentId: String,
    val parent: String?,
    val imageUuids: List<String>,
    val source: pl.hejtownik.core.repo.EditableText = pl.hejtownik.core.repo.EditableText.of(""),

    val imagesUnknown: Boolean = false,
) {
    override fun toString(): String = "EditTarget(pictures=${imageUuids.size}, unknown=$imagesUnknown)"
}

class KeptImage(val uuid: String, val url: String?) {
    override fun toString(): String = "KeptImage"
}

sealed interface CommentImageProblem {

    data class Upload(val failure: UploadFailure) : CommentImageProblem

    data object UnsupportedType : CommentImageProblem

    data class TextRequired(val detail: String) : CommentImageProblem
}

data class CommentEditDraft(
    val commentId: String,
    val text: String,
    val parent: String?,
    val imageUuids: List<String>,
    val source: pl.hejtownik.core.repo.EditableText,

    val images: List<KeptImage> = emptyList(),

    val imagesUnknown: Boolean = false,
) {

    val kept: List<KeptImage> get() = images.ifEmpty { imageUuids.map { KeptImage(it, null) } }

    override fun toString(): String = "CommentEditDraft(pictures=${imageUuids.size}, unknown=$imagesUnknown)"
}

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

    val images: List<AttachedImage> = emptyList(),

    val keptImages: List<KeptImage> = emptyList(),
    val imageProblem: CommentImageProblem? = null,
) {
    val imageCount: Int get() = images.size + keptImages.size

    val imageLimit: Int get() = maxOf(CommentComposerViewModel.MAX_IMAGES, editing?.imageUuids?.size ?: 0)

    val canAttachMore: Boolean get() = mode == ComposerMode.Writing && !sending && imageCount < imageLimit && editing?.imagesUnknown != true

    val textToSend: String
        get() {
            val reply = replyTo
            return if (reply != null && reply.mention) ReplyPlan(reply.parentId, reply.authorName).textFor(draft.trim()) else draft
        }

    val budget: CharacterBudget get() = CharacterBudget.of(textToSend, CommentComposerViewModel.MAX_LENGTH)

    val canSend: Boolean
        get() = mode == ComposerMode.Writing && !sending && (budget.length > 0 || imageCount > 0) && !budget.isOver

    override fun toString(): String = "CommentComposerUiState(mode=$mode, draftLength=${draft.length}, images=${images.size}, kept=${keptImages.size}, sending=$sending, editing=${editing != null})"
}
