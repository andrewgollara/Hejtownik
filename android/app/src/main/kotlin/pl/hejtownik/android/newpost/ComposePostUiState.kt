package pl.hejtownik.android.newpost

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.owncontent.EditProblem
import pl.hejtownik.core.repo.NewPoll
import pl.hejtownik.core.repo.PollProblem
import pl.hejtownik.designsystem.text.CharacterBudget

data class PostDraftSlot(val id: String)

enum class PostKind(val wire: String, val stored: String) {
    Discussion("discussion", "discussion"),
    Link("link", "link"),
    ;

    val maxImages: Int get() = if (this == Link) ComposePostViewModel.MAX_LINK_IMAGES else ComposePostViewModel.MAX_IMAGES

    companion object {
        fun fromStored(value: String?): PostKind = entries.firstOrNull { it.stored == value } ?: Discussion
    }
}

enum class ComposeField { Community, Title, Link, Text, Images, Poll }

sealed interface FieldProblem {
    data object Required : FieldProblem

    data object TitleTooShort : FieldProblem

    data object TitleTooLong : FieldProblem

    data object InvalidUrl : FieldProblem

    data object KindNotAccepted : FieldProblem

    data object CommunityNotFound : FieldProblem

    data class PollInvalid(val problem: PollProblem) : FieldProblem

    data class Server(val detail: String) : FieldProblem
}

data class PollDraft(val question: String = "", val options: List<String> = listOf("", "")) {
    val isBlank: Boolean get() = question.isBlank() && options.all { it.isBlank() }

    fun toNewPoll(): NewPoll = NewPoll(question, options)
}

enum class Phase { Editing, Publishing, Loading }

data class EditBaseline(val text: String, val title: String, val nsfw: Boolean, val imageIds: List<Int>)

enum class UploadFailure {
    Unreadable,

    TooLarge,
    Network,
    Server,

    Rejected,

    Unconfirmed,
}

sealed interface AttachmentStatus {
    data object Idle : AttachmentStatus

    data object Uploading : AttachmentStatus

    data class Uploaded(val uuid: String) : AttachmentStatus
    data class Failed(val reason: UploadFailure) : AttachmentStatus
}

data class AttachedImage(val id: Int, val uri: String, val status: AttachmentStatus = AttachmentStatus.Idle) {
    override fun toString(): String = "AttachedImage(id=$id, status=${status::class.simpleName})"
}

sealed interface PublishError {
    data class Rejected(val detail: String) : PublishError

    data class Image(val number: Int, val failure: UploadFailure) : PublishError

    data class Failed(val reason: FailureReason, val detail: String = "") : PublishError

    companion object {
        const val MAX_DETAIL_LENGTH = 200

        private const val LINE_SEPARATOR = 0x2028
        private const val PARAGRAPH_SEPARATOR = 0x2029

        fun boundDetail(raw: String): String {
            val folded = StringBuilder()
            for (c in raw) {
                when {
                    c.isWhitespace() || c.code == LINE_SEPARATOR || c.code == PARAGRAPH_SEPARATOR -> if (folded.isNotEmpty() && folded.last() != ' ') folded.append(' ')
                    c.isISOControl() || Character.getType(c) == Character.FORMAT.toInt() -> Unit
                    else -> folded.append(c)
                }
            }
            val text = folded.toString().trim()
            if (text.length <= MAX_DETAIL_LENGTH) return text
            var end = MAX_DETAIL_LENGTH
            if (Character.isHighSurrogate(text[end - 1])) end--
            return text.substring(0, end).trimEnd() + "…"
        }
    }
}

data class ComposePostUiState(
    val text: String = "",
    val nsfw: Boolean = false,
    val kind: PostKind = PostKind.Discussion,
    val title: String = "",
    val link: String = "",
    val community: CommunityPick? = null,
    val droppedCommunity: CommunityPick? = null,
    val offerToForgetCommunity: Boolean = false,
    val images: List<AttachedImage> = emptyList(),
    val phase: Phase = Phase.Editing,
    val error: PublishError? = null,
    val fieldProblems: Map<ComposeField, FieldProblem> = emptyMap(),
    val confirmingDiscard: Boolean = false,
    val tagSuggestions: List<String> = emptyList(),
    val editSlug: String? = null,
    val baseline: EditBaseline? = null,
    val loadProblem: EditProblem? = null,
    val poll: PollDraft? = null,
    val draftsFull: Boolean = false,
) {
    val isEdit: Boolean get() = editSlug != null

    val canSaveDraft: Boolean
        get() = editSlug == null && !draftsFull && phase == Phase.Editing && (text.isNotBlank() || title.isNotBlank() || link.isNotBlank())

    val offersPoll: Boolean get() = kind == PostKind.Discussion && editSlug == null

    val budget: CharacterBudget get() = CharacterBudget.of(text, ComposePostViewModel.MAX_LENGTH)

    val hasDraft: Boolean
        get() = if (editSlug != null) differsFromBaseline else text.isNotBlank() || title.isNotBlank() || link.isNotBlank() || images.isNotEmpty() || poll?.isBlank == false

    private val differsFromBaseline: Boolean
        get() = baseline?.let { it.text != text || it.title != title || it.nsfw != nsfw || it.imageIds != images.map(AttachedImage::id) } ?: false

    val maxImages: Int get() = kind.maxImages

    val canAttachMore: Boolean get() = images.size < maxImages

    val canPublish: Boolean
        get() = phase == Phase.Editing && !budget.isOver && (editSlug == null || differsFromBaseline) && when (kind) {
            PostKind.Discussion -> budget.length > 0
            PostKind.Link -> text.isNotBlank() || title.isNotBlank() || link.isNotBlank()
        }
}

sealed interface ComposePostEvent {
    data object Close : ComposePostEvent
}

internal fun ApiError.toUploadFailure(): UploadFailure = when (this) {
    is ApiError.Network -> UploadFailure.Network
    is ApiError.Server -> UploadFailure.Server
    is ApiError.Decoding -> UploadFailure.Unconfirmed
    else -> UploadFailure.Rejected
}
