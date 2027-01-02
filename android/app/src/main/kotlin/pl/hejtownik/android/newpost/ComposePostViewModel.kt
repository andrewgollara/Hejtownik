package pl.hejtownik.android.newpost

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.community.decodePick
import pl.hejtownik.android.community.encode
import pl.hejtownik.android.editor.DraftPersistence
import pl.hejtownik.android.editor.PostDraftFlags
import pl.hejtownik.android.editor.PostDrafts
import pl.hejtownik.android.editor.postDraftKey
import pl.hejtownik.android.editor.postDraftLinkKey
import pl.hejtownik.android.editor.postDraftFlagsKey
import pl.hejtownik.android.editor.postDraftTitleKey
import pl.hejtownik.android.editor.postEditDraftKey
import pl.hejtownik.android.editor.postEditTitleKey
import pl.hejtownik.android.image.isPickedImageModel
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.android.interact.WriteOutcome
import pl.hejtownik.android.interact.toCreateOutcome
import pl.hejtownik.android.owncontent.EditProblem
import pl.hejtownik.android.owncontent.toEditProblem
import pl.hejtownik.android.profile.hejtoImageOrNull
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.markup.MarkupLimits
import pl.hejtownik.core.markup.MarkupSanitizer
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.TagRef
import pl.hejtownik.core.repo.EditableText
import pl.hejtownik.core.repo.NewPoll
import pl.hejtownik.core.repo.NewPost
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UploadTarget
import pl.hejtownik.core.repo.asEditable
import pl.hejtownik.core.share.SharedPost

class ComposePostViewModel(
    private val posts: PostRepository,
    private val sessionManager: SessionManager,
    private val interactions: PostInteractions,
    private val reader: PickedImageReader,
    private val savedState: SavedStateHandle,
    private val localSettings: LocalSettingsStore,
    tags: TagRepository? = null,
    private val persist: DraftPersistence? = null,
    private val editSlug: String? = null,
    draft: String? = null,
    private val messages: SnackbarController? = null,
    shared: SharedPost? = null,
    fromShare: Boolean = false,
    private val onSharedSettled: () -> Unit = {},
) : ViewModel() {

    private val postDrafts: PostDrafts? = if (editSlug == null) persist?.let(::PostDrafts) else null

    private var sharedUnsaved: Boolean = savedState.get<Any?>(KEY_SHARED_UNSAVED) as? Boolean ?: false
    private var filling = false
    private var slotWritten: Boolean = savedState.get<Any?>(KEY_SLOT_WRITTEN) as? Boolean ?: false
    private var settleNotified = false

    private var draftId: String? = if (editSlug != null) null else resolveDraftId(draft, deferred = postDrafts != null && (shared != null || sharedUnsaved))

    private val _state = MutableStateFlow(
        if (editSlug != null) ComposePostUiState(editSlug = editSlug, phase = Phase.Loading) else restoredState().copy(draftsFull = persist != null && draftId == null && postDrafts?.freeId() == null),
    )
    val state: StateFlow<ComposePostUiState> = _state.asStateFlow()

    val emptyShare: Boolean = fromShare && shared == null && _state.value.let { it.text.isBlank() && it.title.isBlank() && it.link.isBlank() }

    private val _events = Channel<ComposePostEvent>(Channel.BUFFERED)
    val events: Flow<ComposePostEvent> = _events.receiveAsFlow()

    private var nextImageId = 0

    private var lateImages: List<String> = emptyList()

    private val textKey: String? get() = editSlug?.let(::postEditDraftKey) ?: draftId?.let(::postDraftKey)
    private val titleKey: String? get() = editSlug?.let(::postEditTitleKey) ?: draftId?.let(::postDraftTitleKey)

    private var opened: EditableText? = null
    private var editable: NewPost? = null
    private var tagsOutsideText: List<TagRef> = emptyList()

    private val suggester: TagSuggester? = tags?.let { repository -> TagSuggester(viewModelScope, repository) { isLoggedIn() } }

    init {
        suggester?.let { source ->
            viewModelScope.launch { source.suggestions.collect { offered -> _state.update { it.copy(tagSuggestions = offered) } } }
        }
        viewModelScope.launch {
            _state.map { it.phase }.distinctUntilChanged().collect { phase -> if (phase == Phase.Editing) attachLateImages() }
        }
        if (editSlug != null) loadPostToEdit(editSlug)
        if (editSlug == null && shared != null) fillFromShared(shared)
    }

    private fun fillFromShared(shared: SharedPost) {
        sharedUnsaved = true
        savedState[KEY_SHARED_UNSAVED] = true
        filling = true
        when (shared) {
            is SharedPost.Text -> changeText(shared.text, suggest = false)
            is SharedPost.Link -> {
                onKindChange(PostKind.Link)
                onLinkChange(shared.link)
                changeTitle(shared.title, suggest = false)
            }
        }
        filling = false
    }

    private fun commitShared() {
        if (!sharedUnsaved || filling) return
        sharedUnsaved = false
        savedState.remove<Boolean>(KEY_SHARED_UNSAVED)
        settle()
        if (draftId == null) draftId = postDrafts?.claim()?.also { savedState[KEY_DRAFT_ID] = it }
        val id = draftId
        if (id == null) {
            _state.update { it.copy(draftsFull = persist != null) }
            return
        }
        markSlotWritten()
        val current = _state.value
        persist?.save(postDraftKey(id), current.text)
        persist?.save(postDraftTitleKey(id), current.title)
        persist?.save(postDraftLinkKey(id), current.link)
        saveFlags()
    }

    fun releaseSlot() {
        if (sharedUnsaved) settle()
        draftId?.let { postDrafts?.release(it) }
    }

    private fun settle() {
        if (settleNotified) return
        settleNotified = true
        onSharedSettled()
    }

    private fun markSlotWritten() {
        if (slotWritten) return
        slotWritten = true
        savedState[KEY_SLOT_WRITTEN] = true
    }

    override fun onCleared() {
        releaseSlot()
    }



    fun retryLoad() {
        val slug = editSlug ?: return
        if (_state.value.loadProblem == null) return
        loadPostToEdit(slug)
    }

    private fun loadPostToEdit(slug: String) {
        _state.update { it.copy(phase = Phase.Loading, loadProblem = null) }
        viewModelScope.launch {
            when (val result = posts.post(slug)) {
                is ApiResult.Ok -> openForEdit(result.value)
                is ApiResult.Err -> _state.update { it.copy(loadProblem = result.error.toEditProblem()) }
            }
        }
    }

    private fun openForEdit(post: Post) {

        val text = EditableText.of(post.content.ifBlank { post.contentPlain })
        val body = post.asEditable(text.text, post.title)
        if (body == null) {
            _state.update { it.copy(loadProblem = EditProblem.NotAllowed) }
            return
        }
        opened = text
        editable = body
        tagsOutsideText = post.tags.filter { it.name.isNotBlank() && !text.text.contains("#${it.name}", ignoreCase = true) }
        val originalTitle = if (body is NewPost.Link) post.title else ""
        nextImageId = 0
        val pictures = post.images.sortedBy { it.position ?: Int.MAX_VALUE }.map { picture ->
            AttachedImage(id = nextImageId++, uri = picture.bestFor(THUMBNAIL_MIN_WIDTH)?.hejtoImageOrNull().orEmpty(), status = AttachmentStatus.Uploaded(picture.uuid.orEmpty()))
        }

        textKey?.let { key -> if (persist?.load(key) == text.text) persist.clear(key) }
        titleKey?.let { key -> if (persist?.load(key) == originalTitle) persist.clear(key) }
        val removed = (savedState.get<Any?>(KEY_REMOVED_IMAGES) as? List<*>).orEmpty().filterIsInstance<String>().toSet()
        _state.update {
            it.copy(
                phase = Phase.Editing,
                loadProblem = null,
                kind = if (body is NewPost.Link) PostKind.Link else PostKind.Discussion,
                text = savedState.get<Any?>(KEY_TEXT) as? String ?: textKey?.let { persist?.load(it) } ?: text.text,
                title = if (body is NewPost.Link) savedState.get<Any?>(KEY_TITLE) as? String ?: titleKey?.let { persist?.load(it) } ?: originalTitle else "",
                link = (body as? NewPost.Link)?.link.orEmpty(),
                nsfw = savedState.get<Any?>(KEY_NSFW) as? Boolean ?: post.nsfw,
                community = CommunityPick(slug = body.community, name = post.community?.name?.takeIf { name -> name.isNotBlank() } ?: body.community),
                images = pictures.filterNot { picture -> (picture.status as AttachmentStatus.Uploaded).uuid in removed },
                baseline = EditBaseline(text = text.text, title = originalTitle, nsfw = post.nsfw, imageIds = pictures.map(AttachedImage::id)),
            )
        }
    }

    private fun suggestTags() {
        val current = _state.value
        suggester?.onDraftChanged(
            title = if (current.kind == PostKind.Link) current.title else "",
            content = current.text,
            chosenTags = hashtagsIn(current.text),
        )
    }

    private val locked: Boolean get() = _state.value.phase != Phase.Editing

    private fun isLoggedIn(): Boolean = sessionManager.state.value is SessionState.LoggedIn



    fun onTextChange(text: String) = changeText(text, suggest = true)

    private fun changeText(text: String, suggest: Boolean) {
        if (locked || text == _state.value.text) return
        commitShared()

        savedState[KEY_TEXT] = text.take(MAX_SAVED_TEXT)
        saveDevice(textKey, text, _state.value.baseline?.text)
        _state.update { it.copy(text = text, error = null, fieldProblems = it.fieldProblems - ComposeField.Text) }
        saveFlags()
        if (suggest) suggestTags()
    }

    private fun saveDevice(key: String?, value: String, original: String?) {
        if (key == null || sharedUnsaved) return
        if (editSlug == null) markSlotWritten()
        if (original != null && value == original) persist?.clear(key) else persist?.save(key, value)
    }

    private fun saveFlags() {
        val id = draftId ?: return
        if (sharedUnsaved) return
        val current = _state.value
        val written = current.text.isNotBlank() || current.title.isNotBlank() || current.link.isNotBlank()
        val flags = PostDraftFlags(link = current.kind == PostKind.Link, nsfw = current.nsfw).encode()
        if (written && flags.isNotEmpty()) persist?.save(postDraftFlagsKey(id), flags) else persist?.clear(postDraftFlagsKey(id))
    }

    fun onSelectionChange(start: Int, end: Int) {
        savedState[KEY_SELECTION_START] = start
        savedState[KEY_SELECTION_END] = end
    }

    fun savedSelection(): Pair<Int, Int> {
        val length = _state.value.text.length
        return (savedState.get<Any?>(KEY_SELECTION_START) as? Int ?: length).coerceIn(0, length) to (savedState.get<Any?>(KEY_SELECTION_END) as? Int ?: length).coerceIn(0, length)
    }

    fun onPreviewingChange(previewing: Boolean) {
        savedState[KEY_PREVIEWING] = previewing
    }

    fun savedPreviewing(): Boolean = savedState.get<Any?>(KEY_PREVIEWING) as? Boolean ?: false

    fun onTitleChange(title: String) = changeTitle(title, suggest = true)

    private fun changeTitle(title: String, suggest: Boolean) {
        if (locked || title == _state.value.title) return
        commitShared()
        savedState[KEY_TITLE] = title.take(MAX_SAVED_FIELD)
        saveDevice(titleKey, title, _state.value.baseline?.title)
        _state.update { it.copy(title = title, error = null, fieldProblems = it.fieldProblems - ComposeField.Title) }
        saveFlags()
        if (suggest) suggestTags()
    }

    fun onLinkChange(link: String) {
        if (locked || editSlug != null || link == _state.value.link) return
        commitShared()
        savedState[KEY_LINK] = link.take(MAX_SAVED_FIELD)
        saveDevice(draftId?.let(::postDraftLinkKey), link, null)
        _state.update { it.copy(link = link, error = null, fieldProblems = it.fieldProblems - ComposeField.Link) }
        saveFlags()
    }

    fun onKindChange(kind: PostKind) {
        if (locked || editSlug != null || kind == _state.value.kind) return
        commitShared()
        savedState[KEY_KIND] = kind.stored
        _state.update { current ->


            val candidate = current.community ?: current.droppedCommunity
            val kept = candidate?.takeIf { it.accepts(kind.wire) }
            val dropped = if (kept == null) candidate else null
            if (kept?.slug != current.community?.slug) {
                if (kept == null) savedState.remove<String>(KEY_COMMUNITY) else savedState[KEY_COMMUNITY] = kept.encode()
            }
            current.copy(
                kind = kind,
                community = kept,
                droppedCommunity = dropped,
                offerToForgetCommunity = false,
                images = current.images.take(kind.maxImages),
                error = null,
                fieldProblems = emptyMap(),
            )
        }
        saveFlags()
    }

    fun onCommunityPicked(pick: CommunityPick) {
        if (locked || editSlug != null) return
        savedState[KEY_COMMUNITY] = pick.encode()
        _state.update {
            it.copy(community = pick, droppedCommunity = null, offerToForgetCommunity = false, error = null, fieldProblems = it.fieldProblems - ComposeField.Community)
        }
    }

    fun forgetCommunity() {
        val community = _state.value.community ?: return
        if (locked || editSlug != null) return
        localSettings.update { settings ->
            settings.copy(
                defaultCommunity = settings.defaultCommunity?.takeIf { it.slug != community.slug },
                recentCommunities = settings.recentCommunities.filter { it.slug != community.slug },
            )
        }
        savedState.remove<String>(KEY_COMMUNITY)
        _state.update { it.copy(community = null, offerToForgetCommunity = false, error = null, fieldProblems = it.fieldProblems - ComposeField.Community) }
    }

    fun onPollToggle(on: Boolean) {
        if (locked || editSlug != null || on == (_state.value.poll != null)) return
        val poll = if (on) PollDraft() else null
        savePoll(poll)
        _state.update { it.copy(poll = poll, error = null, fieldProblems = it.fieldProblems - ComposeField.Poll) }
    }

    fun onPollChange(poll: PollDraft) {
        if (locked || editSlug != null || _state.value.poll == null) return
        val kept = poll.copy(options = poll.options.take(NewPoll.MAX_OPTIONS))
        if (kept == _state.value.poll) return
        savePoll(kept)
        _state.update { it.copy(poll = kept, error = null, fieldProblems = it.fieldProblems - ComposeField.Poll) }
    }

    private fun savePoll(poll: PollDraft?) {
        if (poll == null) savedState.remove<ArrayList<String>>(KEY_POLL) else savedState[KEY_POLL] = ArrayList((listOf(poll.question) + poll.options).map { NewPoll.cut(it, MAX_SAVED_FIELD) })
    }

    fun onNsfwChange(nsfw: Boolean) {
        if (locked || nsfw == _state.value.nsfw) return
        commitShared()
        savedState[KEY_NSFW] = nsfw
        _state.update { it.copy(nsfw = nsfw, error = null) }
        saveFlags()
    }

    fun addImages(uris: List<String>) {
        if (locked) {
            lateImages = (lateImages + uris).distinct().take(MAX_IMAGES)
            return
        }
        _state.update { current ->
            val known = current.images.mapTo(HashSet()) { it.uri }
            val fresh = uris.filter { isPickedImageModel(it) && known.add(it) }.take(current.maxImages - current.images.size)
            if (fresh.isEmpty()) {
                current
            } else {
                current.copy(
                    images = current.images + fresh.map { AttachedImage(id = nextImageId++, uri = it) },
                    error = null,
                    fieldProblems = current.fieldProblems - ComposeField.Images,
                )
            }
        }
    }

    private fun attachLateImages() {
        val late = lateImages
        if (late.isEmpty()) return
        lateImages = emptyList()
        addImages(late)
    }

    fun removeImage(id: Int) {
        if (locked) return
        _state.update { current ->
            val picture = current.images.firstOrNull { it.id == id } ?: return@update current

            val had = current.baseline?.imageIds?.contains(id) == true
            val uuid = (picture.status as? AttachmentStatus.Uploaded)?.uuid
            if (had && uuid != null) savedState[KEY_REMOVED_IMAGES] = ArrayList((savedState.get<Any?>(KEY_REMOVED_IMAGES) as? List<*>).orEmpty().filterIsInstance<String>().plus(uuid).distinct())
            current.copy(images = current.images.filterNot { it.id == id }, error = null)
        }
    }



    fun publish(onRequireLogin: () -> Unit) {
        if (!isLoggedIn()) {
            onRequireLogin()
            return
        }
        if (!_state.value.canPublish) return
        val problems = validate(_state.value)
        if (problems.isNotEmpty()) {
            _state.update { it.copy(fieldProblems = problems, error = null) }
            return
        }
        _state.update { it.copy(phase = Phase.Publishing, error = null, fieldProblems = emptyMap()) }
        viewModelScope.launch {
            if (!uploadPictures(onRequireLogin)) return@launch
            sendPost(onRequireLogin)
        }
    }

    private suspend fun uploadPictures(onRequireLogin: () -> Unit): Boolean {
        for (picture in _state.value.images) {
            if (picture.status is AttachmentStatus.Uploaded) continue
            setStatus(picture.id, AttachmentStatus.Uploading)
            val read = reader.read(picture.uri)
            val ok = when (read) {
                is ImageReadResult.Ok -> read.image
                ImageReadResult.Unreadable -> return stop(picture.id, UploadFailure.Unreadable)
                ImageReadResult.TooLarge -> return stop(picture.id, UploadFailure.TooLarge)
            }
            when (val result = posts.uploadImage(ok.bytes, ok.filename, ok.mime, UploadTarget.Post)) {
                is ApiResult.Ok -> {
                    val uuid = result.value.uuid

                    if (uuid.isBlank()) return stop(picture.id, UploadFailure.Unconfirmed)
                    setStatus(picture.id, AttachmentStatus.Uploaded(uuid))
                }
                is ApiResult.Err -> {
                    val error = result.error
                    if (error == ApiError.Unauthorized || error is ApiError.LoginFailed) {
                        setStatus(picture.id, AttachmentStatus.Idle)
                        _state.update { it.copy(phase = Phase.Editing) }
                        onRequireLogin()
                        return false
                    }
                    return stop(picture.id, error.toUploadFailure())
                }
            }
        }
        return true
    }

    private fun stop(id: Int, failure: UploadFailure): Boolean {
        _state.update { current ->
            val number = current.images.indexOfFirst { it.id == id } + 1
            current.copy(
                images = current.images.map { if (it.id == id) it.copy(status = AttachmentStatus.Failed(failure)) else it },
                phase = Phase.Editing,
                error = PublishError.Image(number = number, failure = failure),
            )
        }
        return false
    }

    private fun validate(current: ComposePostUiState): Map<ComposeField, FieldProblem> = buildMap {
        val community = current.community
        if (community == null) {
            put(ComposeField.Community, FieldProblem.Required)
        } else if (!community.accepts(current.kind.wire)) {
            put(ComposeField.Community, FieldProblem.KindNotAccepted)
        }
        if (current.text.isBlank()) put(ComposeField.Text, FieldProblem.Required)
        if (current.offersPoll) current.poll?.toNewPoll()?.problem()?.let { put(ComposeField.Poll, FieldProblem.PollInvalid(it)) }
        if (current.kind == PostKind.Link) {
            val title = current.title.trim()
            when {
                title.isEmpty() -> put(ComposeField.Title, FieldProblem.Required)
                title.length < MIN_TITLE_LENGTH -> put(ComposeField.Title, FieldProblem.TitleTooShort)
                title.length > MAX_TITLE_LENGTH -> put(ComposeField.Title, FieldProblem.TitleTooLong)
            }
            when {
                current.link.isBlank() -> put(ComposeField.Link, FieldProblem.Required)
                !isWebAddress(current.link) -> put(ComposeField.Link, FieldProblem.InvalidUrl)
            }

            val pictureRequired = current.baseline?.imageIds?.isEmpty() != true
            if (pictureRequired && current.images.size != MAX_LINK_IMAGES) put(ComposeField.Images, FieldProblem.Required)
        }
    }

    private suspend fun sendPost(onRequireLogin: () -> Unit) {
        val current = _state.value
        val community = checkNotNull(current.community) { "validated before" }
        val uuids = current.images.mapNotNull { (it.status as? AttachmentStatus.Uploaded)?.uuid }
        val slug = current.editSlug
        val result = if (slug != null) posts.editPost(slug, editedBody(current, uuids)) else posts.createPost(newBody(current, community, uuids))
        when (val outcome = result.toCreateOutcome()) {
            WriteOutcome.Done -> {

                clearSavedDraft()
                if (slug != null) {
                    interactions.onOwnContentChanged(slug, OwnChange.PostEdited)
                } else {
                    localSettings.update { it.afterPostingIn(community) }
                    interactions.onPostPublished()
                }
                _events.trySend(ComposePostEvent.Close)
            }
            WriteOutcome.LoginNeeded -> {
                _state.update { it.copy(phase = Phase.Editing) }
                onRequireLogin()
            }
            is WriteOutcome.Failed -> {
                val failure = result as? ApiResult.Err
                _state.update { it.withRefusal(failure?.error, outcome.reason, failure?.detail) }
            }
        }
    }

    private fun editedBody(current: ComposePostUiState, uuids: List<String>): NewPost {
        val base = checkNotNull(editable) { "opened before" }
        val stored = EditableText.withMissingTags(opened?.toStored(MarkupSanitizer.normalise(current.text)) ?: current.text, tagsOutsideText).trim()
        return when (base) {
            is NewPost.Discussion -> base.copy(content = stored, imageUuids = uuids, nsfw = current.nsfw)
            is NewPost.Link -> base.copy(title = current.title.trim(), content = stored, imageUuids = uuids, nsfw = current.nsfw)
        }
    }

    private fun newBody(current: ComposePostUiState, community: CommunityPick, uuids: List<String>): NewPost {
        return when (current.kind) {
            PostKind.Discussion -> NewPost.Discussion(
                community = community.slug,
                content = MarkupSanitizer.normalise(current.text).trim(),
                imageUuids = uuids,
                nsfw = current.nsfw,
                poll = current.poll?.toNewPoll(),
            )
            PostKind.Link -> NewPost.Link(
                community = community.slug,
                title = current.title.trim(),
                link = current.link.trim(),
                content = MarkupSanitizer.normalise(current.text).trim(),
                imageUuids = uuids,
                nsfw = current.nsfw,
            )
        }
    }

    private fun ComposePostUiState.withRefusal(error: ApiError?, reason: FailureReason, serverNote: String?): ComposePostUiState {
        if (error == ApiError.NotFound && editSlug == null) {

            return copy(phase = Phase.Editing, error = null, fieldProblems = mapOf(ComposeField.Community to FieldProblem.CommunityNotFound), offerToForgetCommunity = isRemembered(community))
        }
        if (error !is ApiError.Validation) {
            val detail = serverNote?.let(PublishError::boundDetail).orEmpty()
            return copy(phase = Phase.Editing, error = PublishError.Failed(reason, detail))
        }
        val problems = LinkedHashMap<ComposeField, FieldProblem>()
        val unassigned = mutableListOf<String>()
        for ((key, messages) in error.fields) {
            val field = fieldOf(key)
            val detail = PublishError.boundDetail(messages.joinToString(" "))
            if (field == null) {
                if (detail.isNotEmpty()) unassigned += detail
            } else {
                problems[field] = FieldProblem.Server(detail)
            }
        }
        val banner = when {
            unassigned.isNotEmpty() -> PublishError.Rejected(PublishError.boundDetail(unassigned.joinToString(" ")))
            problems.isEmpty() -> PublishError.Rejected(PublishError.boundDetail(error.detail))
            else -> null
        }
        return copy(
            phase = Phase.Editing,
            error = banner,
            fieldProblems = problems,
            offerToForgetCommunity = problems.containsKey(ComposeField.Community) && isRemembered(community),
        )
    }

    private fun isRemembered(pick: CommunityPick?): Boolean {
        if (pick == null) return false
        val settings = localSettings.settings.value
        return settings.defaultCommunity?.slug == pick.slug || settings.recentCommunities.any { it.slug == pick.slug }
    }

    private fun fieldOf(key: String): ComposeField? {
        val name = key.lowercase().substringBefore('[').substringBefore('.')
        return when (name) {
            "community", "community_topic" -> ComposeField.Community
            "title" -> ComposeField.Title
            "link" -> ComposeField.Link
            "content" -> ComposeField.Text
            "images", "image" -> ComposeField.Images
            "poll" -> ComposeField.Poll
            else -> null
        }
    }

    private fun clearSavedDraft() {
        suggester?.clear()
        savedState.remove<String>(KEY_TEXT)
        savedState.remove<Boolean>(KEY_NSFW)
        savedState.remove<String>(KEY_KIND)
        savedState.remove<String>(KEY_TITLE)
        savedState.remove<String>(KEY_LINK)
        savedState.remove<String>(KEY_COMMUNITY)
        savedState.remove<Int>(KEY_SELECTION_START)
        savedState.remove<Int>(KEY_SELECTION_END)
        savedState.remove<List<String>>(KEY_REMOVED_IMAGES)
        savedState.remove<ArrayList<String>>(KEY_POLL)
        savedState.remove<Boolean>(KEY_SHARED_UNSAVED)
        sharedUnsaved = false
        if (editSlug != null) {
            textKey?.let { persist?.clear(it) }
            titleKey?.let { persist?.clear(it) }
        } else {
            if (slotWritten) draftId?.let { postDrafts?.clear(it) }
        }
    }

    private fun setStatus(id: Int, status: AttachmentStatus) {
        _state.update { current -> current.copy(images = current.images.map { if (it.id == id) it.copy(status = status) else it }) }
    }



    fun requestClose() {
        if (_state.value.phase == Phase.Publishing) return
        if (_state.value.hasDraft) {
            _state.update { it.copy(confirmingDiscard = true) }
        } else {

            if (editSlug != null) clearSavedDraft()
            _events.trySend(ComposePostEvent.Close)
        }
    }

    fun keepEditing() {
        _state.update { it.copy(confirmingDiscard = false) }
    }

    fun discard() {
        if (locked) return
        clearSavedDraft()
        if (editSlug == null) _state.value = ComposePostUiState(community = localSettings.settings.value.communityToPreselect(), draftsFull = _state.value.draftsFull) else _state.update { it.copy(confirmingDiscard = false) }
        _events.trySend(ComposePostEvent.Close)
    }



    private fun restoredState(): ComposePostUiState {
        val flags = PostDraftFlags.decode(stored(::postDraftFlagsKey))
        val kind = (savedState.get<Any?>(KEY_KIND) as? String)?.let(PostKind::fromStored) ?: if (flags.link) PostKind.Link else PostKind.Discussion


        val candidate = decodePick(savedState.get<Any?>(KEY_COMMUNITY) as? String) ?: localSettings.settings.value.communityToPreselect()
        val accepted = candidate?.takeIf { it.accepts(kind.wire) }
        return ComposePostUiState(
            text = savedState.get<Any?>(KEY_TEXT) as? String ?: stored(::postDraftKey) ?: "",
            nsfw = savedState.get<Any?>(KEY_NSFW) as? Boolean ?: flags.nsfw,
            kind = kind,
            title = savedState.get<Any?>(KEY_TITLE) as? String ?: stored(::postDraftTitleKey) ?: "",
            link = savedState.get<Any?>(KEY_LINK) as? String ?: stored(::postDraftLinkKey) ?: "",
            community = accepted,
            droppedCommunity = if (accepted == null) candidate else null,
            poll = (savedState.get<Any?>(KEY_POLL) as? List<*>)?.filterIsInstance<String>()?.takeIf { it.size >= 3 }?.let { PollDraft(it.first(), it.drop(1).take(NewPoll.MAX_OPTIONS)) },
        )
    }

    private fun stored(key: (String) -> String): String? = draftId?.let { id -> persist?.load(key(id)) }

    private fun resolveDraftId(requested: String?, deferred: Boolean): String? {
        postDrafts?.migrate()
        val kept = savedState.get<Any?>(KEY_DRAFT_ID) as? String
        val asked = requested?.takeIf { it.isNotBlank() }
        val drafts = postDrafts
        val id = when {
            drafts == null -> kept ?: asked ?: NO_STORE_SLOT
            deferred -> null
            kept != null -> if (slotWritten || !drafts.isTaken(kept)) kept.also { drafts.reserve(it) } else drafts.claim()
            asked != null -> asked.also { drafts.reserve(it); markSlotWritten() }
            else -> drafts.claim()
        }
        if (id != null) savedState[KEY_DRAFT_ID] = id else savedState.remove<String>(KEY_DRAFT_ID)
        return id
    }



    fun saveDraftAndClose() {
        val current = _state.value
        if (!current.canSaveDraft) return
        commitShared()
        val id = draftId ?: return
        saveDevice(postDraftKey(id), current.text, null)
        saveDevice(postDraftTitleKey(id), current.title, null)
        saveDevice(postDraftLinkKey(id), current.link, null)
        saveFlags()
        messages?.show(SnackbarMessage(SnackbarText.DraftSaved(withPictures = current.images.isNotEmpty())))
        _events.trySend(ComposePostEvent.Close)
    }

    companion object {
        const val MAX_IMAGES = 4

        const val MAX_LINK_IMAGES = 1

        const val MIN_TITLE_LENGTH = 3
        const val MAX_TITLE_LENGTH = 140

        const val MAX_SAVED_FIELD = 2_000

        const val MAX_LENGTH = MarkupLimits.POST

        const val MAX_SAVED_TEXT = 50_000

        internal const val KEY_TEXT = "post_draft_text"
        internal const val KEY_NSFW = "post_draft_nsfw"
        internal const val KEY_KIND = "post_draft_kind"
        internal const val KEY_TITLE = "post_draft_title"
        internal const val KEY_LINK = "post_draft_link"
        internal const val KEY_SELECTION_START = "post_selection_start"
        internal const val KEY_SELECTION_END = "post_selection_end"
        internal const val KEY_PREVIEWING = "post_previewing"
        internal const val KEY_DRAFT_ID = "post_draft_slot"
        internal const val KEY_SLOT_WRITTEN = "post_draft_slot_written"
        internal const val KEY_SHARED_UNSAVED = "post_draft_shared_unsaved"
        private const val NO_STORE_SLOT = "0"
        internal const val KEY_COMMUNITY = "post_draft_community"
        internal const val KEY_REMOVED_IMAGES = "post_edit_removed_images"
        internal const val KEY_POLL = "post_draft_poll"

        private const val THUMBNAIL_MIN_WIDTH = 200
    }
}
