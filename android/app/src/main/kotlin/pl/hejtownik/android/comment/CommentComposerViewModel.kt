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
import pl.hejtownik.android.image.isPickedImageModel
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.AttachmentStatus
import pl.hejtownik.android.newpost.ImageReadResult
import pl.hejtownik.android.newpost.PickedImageReader
import pl.hejtownik.android.newpost.PublishError
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.android.newpost.toUploadFailure
import pl.hejtownik.core.model.ReplyPlan
import pl.hejtownik.core.model.replyPlan
import pl.hejtownik.core.repo.UploadTarget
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
import pl.hejtownik.core.markup.QuoteReply
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.PostRepository

class CommentComposerViewModel(
    private val slug: String,
    private val posts: PostRepository,
    private val sessionManager: SessionManager,
    private val interactions: PostInteractions,
    private val savedState: SavedStateHandle,
    private val persist: DraftPersistence? = null,
    private val reader: PickedImageReader = NoImageReader,
) : ViewModel() {

    private var nextImageId = 0

    private var lateImages: List<String> = emptyList()

    private val _state = MutableStateFlow(restoredState())
    val state: StateFlow<CommentComposerUiState> = _state.asStateFlow()

    init {
        followWhoMayWrite()
        viewModelScope.launch {
            _state.map { it.sending }.distinctUntilChanged().collect { sending -> if (!sending) attachLateImages() }
        }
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

            var first = true
            sessionManager.state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().collect {
                if (first) first = false else dropAccountBound()
            }
        }
        viewModelScope.launch {
            interactions.store.state.map { it[slug]?.commentsEnabled }.distinctUntilChanged().collect { showMode() }
        }
    }

    private fun dropAccountBound() {
        stashed = null
        lateImages = emptyList()
        _state.update {
            it.copy(
                images = emptyList(),
                keptImages = emptyList(),
                imageProblem = null,
                editProblem = null,
                editing = null,
                draft = if (it.editing != null) "" else it.draft,
                draftLoads = if (it.editing != null) it.draftLoads + 1 else it.draftLoads,
                sending = false,
            )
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



    fun reply(commentId: String, authorName: String, onRequireLogin: () -> Unit, depth: Int = 0, threadRootId: String = commentId) {
        if (!isLoggedIn()) {
            onRequireLogin()
            return
        }
        if (!commentsEnabled() || _state.value.editing != null) return
        val target = replyTargetFor(commentId, authorName, depth, threadRootId)
        _state.update { it.copy(replyTo = target, focusRequests = it.focusRequests + 1) }
    }

    private fun replyTargetFor(commentId: String, authorName: String, depth: Int, threadRootId: String): ReplyTarget {
        val plan = replyPlan(commentId, authorName, depth, threadRootId)
        val mention = plan.mentionOf != null
        savedState[KEY_REPLY_ID] = commentId
        savedState[KEY_REPLY_AUTHOR] = authorName
        savedState[KEY_REPLY_PARENT] = plan.parent
        savedState[KEY_REPLY_MENTION] = mention
        return ReplyTarget(commentId, authorName, parentId = plan.parent, mention = mention)
    }

    fun quote(selected: String, authorName: String, commentId: String?, onRequireLogin: () -> Unit, depth: Int = 0, threadRootId: String? = commentId): Boolean {
        if (!isLoggedIn()) {
            onRequireLogin()
            return false
        }
        val current = _state.value
        if (!commentsEnabled() || current.editing != null || current.sending) return false

        val sendAddsMention = commentId != null && replyPlan(commentId, authorName, depth, threadRootId ?: commentId).mentionOf != null
        val own = authorName.equals((sessionManager.state.value as? SessionState.LoggedIn)?.username, ignoreCase = true)
        val named = Regex("(?<![\\p{L}\\p{N}_])@" + Regex.escape(authorName) + "(?![\\p{L}\\p{N}_])", RegexOption.IGNORE_CASE).containsMatchIn(current.draft)
        val mention = !own && !named && !(sendAddsMention && current.draft.isNotBlank())
        val quoted = QuoteReply.draftWith(current.draft, authorName, selected, mention = mention, limit = MAX_LENGTH) ?: return false
        val target = commentId?.let { replyTargetFor(it, authorName, depth, threadRootId ?: it) }

        if (commentId == null) clearSavedReply()
        savedState[KEY_DRAFT] = quoted.text.take(MAX_SAVED_DRAFT)
        savedState[KEY_SELECTION_START] = quoted.caret
        savedState[KEY_SELECTION_END] = quoted.caret
        persist?.save(commentDraftKey(slug), quoted.text)
        _state.update {
            it.copy(
                draft = quoted.text,
                replyTo = if (commentId == null) null else target ?: it.replyTo,
                editProblem = null,
                draftLoads = it.draftLoads + 1,
                focusRequests = it.focusRequests + 1,
            )
        }
        return true
    }

    fun clearReply() {
        clearSavedReply()
        _state.update { it.copy(replyTo = null) }
    }



    private class Stash(val draft: String, val reply: ReplyTarget?, val images: List<AttachedImage>)

    private var stashed: Stash? = null

    fun startEdit(
        commentId: String,
        text: String,
        parent: String?,
        imageUuids: List<String>,
        onRequireLogin: () -> Unit,
        source: EditableText = EditableText.of(text),
        keptImages: List<KeptImage> = imageUuids.map { KeptImage(it, null) },
        imagesUnknown: Boolean = false,
    ) {
        if (!isLoggedIn()) {
            onRequireLogin()
            return
        }
        val current = _state.value
        if (current.sending) return
        if (current.editing == null) stashed = Stash(current.draft, current.replyTo, current.images)
        _state.update {
            it.copy(
                draft = text,
                replyTo = null,
                editing = EditTarget(commentId, parent, imageUuids, source, imagesUnknown),
                editProblem = null,
                images = emptyList(),
                keptImages = if (imagesUnknown) emptyList() else keptImages,
                imageProblem = null,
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
        val kept = stashed
        stashed = null
        _state.update {
            it.copy(
                draft = kept?.draft ?: "",
                replyTo = kept?.reply,
                images = kept?.images ?: emptyList(),
                keptImages = emptyList(),
                imageProblem = null,
                editing = null,
                editProblem = null,
                sending = false,
                draftLoads = it.draftLoads + 1,
            )
        }
    }

    private fun saveEdit(target: EditTarget, onRequireLogin: () -> Unit) {

        val text = target.source.toStored(MarkupSanitizer.normalise(_state.value.draft)).trim()
        _state.update { it.copy(sending = true, editProblem = null, imageProblem = null) }
        viewModelScope.launch {
            val uploaded = uploadPictures(onRequireLogin) ?: return@launch
            val kept = _state.value.keptImages.map { it.uuid }



            val all = kept + uploaded
            val sendPictures = !target.imagesUnknown && (all.isNotEmpty() || target.imageUuids.isNotEmpty())
            val uuids = if (sendPictures) all else emptyList()
            val result = posts.editComment(slug, target.commentId, text, target.parent, uuids, replaceImages = sendPictures)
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
                refusedPictureOnly(result, text) -> Unit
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
        val reply = current.replyTo
        val typed = MarkupSanitizer.normalise(current.draft).trim()
        val text = if (reply != null && reply.mention) ReplyPlan(reply.parentId, reply.authorName).textFor(typed) else typed
        val parent = reply?.parentId
        _state.update { it.copy(sending = true, imageProblem = null) }
        viewModelScope.launch {
            val uploaded = uploadPictures(onRequireLogin) ?: return@launch
            val result = posts.createComment(slug, text, parent, uploaded)
            when (val outcome = result.toCreateOutcome()) {
                WriteOutcome.Done -> {
                    clearDraftAndReply()
                    interactions.onCommentPosted(slug)
                }
                WriteOutcome.LoginNeeded -> {
                    _state.update { it.copy(sending = false) }
                    onRequireLogin()
                }
                is WriteOutcome.Failed -> {
                    if (refusedPictureOnly(result, typed)) return@launch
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

    private fun clearSavedReply() {
        savedState.remove<String>(KEY_REPLY_ID)
        savedState.remove<String>(KEY_REPLY_AUTHOR)
        savedState.remove<String>(KEY_REPLY_PARENT)
        savedState.remove<Boolean>(KEY_REPLY_MENTION)
    }

    private fun clearDraftAndReply() {
        savedState.remove<String>(KEY_DRAFT)
        clearSavedReply()
        savedState.remove<Int>(KEY_SELECTION_START)
        savedState.remove<Int>(KEY_SELECTION_END)
        persist?.clear(commentDraftKey(slug))
        _state.update { it.copy(draft = "", replyTo = null, images = emptyList(), imageProblem = null, sending = false, draftResets = it.draftResets + 1) }
    }



    fun addImages(uris: List<String>) {
        val now = _state.value
        if (now.sending && now.mode == ComposerMode.Writing && now.editing?.imagesUnknown != true) {
            lateImages = (lateImages + uris).distinct().take(MAX_IMAGES)
            return
        }
        _state.update { current ->
            if (current.sending || current.mode != ComposerMode.Writing || current.editing?.imagesUnknown == true) return@update current
            val known = current.images.mapTo(HashSet()) { it.uri }
            val fresh = uris.filter { isPickedImageModel(it) && known.add(it) }.take((current.imageLimit - current.imageCount).coerceAtLeast(0))
            if (fresh.isEmpty()) current else current.copy(images = current.images + fresh.map { AttachedImage(id = nextImageId++, uri = it) }, imageProblem = null)
        }
    }

    private fun attachLateImages() {
        val late = lateImages
        if (late.isEmpty()) return
        lateImages = emptyList()
        addImages(late)
    }

    fun removeImage(id: Int) {
        _state.update { current ->
            if (current.sending || current.images.none { it.id == id }) current else current.copy(images = current.images.filterNot { it.id == id }, imageProblem = null)
        }
    }

    fun removeKeptImage(uuid: String) {
        _state.update { current ->
            if (current.sending || current.keptImages.none { it.uuid == uuid }) current else current.copy(keptImages = current.keptImages.filterNot { it.uuid == uuid }, imageProblem = null)
        }
    }

    private suspend fun uploadPictures(onRequireLogin: () -> Unit): List<String>? {
        for (picture in _state.value.images) {
            if (picture.status is AttachmentStatus.Uploaded) continue
            val image = when (val read = reader.read(picture.uri)) {
                is ImageReadResult.Ok -> read.image
                ImageReadResult.Unreadable -> return failPicture(picture.id, CommentImageProblem.Upload(UploadFailure.Unreadable), UploadFailure.Unreadable)
                ImageReadResult.TooLarge -> return failPicture(picture.id, CommentImageProblem.Upload(UploadFailure.TooLarge), UploadFailure.TooLarge)
            }
            if (image.mime.trim().lowercase() !in ACCEPTED_MIMES) return failPicture(picture.id, CommentImageProblem.UnsupportedType, UploadFailure.Rejected)
            _state.update { st -> st.copy(images = st.images.map { if (it.id == picture.id) it.copy(status = AttachmentStatus.Uploading) else it }) }
            when (val result = posts.uploadImage(image.bytes, image.filename, image.mime, UploadTarget.Comment)) {
                is ApiResult.Ok -> {
                    val uuid = result.value.uuid
                    if (uuid.isBlank()) return failPicture(picture.id, CommentImageProblem.Upload(UploadFailure.Unconfirmed), UploadFailure.Unconfirmed)
                    _state.update { st -> st.copy(images = st.images.map { if (it.id == picture.id) it.copy(status = AttachmentStatus.Uploaded(uuid)) else it }) }
                }
                is ApiResult.Err -> {
                    if (result.error == ApiError.Unauthorized || result.error is ApiError.LoginFailed) {
                        _state.update { st -> st.copy(sending = false, images = st.images.map { if (it.id == picture.id) it.copy(status = AttachmentStatus.Idle) else it }) }
                        onRequireLogin()
                        return null
                    }
                    val failure = result.error.toUploadFailure()
                    return failPicture(picture.id, CommentImageProblem.Upload(failure), failure)
                }
            }
        }
        return _state.value.images.mapNotNull { (it.status as? AttachmentStatus.Uploaded)?.uuid }
    }

    private fun refusedPictureOnly(result: ApiResult<*>, text: String): Boolean {
        val error = (result as? ApiResult.Err)?.error as? ApiError.Validation ?: return false
        if (text.isNotBlank() || _state.value.imageCount == 0) return false
        _state.update { it.copy(sending = false, imageProblem = CommentImageProblem.TextRequired(PublishError.boundDetail(error.detail))) }
        return true
    }

    private fun failPicture(id: Int, problem: CommentImageProblem, failure: UploadFailure): List<String>? {
        _state.update { st -> st.copy(sending = false, imageProblem = problem, images = st.images.map { if (it.id == id) it.copy(status = AttachmentStatus.Failed(failure)) else it }) }
        return null
    }



    private fun restoredState(): CommentComposerUiState {
        val draft = savedState.get<Any?>(KEY_DRAFT) as? String ?: persist?.load(commentDraftKey(slug)) ?: ""
        val replyId = savedState.get<Any?>(KEY_REPLY_ID) as? String
        val replyAuthor = savedState.get<Any?>(KEY_REPLY_AUTHOR) as? String
        val replyParent = savedState.get<Any?>(KEY_REPLY_PARENT) as? String ?: replyId
        val replyMention = savedState.get<Any?>(KEY_REPLY_MENTION) as? Boolean ?: false
        return CommentComposerUiState(
            mode = currentMode(),
            draft = draft,
            replyTo = if (replyId != null && replyAuthor != null) ReplyTarget(replyId, replyAuthor, parentId = replyParent ?: replyId, mention = replyMention) else null,
        )
    }

    companion object {
        const val MAX_LENGTH = pl.hejtownik.core.markup.MarkupLimits.COMMENT

        const val MAX_IMAGES = 3

        internal val ACCEPTED_MIMES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif")

        const val MAX_SAVED_DRAFT = 20_000

        internal const val KEY_DRAFT = "comment_draft"
        internal const val KEY_REPLY_ID = "comment_reply_id"
        internal const val KEY_REPLY_AUTHOR = "comment_reply_author"
        internal const val KEY_REPLY_PARENT = "comment_reply_parent"
        internal const val KEY_REPLY_MENTION = "comment_reply_mention"
        internal const val KEY_SELECTION_START = "comment_selection_start"
        internal const val KEY_SELECTION_END = "comment_selection_end"
        internal const val KEY_PREVIEWING = "comment_previewing"
    }
}

private object NoImageReader : PickedImageReader {
    override suspend fun read(uri: String): ImageReadResult = ImageReadResult.Unreadable
}
