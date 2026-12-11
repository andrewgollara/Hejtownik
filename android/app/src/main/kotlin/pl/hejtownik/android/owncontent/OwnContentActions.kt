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
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.asEditable
import kotlin.time.Clock

sealed interface DeleteTarget {
    data object ThePost : DeleteTarget
    data class TheComment(val commentId: String) : DeleteTarget
}

enum class EditProblem { Network, Busy, Server, NotAllowed, Gone, Invalid }

data class OwnContentUi(
    val confirmDelete: DeleteTarget? = null,
    val deleting: Boolean = false,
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
