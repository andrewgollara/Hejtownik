package pl.hejtownik.android.owncontent

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.interact.toFailureReason
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.repo.EditableText
import pl.hejtownik.core.repo.NewPost
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.asEditable
import kotlin.time.Clock

sealed interface DeleteTarget {
    data object ThePost : DeleteTarget
    data class TheComment(val commentId: String) : DeleteTarget
}

enum class EditProblem { Network, Busy, Server, NotAllowed, Gone, Invalid }

data class PostEditUi(val title: String?, val text: String, val saving: Boolean = false, val problem: EditProblem? = null) {
    val canSave: Boolean get() = !saving && text.isNotBlank() && (title == null || title.isNotBlank())
}

data class OwnContentUi(
    val confirmDelete: DeleteTarget? = null,
    val deleting: Boolean = false,
    val postEdit: PostEditUi? = null,
    val postEditable: Boolean = false,
    val editableComments: Set<String> = emptySet(),

    val postGone: Boolean = false,
)

class OwnContentActions(
    private val slug: String,
    private val posts: PostRepository,
    private val sessionManager: SessionManager,
    private val interactions: PostInteractions,
    private val scope: CoroutineScope,
    private val rawPost: () -> Post?,
    private val clock: Clock = Clock.System,
) {
    private val _state = MutableStateFlow(OwnContentUi())

    private var source: EditableText? = null
    val state: StateFlow<OwnContentUi> = _state.asStateFlow()

    private fun isLoggedIn() = sessionManager.state.value is SessionState.LoggedIn

    fun refreshEditable(comments: Collection<Comment>) {
        val now = clock.now()
        val post = rawPost()
        val postOk = post != null && post.asEditable(post.contentPlain) != null && OwnContentRules.editWindowOpen(now, OwnContentRules.lastChange(post))
        val ids = comments.filter { OwnContentRules.editWindowOpen(now, OwnContentRules.lastChange(it)) }.mapTo(HashSet()) { it.uuid }
        _state.update { if (it.postEditable == postOk && it.editableComments == ids) it else it.copy(postEditable = postOk, editableComments = ids) }
    }

    fun askDelete(target: DeleteTarget, onRequireLogin: () -> Unit) {
        if (!isLoggedIn()) return onRequireLogin()
        _state.update { if (it.deleting) it else it.copy(confirmDelete = target) }
    }

    fun cancelDelete() {
        _state.update { if (it.deleting) it else it.copy(confirmDelete = null) }
    }

    fun confirmDelete(onRequireLogin: () -> Unit) {
        val current = _state.value
        val target = current.confirmDelete ?: return
        if (current.deleting) return
        if (!isLoggedIn()) {
            _state.update { it.copy(confirmDelete = null) }
            return onRequireLogin()
        }
        _state.update { it.copy(deleting = true) }
        scope.launch {
            val result = when (target) {
                DeleteTarget.ThePost -> posts.deletePost(slug)
                is DeleteTarget.TheComment -> posts.deleteComment(slug, target.commentId)
            }
            _state.update { it.copy(deleting = false, confirmDelete = null) }
            when (val outcome = result.toDeleteOutcome()) {
                Outcome.Done -> {
                    val change = if (target == DeleteTarget.ThePost) OwnChange.PostDeleted else OwnChange.CommentDeleted
                    interactions.onOwnContentChanged(slug, change)
                    if (target == DeleteTarget.ThePost) _state.update { it.copy(postGone = true) }
                }
                Outcome.LoginNeeded -> onRequireLogin()
                is Outcome.Failed -> interactions.announce(
                    SnackbarMessage(SnackbarText.WriteFailed(if (target == DeleteTarget.ThePost) WriteKind.DeletePost else WriteKind.DeleteComment, outcome.reason, slug)),
                )
            }
        }
    }

    fun startEditPost(onRequireLogin: () -> Unit) {
        if (!isLoggedIn()) return onRequireLogin()
        val post = rawPost() ?: return

        val opened = EditableText.of(post.content.ifBlank { post.contentPlain })
        val text = opened.text
        val editable = post.asEditable(text, post.title) ?: return
        val title = if (editable is NewPost.Link) post.title else null
        source = opened
        _state.update { it.copy(postEdit = PostEditUi(title = title, text = text)) }
    }

    fun onEditText(text: String) = editSheet { if (it.saving) it else it.copy(text = text, problem = null) }

    fun onEditTitle(title: String) = editSheet { if (it.saving || it.title == null) it else it.copy(title = title, problem = null) }

    fun cancelEdit() = editSheet { if (it.saving) it else null }

    fun saveEdit(onRequireLogin: () -> Unit) {
        val sheet = _state.value.postEdit ?: return
        if (!sheet.canSave) return
        if (!isLoggedIn()) return onRequireLogin()
        val post = rawPost() ?: return

        val stored = EditableText.withMissingTags(source?.toStored(sheet.text) ?: sheet.text, post.tags)
        val body = post.asEditable(stored.trim(), sheet.title?.trim()) ?: return
        editSheet { it.copy(saving = true, problem = null) }
        scope.launch {
            val result = posts.editPost(slug, body)
            val error = (result as? ApiResult.Err)?.error
            when {
                result is ApiResult.Ok -> {
                    _state.update { it.copy(postEdit = null) }
                    interactions.onOwnContentChanged(slug, OwnChange.PostEdited)
                }
                error == ApiError.Unauthorized || error is ApiError.LoginFailed -> {
                    editSheet { it.copy(saving = false) }
                    onRequireLogin()
                }
                else -> {
                    val problem = error.toEditProblem()
                    editSheet { it.copy(saving = false, problem = problem) }
                }
            }
        }
    }

    private fun editSheet(change: (PostEditUi) -> PostEditUi?) {
        _state.update { current -> current.postEdit?.let { current.copy(postEdit = change(it)) } ?: current }
    }

    private sealed interface Outcome {
        data object Done : Outcome
        data object LoginNeeded : Outcome
        data class Failed(val reason: FailureReason) : Outcome
    }

    private fun ApiResult<Unit>.toDeleteOutcome(): Outcome = when (this) {
        is ApiResult.Ok -> Outcome.Done
        is ApiResult.Err -> when {
            error == ApiError.NotFound -> Outcome.Done
            error == ApiError.Unauthorized || error is ApiError.LoginFailed -> Outcome.LoginNeeded
            else -> Outcome.Failed(error.toFailureReason())
        }
    }
}

fun ApiError?.toEditProblem(): EditProblem = when (this) {
    is ApiError.Network -> EditProblem.Network
    is ApiError.RateLimited -> EditProblem.Busy
    is ApiError.Server -> EditProblem.Server
    ApiError.Forbidden, ApiError.Locked -> EditProblem.NotAllowed
    ApiError.NotFound -> EditProblem.Gone
    else -> EditProblem.Invalid
}
