package pl.hejtownik.android.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.ConversationAction
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.RelationActions
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.interact.RelationSubject
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.userWrites
import pl.hejtownik.android.image.isPickedImageModel
import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.AttachmentStatus
import pl.hejtownik.android.newpost.ImageReadResult
import pl.hejtownik.android.newpost.PickedImageReader
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.android.newpost.toUploadFailure
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.profile.hejtoImageOrNull
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.OffsetPage
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationMessage
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.counterpart
import pl.hejtownik.core.repo.ConversationRepository
import pl.hejtownik.core.repo.MessagingOperation
import pl.hejtownik.core.repo.MessagingProblem
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.core.repo.toMessagingProblem
import java.time.ZoneId
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

sealed interface ConversationLoadState {
    data object Initial : ConversationLoadState
    data object Content : ConversationLoadState
    data object Missing : ConversationLoadState

    data object AccessRequired : ConversationLoadState
    data class Error(val kind: FeedError) : ConversationLoadState
}

enum class ComposerBlock { None, Archived, Blocked, Left }

data class ConversationUiState(
    val loadState: ConversationLoadState = ConversationLoadState.Initial,
    val title: String = "",
    val counterpart: String? = null,
    val avatarUrl: String? = null,
    val composerBlock: ComposerBlock = ComposerBlock.None,
    val items: List<ChatItem> = emptyList(),
    val hasOlder: Boolean = false,
    val loadingOlder: Boolean = false,
    val olderError: FeedError? = null,
    val draft: String = "",
    val draftVersion: Int = 0,
    val sending: Boolean = false,
    val sendProblem: MessagingProblem? = null,
    val images: List<AttachedImage> = emptyList(),
    val uploadFailure: UploadFailure? = null,
    val counterpartBlocked: Boolean = false,
    val finished: Boolean = false,
) {
    val canSend: Boolean get() = loadState == ConversationLoadState.Content && composerBlock == ComposerBlock.None && !sending && (draft.isNotBlank() || images.isNotEmpty())
    val canAttachMore: Boolean get() = images.size < ConversationViewModel.MAX_IMAGES && !sending

    override fun toString(): String = "ConversationUiState(load=$loadState, items=${items.size}, images=${images.size}, sending=$sending, block=$composerBlock)"
}

class ConversationViewModel(
    private val uuid: String,
    private val conversations: ConversationRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
    private val blocked: BlockedUsersStore,
    private val accessStore: MessagingAccessStore,
    private val unreadMessages: UnreadMessagesStore,
    private val users: UserRepository,
    private val runner: InteractionRunner,
    private val messages: SnackbarController,
    private val strings: MessageStrings,
    private val reader: PickedImageReader,
    private val uploader: ImageUploader,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val pollIntervalMillis: Long = POLL_INTERVAL_MILLIS,
    private val uptimeMillis: () -> Long = { pl.hejtownik.android.clock.uptimeMillis() },

    private val seen: MessageSeen,

    private val drafts: DraftStore,
) : ViewModel() {

    private var account: String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username

    private val _state = MutableStateFlow(ConversationUiState(finished = account == null, draft = if (account == null) "" else drafts.take(uuid).orEmpty()))
    val state: StateFlow<ConversationUiState> = _state.asStateFlow()

    private val serverMessages = LinkedHashMap<String, ConversationMessage>()
    private var total: Int? = null
    private var olderExhausted = false
    private val pending = ArrayList<PendingMessage>()
    private var conversation: Conversation? = null
    private var counterpartName: String? = null
    private var relation = RelationState()
    private var generation = 0
    private var counter = 0
    private var nextImageId = 0
    private val uploaded = HashMap<String, ImageRef>()
    private var lastMarkReadAt: Long? = null
    private var loadJob: Job? = null
    private var olderJob: Job? = null
    private var sendJob: Job? = null

    init {

        account?.let(accessStore::bind)
        if (account != null) open()
        viewModelScope.launch {
            sessionManager.state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().drop(1).collect { user ->
                if (!user.equals(account, ignoreCase = true)) endScreen()
            }
        }
    }

    private fun open() {
        if (accessStore.access.value != MessagingAccess.Verified) {

            _state.update { it.copy(loadState = ConversationLoadState.AccessRequired) }
            return
        }
        val asked = ++generation
        loadJob?.cancel()
        olderJob?.cancel()
        _state.update { it.copy(loadState = ConversationLoadState.Initial, olderError = null) }
        loadJob = viewModelScope.launch {
            when (val details = conversations.details(uuid, markAsRead = true)) {
                is ApiResult.Err -> if (asked == generation) failToLoad(details.error)
                is ApiResult.Ok -> {
                    if (asked != generation) return@launch
                    conversation = details.value
                    when (val page = conversations.messages(uuid, offset = 0, pageSize = PAGE_SIZE)) {
                        is ApiResult.Err -> if (asked == generation) failToLoad(page.error)
                        is ApiResult.Ok -> if (asked == generation) {
                            serverMessages.clear()
                            absorb(page.value)
                            learnCounterpart(details.value)
                            _state.update { it.copy(loadState = ConversationLoadState.Content) }
                            publish()
                        }
                    }
                }
            }
        }
    }

    private fun failToLoad(error: ApiError) {
        val load = when (error.toMessagingProblem(MessagingOperation.Open)) {
            MessagingProblem.Missing -> ConversationLoadState.Missing
            else -> ConversationLoadState.Error(error.toFeedError())
        }

        unreadMessages.undoOpened(uuid)
        _state.update { it.copy(loadState = load) }
    }

    fun retry() {
        val load = _state.value.loadState
        if (load is ConversationLoadState.Error || load == ConversationLoadState.AccessRequired) open() else loadOlder()
    }

    private fun learnCounterpart(details: Conversation) {
        val other = details.counterpart(me())
        val clean = other?.username?.let(::cleanUsernameOrNull)
        counterpartName = clean
        relation = relation.copy(blocked = clean?.let(blocked::isBlocked) ?: false)
        _state.update {
            it.copy(
                title = clean ?: other?.username?.let { name -> MessageText.inline(name, NAME_MAX_CHARS) }?.takeIf { name -> name.isNotEmpty() } ?: strings.unknownUser,
                counterpart = clean,
                avatarUrl = other?.avatar?.bestFor(AVATAR_MIN_WIDTH)?.hejtoImageOrNull(),
                counterpartBlocked = relation.blocked,
            )
        }
    }

    fun loadOlder() {
        val current = _state.value
        if (current.loadState != ConversationLoadState.Content || !current.hasOlder || current.loadingOlder) return
        val asked = generation
        _state.update { it.copy(loadingOlder = true, olderError = null) }
        olderJob = viewModelScope.launch {
            when (val page = conversations.messages(uuid, offset = serverMessages.size, pageSize = PAGE_SIZE)) {
                is ApiResult.Ok -> if (asked == generation) {
                    if (page.value.items.isEmpty()) olderExhausted = true
                    absorb(page.value)
                    _state.update { it.copy(loadingOlder = false) }
                    publish()
                }
                is ApiResult.Err -> if (asked == generation) _state.update { it.copy(loadingOlder = false, olderError = page.error.toFeedError()) }
            }
        }
    }

    suspend fun pollWhileShown() {
        val backoff = PollBackoff(pollIntervalMillis)
        var wait = pollIntervalMillis
        while (true) {
            delay(wait)
            val failure = pollOnce()
            wait = if (failure == null) backoff.afterSuccess() else backoff.afterFailure(failure)
        }
    }

    private suspend fun pollOnce(): ApiError? {
        val current = _state.value
        if (current.finished || current.loadState != ConversationLoadState.Content || current.loadingOlder) return null
        val asked = generation
        return when (val page = conversations.messages(uuid, offset = 0, pageSize = PAGE_SIZE)) {
            is ApiResult.Err -> page.error
            is ApiResult.Ok -> {
                if (asked != generation) return null
                val before = serverMessages.keys.toSet()
                absorb(page.value)
                publish()
                val newFromOther = page.value.items.any { it.uuid !in before && !isMine(it) }
                if (newFromOther) markReadAgain()
                null
            }
        }
    }

    private suspend fun markReadAgain() {
        val now = uptimeMillis()
        val last = lastMarkReadAt
        if (last != null && now - last < MARK_READ_EVERY_MILLIS) return
        lastMarkReadAt = now
        conversations.markRead(uuid)
    }

    private fun absorb(page: OffsetPage<ConversationMessage>) {
        for (message in page.items) serverMessages[message.uuid] = message
        total = page.total
    }

    fun setDraft(text: String) {
        val limited = text.take(MAX_DRAFT_CHARS)
        _state.update { if (it.draft == limited) it else it.copy(draft = limited) }
    }

    fun addImages(uris: List<String>) {
        _state.update { current ->
            if (current.sending) return@update current
            val known = current.images.mapTo(HashSet()) { it.uri }
            val fresh = uris.filter { isPickedImageModel(it) && known.add(it) }.take(MAX_IMAGES - current.images.size)
            if (fresh.isEmpty()) current else current.copy(images = current.images + fresh.map { AttachedImage(id = nextImageId++, uri = it) }, uploadFailure = null)
        }
    }

    fun removeImage(id: Int) {
        _state.update { current ->
            if (current.sending || current.images.none { it.id == id }) current else current.copy(images = current.images.filterNot { it.id == id }, uploadFailure = null)
        }
    }

    fun send() {
        val current = _state.value
        if (!current.canSend || sendJob?.isActive == true) return
        val text = current.draft.trim()
        if (text.isEmpty() && current.images.isEmpty()) return
        val message = PendingMessage("p${++counter}", text, clock.now(), PendingState.Sending, current.images)
        pending += message
        _state.update { it.copy(draft = "", draftVersion = it.draftVersion + 1, images = emptyList(), uploadFailure = null, sendProblem = null, sending = true) }
        publish()
        sendJob = viewModelScope.launch { attemptSend(message) }
    }

    fun retry(localId: String) {
        val message = pending.firstOrNull { it.localId == localId } ?: return
        val failed = message.state as? PendingState.Failed ?: return
        if (sendJob?.isActive == true) return
        replacePending(message, message.copy(state = PendingState.Sending))
        _state.update { it.copy(sending = true, sendProblem = null) }
        publish()
        sendJob = viewModelScope.launch {
            if (failed.outcomeUnknown) {
                when (val arrived = arrived(message)) {
                    true -> {
                        pending.removeAll { it.localId == localId }
                        _state.update { it.copy(sending = false) }
                        publish()
                        return@launch
                    }
                    null -> {

                        replacePending(message, message.copy(state = failed))
                        _state.update { it.copy(sending = false) }
                        publish()
                        return@launch
                    }
                    false -> Unit
                }
            }
            attemptSend(message.copy(state = PendingState.Sending))
        }
    }

    private suspend fun arrived(message: PendingMessage): Boolean? {
        val asked = generation
        val page = (conversations.messages(uuid, offset = 0, pageSize = PAGE_SIZE) as? ApiResult.Ok)?.value ?: return null
        if (asked != generation) return null
        absorb(page)
        val since = message.startedAt - RECONCILE_SKEW
        return page.items.any { it.createdAt?.let { created -> created >= since } == true && isMine(it) && it.content.trim() == message.text && it.attachments.map { a -> a.uuid }.toSet() == sentIds(message) }
    }

    private fun sentIds(message: PendingMessage): Set<String> = message.images.mapNotNull { (it.status as? AttachmentStatus.Uploaded)?.uuid }.toSet()

    private suspend fun attemptSend(start: PendingMessage) {
        val asked = generation
        val message = uploadPictures(start, asked) ?: return
        val pictures = message.images.mapNotNull { (it.status as? AttachmentStatus.Uploaded)?.uuid }
        when (val result = conversations.send(uuid, message.text, pictures)) {
            is ApiResult.Ok -> {
                if (asked != generation) return

                val page = (conversations.messages(uuid, offset = 0, pageSize = PAGE_SIZE) as? ApiResult.Ok)?.value
                if (asked != generation) return
                if (page != null) absorb(page)
                pending.removeAll { it.localId == message.localId }
                _state.update { it.copy(sending = false) }
                publish()
            }
            is ApiResult.Err -> if (asked == generation) failedSend(message, result.error.toMessagingProblem(MessagingOperation.Send))
        }
    }

    private suspend fun uploadPictures(start: PendingMessage, asked: Int): PendingMessage? {
        var message = start
        for (picture in start.images) {
            if (picture.status is AttachmentStatus.Uploaded) continue
            val image = when (val read = reader.read(picture.uri)) {
                is ImageReadResult.Ok -> read.image
                ImageReadResult.Unreadable -> return failUpload(message, picture.id, UploadFailure.Unreadable, asked)
                ImageReadResult.TooLarge -> return failUpload(message, picture.id, UploadFailure.TooLarge, asked)
            }
            when (val result = uploader.upload(image.bytes, image.filename, image.mime)) {
                is ApiResult.Ok -> {
                    if (asked != generation) return null
                    val id = result.value.uuid
                    if (id.isBlank()) return failUpload(message, picture.id, UploadFailure.Unconfirmed, asked)
                    uploaded[id] = ImageRef(urls = result.value.urls, uuid = id, type = "image")
                    message = message.copy(images = message.images.map { if (it.id == picture.id) it.copy(status = AttachmentStatus.Uploaded(id)) else it })
                    replacePending(message, message)
                }
                is ApiResult.Err -> {
                    if (asked != generation) return null
                    if (result.error == ApiError.Unauthorized) {
                        failedSend(message, MessagingProblem.SignedOut)
                        return null
                    }
                    return failUpload(message, picture.id, result.error.toUploadFailure(), asked)
                }
            }
        }
        return message
    }

    private fun failUpload(message: PendingMessage, imageId: Int, failure: UploadFailure, asked: Int): PendingMessage? {
        if (asked != generation) return null
        val marked = message.images.map { if (it.id == imageId) it.copy(status = AttachmentStatus.Failed(failure)) else it }
        val problem = when (failure) {
            UploadFailure.Network -> MessagingProblem.Offline
            UploadFailure.Server -> MessagingProblem.Unavailable
            else -> MessagingProblem.Invalid("")
        }
        if (composerIsFree()) {
            pending.removeAll { it.localId == message.localId }
            _state.update { it.copy(sending = false, draft = message.text, draftVersion = it.draftVersion + 1, images = marked, uploadFailure = failure) }
        } else {
            replacePending(message, message.copy(state = PendingState.Failed(problem, outcomeUnknown = false, upload = failure), images = marked))
            _state.update { it.copy(sending = false, uploadFailure = failure) }
        }
        publish()
        return null
    }

    private fun composerIsFree(): Boolean = _state.value.draft.isBlank() && _state.value.images.isEmpty()

    private fun failedSend(message: PendingMessage, problem: MessagingProblem) {
        val unknownOutcome = problem == MessagingProblem.Offline || problem == MessagingProblem.Unavailable
        if (unknownOutcome) {
            replacePending(message, message.copy(state = PendingState.Failed(problem, outcomeUnknown = true)))
            _state.update { it.copy(sending = false) }
        } else if (composerIsFree()) {

            pending.removeAll { it.localId == message.localId }
            _state.update { it.copy(sending = false, draft = message.text, draftVersion = it.draftVersion + 1, images = message.images, sendProblem = problem) }
        } else {
            replacePending(message, message.copy(state = PendingState.Failed(problem, outcomeUnknown = false)))
            _state.update { it.copy(sending = false, sendProblem = problem) }
        }
        publish()
    }

    private fun replacePending(old: PendingMessage, new: PendingMessage) {
        val index = pending.indexOfFirst { it.localId == old.localId }
        if (index >= 0) pending[index] = new
    }

    fun deleteMessage(messageUuid: String) {
        val message = serverMessages[messageUuid] ?: return
        if (!isMine(message)) return
        viewModelScope.launch {
            when (conversations.deleteMessage(uuid, messageUuid)) {
                is ApiResult.Ok -> {
                    serverMessages.remove(messageUuid)
                    publish()
                }
                is ApiResult.Err -> messages.show(SnackbarMessage(SnackbarText.ConversationActionFailed(ConversationAction.DeleteMessage, messageUuid)))
            }
        }
    }

    fun archive() = changeArchived(archive = true)

    fun unarchive() = changeArchived(archive = false)

    private fun changeArchived(archive: Boolean) {
        viewModelScope.launch {
            val result = if (archive) conversations.archive(uuid) else conversations.unarchive(uuid)
            when (result) {
                is ApiResult.Ok -> {
                    conversation = conversation?.copy(status = if (archive) ConversationStatus.Archived else ConversationStatus.Active)
                    publish()
                }
                is ApiResult.Err -> messages.show(
                    SnackbarMessage(SnackbarText.ConversationActionFailed(if (archive) ConversationAction.Archive else ConversationAction.Unarchive, uuid)),
                )
            }
        }
    }

    fun deleteConversation() {
        viewModelScope.launch {
            when (conversations.delete(uuid)) {
                is ApiResult.Ok -> _state.update { it.copy(finished = true) }
                is ApiResult.Err -> messages.show(SnackbarMessage(SnackbarText.ConversationActionFailed(ConversationAction.Delete, uuid)))
            }
        }
    }

    fun blockCounterpart(onRequireLogin: () -> Unit) = toggleBlock(wantsBlocked = true, onRequireLogin)

    fun unblockCounterpart(onRequireLogin: () -> Unit) = toggleBlock(wantsBlocked = false, onRequireLogin)

    private fun toggleBlock(wantsBlocked: Boolean, onRequireLogin: () -> Unit) {
        val name = counterpartName ?: return
        val blockedGeneration = blocked.generation
        RelationActions(
            subject = RelationSubject.User,
            name = name,
            runner = runner,
            messages = messages,
            writes = userWrites(users, name),
            change = { transform ->
                relation = transform(relation)
                blocked.setIfCurrent(blockedGeneration, name, relation.blocked)
                _state.update { it.copy(counterpartBlocked = relation.blocked) }
            },
        ).toggleBlock(wantsBlocked, onRequireLogin)
    }

    private fun endScreen() {
        generation++
        loadJob?.cancel()
        olderJob?.cancel()
        sendJob?.cancel()
        serverMessages.clear()
        pending.clear()
        uploaded.clear()
        conversation = null
        _state.value = ConversationUiState(finished = true)
    }

    private fun me(): String = viewer.username.value ?: account.orEmpty()

    private fun isMine(message: ConversationMessage): Boolean = message.author?.username?.equals(me(), ignoreCase = true) == true

    private fun publish() {
        val mapper = MessageMapper(me(), clock.now(), zone(), strings)
        val items = mapper.chat(serverMessages.values.toList(), pending.toList(), uploaded)
        serverMessages.values.maxWithOrNull(compareBy<ConversationMessage> { it.createdAt })?.let { seen.messageShown(account, uuid, it.uuid) }
        val hasOlder = !olderExhausted && (total?.let { serverMessages.size < it } ?: true)
        val block = when (conversation?.status) {
            ConversationStatus.Archived -> ComposerBlock.Archived
            ConversationStatus.Blocked -> ComposerBlock.Blocked
            ConversationStatus.Left -> ComposerBlock.Left
            else -> ComposerBlock.None
        }
        _state.update { it.copy(items = items, hasOlder = hasOlder, composerBlock = block) }
    }

    companion object {
        const val PAGE_SIZE = 20
        const val POLL_INTERVAL_MILLIS = 10_000L
        const val MARK_READ_EVERY_MILLIS = 10_000L
        const val MAX_DRAFT_CHARS = 10_000

        const val MAX_IMAGES = 4
        private const val NAME_MAX_CHARS = 40
        private const val AVATAR_MIN_WIDTH = 150

        private val RECONCILE_SKEW = 2.minutes
    }
}
