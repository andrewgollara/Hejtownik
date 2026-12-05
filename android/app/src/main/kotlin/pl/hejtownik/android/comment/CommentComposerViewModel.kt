package pl.hejtownik.android.comment

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.editor.DraftPersistence
import pl.hejtownik.android.editor.commentDraftKey
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.android.owncontent.toEditProblem
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.EditableText
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.SnackbarAction
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarLength
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.interact.WriteOutcome
import pl.hejtownik.android.interact.toCreateOutcome
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.markup.MarkupSanitizer
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.PostRepository

class CommentComposerViewModel(
    private val slug: String,
    private val posts: PostRepository,
    private val sessionManager: SessionManager,
    private val interactions: PostInteractions,
    private val savedState: SavedStateHandle,

    private val persist: DraftPersistence? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(restoredState())
    val state: StateFlow<CommentComposerUiState> = _state.asStateFlow()

    init {
        followWhoMayWrite()
    }

    private fun isLoggedIn(): Boolean = sessionManager.state.value is SessionState.LoggedIn

    private fun commentsEnabled(): Boolean = interactions.store.get(slug)?.commentsEnabled ?: true

    private fun currentMode(): ComposerMode = when {
        !isLoggedIn() -> ComposerMode.LoginRequired
        !commentsEnabled() -> ComposerMode.CommentsDisabled
        else -> ComposerMode.Writing
    }

    private fun followWhoMayWrite() {
        viewModelScope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { showMode() }
        }
        viewModelScope.launch {
            interactions.store.state.map { it[slug]?.commentsEnabled }.distinctUntilChanged().collect { showMode() }
        }
    }

    private fun showMode() {
        val mode = currentMode()
        _state.update { if (it.mode == mode) it else it.copy(mode = mode) }
    }

    fun onDraftChange(text: String) {
        if (_state.value.sending || text == _state.value.draft) return
        if (_state.value.editing != null) {

            _state.update { it.copy(draft = text, editProblem = null) }
            return
        }

        savedState[KEY_DRAFT] = text.take(MAX_SAVED_DRAFT)
        persist?.save(commentDraftKey(slug), text)
        _state.update { it.copy(draft = text) }
    }

    fun onSelectionChange(start: Int, end: Int) {
        if (_state.value.editing != null) return
        savedState[KEY_SELECTION_START] = start
        savedState[KEY_SELECTION_END] = end
    }

    fun savedSelection(): Pair<Int, Int> {
        val length = _state.value.draft.length
        val start = (savedState.get<Any?>(KEY_SELECTION_START) as? Int ?: length).coerceIn(0, length)
        val end = (savedState.get<Any?>(KEY_SELECTION_END) as? Int ?: length).coerceIn(0, length)
        return start to end
    }

    fun onPreviewingChange(previewing: Boolean) {
        savedState[KEY_PREVIEWING] = previewing
    }

    fun savedPreviewing(): Boolean = savedState.get<Any?>(KEY_PREVIEWING) as? Boolean ?: false

    fun reply(commentId: String, authorName: String, onRequireLogin: () -> Unit) {
        if (!isLoggedIn()) {
            onRequireLogin()
            return
        }
        if (!commentsEnabled() || _state.value.editing != null) return
        savedState[KEY_REPLY_ID] = commentId
        savedState[KEY_REPLY_AUTHOR] = authorName
        _state.update { it.copy(replyTo = ReplyTarget(commentId, authorName), focusRequests = it.focusRequests + 1) }
    }

    fun clearReply() {
        savedState.remove<String>(KEY_REPLY_ID)
        savedState.remove<String>(KEY_REPLY_AUTHOR)
        _state.update { it.copy(replyTo = null) }
    }

    private var stashed: Pair<String, ReplyTarget?>? = null

    fun startEdit(
        commentId: String,
        text: String,
        parent: String?,
        imageUuids: List<String>,
        onRequireLogin: () -> Unit,
        source: EditableText = EditableText.of(text),
    ) {
        if (!isLoggedIn()) {
            onRequireLogin()
            return
        }
        val current = _state.value
        if (current.sending) return
        if (current.editing == null) stashed = current.draft to current.replyTo
        _state.update {
            it.copy(
                draft = text,
                replyTo = null,
                editing = EditTarget(commentId, parent, imageUuids, source),
                editProblem = null,
                draftLoads = it.draftLoads + 1,
                focusRequests = it.focusRequests + 1,
            )
        }
    }

    fun cancelEdit() {
        if (_state.value.sending || _state.value.editing == null) return
        endEdit()
    }

    private fun endEdit() {
        val (draft, reply) = stashed ?: ("" to null)
        stashed = null
        _state.update { it.copy(draft = draft, replyTo = reply, editing = null, editProblem = null, sending = false, draftLoads = it.draftLoads + 1) }
    }

    private fun saveEdit(target: EditTarget, onRequireLogin: () -> Unit) {

        val text = target.source.toStored(MarkupSanitizer.normalise(_state.value.draft)).trim()
        _state.update { it.copy(sending = true, editProblem = null) }
        viewModelScope.launch {
            val result = posts.editComment(slug, target.commentId, text, target.parent, target.imageUuids)
            val error = (result as? ApiResult.Err)?.error
            when {
                result is ApiResult.Ok -> {
                    endEdit()
                    interactions.onOwnContentChanged(slug, OwnChange.CommentEdited)
                }
                error == ApiError.Unauthorized || error is ApiError.LoginFailed -> {
                    _state.update { it.copy(sending = false) }
                    onRequireLogin()
                }
                else -> _state.update { it.copy(sending = false, editProblem = error.toEditProblem()) }
            }
        }
    }

    fun send(onRequireLogin: () -> Unit) {
        if (!isLoggedIn()) {
            onRequireLogin()
            return
        }
        val current = _state.value
        if (!current.canSend) return
        current.editing?.let { return saveEdit(it, onRequireLogin) }
        val text = MarkupSanitizer.normalise(current.draft).trim()
        val parent = current.replyTo?.commentId
        _state.update { it.copy(sending = true) }
        viewModelScope.launch {
            when (val outcome = posts.createComment(slug, text, parent).toCreateOutcome()) {
                WriteOutcome.Done -> {
                    clearDraftAndReply()
                    interactions.onCommentPosted(slug)
                }
                WriteOutcome.LoginNeeded -> {
                    _state.update { it.copy(sending = false) }
                    onRequireLogin()
                }
                is WriteOutcome.Failed -> {
                    _state.update { it.copy(sending = false) }

                    val retry = if (outcome.reason == FailureReason.Network) null else SnackbarAction(SnackbarActionLabel.Retry) { send(onRequireLogin) }
                    interactions.announce(
                        SnackbarMessage(
                            text = SnackbarText.WriteFailed(WriteKind.Comment, outcome.reason, slug),
                            action = retry,
                            length = SnackbarLength.Long,
                        ),
                    )
                }
            }
        }
    }

    private fun clearDraftAndReply() {
        savedState.remove<String>(KEY_DRAFT)
        savedState.remove<String>(KEY_REPLY_ID)
        savedState.remove<String>(KEY_REPLY_AUTHOR)
        savedState.remove<Int>(KEY_SELECTION_START)
        savedState.remove<Int>(KEY_SELECTION_END)
        persist?.clear(commentDraftKey(slug))
        _state.update { it.copy(draft = "", replyTo = null, sending = false, draftResets = it.draftResets + 1) }
    }

    private fun restoredState(): CommentComposerUiState {
        val draft = savedState.get<Any?>(KEY_DRAFT) as? String ?: persist?.load(commentDraftKey(slug)) ?: ""
        val replyId = savedState.get<Any?>(KEY_REPLY_ID) as? String
        val replyAuthor = savedState.get<Any?>(KEY_REPLY_AUTHOR) as? String
        return CommentComposerUiState(
            mode = currentMode(),
            draft = draft,
            replyTo = if (replyId != null && replyAuthor != null) ReplyTarget(replyId, replyAuthor) else null,
        )
    }

    companion object {

        const val MAX_LENGTH = pl.hejtownik.core.markup.MarkupLimits.COMMENT

        const val MAX_SAVED_DRAFT = 20_000

        internal const val KEY_DRAFT = "comment_draft"
        internal const val KEY_REPLY_ID = "comment_reply_id"
        internal const val KEY_REPLY_AUTHOR = "comment_reply_author"
        internal const val KEY_SELECTION_START = "comment_selection_start"
        internal const val KEY_SELECTION_END = "comment_selection_end"
        internal const val KEY_PREVIEWING = "comment_previewing"
    }
}
