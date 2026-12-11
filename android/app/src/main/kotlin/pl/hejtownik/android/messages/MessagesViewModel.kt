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
import pl.hejtownik.android.editor.KnownPeople
import pl.hejtownik.android.editor.noteUser
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.ConversationAction
import pl.hejtownik.android.interact.SnackbarAction
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.counterpart
import pl.hejtownik.core.repo.ConversationListStatus
import pl.hejtownik.core.repo.ConversationRepository
import java.time.ZoneId
import kotlin.time.Clock

data class MessagesUiState(
    val loggedIn: Boolean = false,
    val access: MessagingAccess = MessagingAccess.Unknown,
    val checking: Boolean = false,
    val probeError: FeedError? = null,
    val canRecheck: Boolean = false,
    val tab: ConversationListStatus = ConversationListStatus.Active,
    val query: String = "",
    val rows: List<ConversationRowUi> = emptyList(),
    val loadState: FeedLoadState = FeedLoadState.Initial,
    val refreshing: Boolean = false,
    val appending: Boolean = false,
    val endReached: Boolean = false,
    val appendError: FeedError? = null,
    val refreshError: FeedError? = null,
) {

    val verified: Boolean get() = access == MessagingAccess.Verified

    override fun toString(): String = "MessagesUiState(loggedIn=$loggedIn, access=$access, rows=${rows.size}, load=$loadState)"
}

class MessagesViewModel(
    private val conversations: ConversationRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
    private val unreadMessages: UnreadMessagesStore,
    private val accessStore: MessagingAccessStore,
    private val blocked: BlockedUsersStore,
    private val messages: SnackbarController,
    private val strings: MessageStrings,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val queryDebounceMillis: Long = QUERY_DEBOUNCE_MILLIS,
    private val pollIntervalMillis: Long = POLL_INTERVAL_MILLIS,

    private val seen: MessageSeen,
    private val knownPeople: KnownPeople = KnownPeople(),
) : ViewModel() {

    private var account: String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username

    private val _state = MutableStateFlow(MessagesUiState(loggedIn = account != null, access = accessStore.access.value))
    val state: StateFlow<MessagesUiState> = _state.asStateFlow()

    private var loaded: List<Conversation> = emptyList()

    private var nextOffset: Int? = 0

    private var firstPageCount = 0

    private var appliedQuery: String? = null
    private var generation = 0

    private var writesInFlight = 0
    private var changes = 0
    private var firstPageJob: Job? = null
    private var appendJob: Job? = null
    private var probeJob: Job? = null
    private var queryJob: Job? = null

    init {
        accessStore.bind(account)
        _state.update { it.copy(access = accessStore.access.value) }
        if (account != null) start()
        viewModelScope.launch {
            sessionManager.state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().drop(1).collect { user ->
                if (!user.equals(account, ignoreCase = true)) {
                    account = user
                    resetForAccount()
                    if (user != null) start()
                }
            }
        }

        viewModelScope.launch { blocked.names.collect { publish() } }
    }

    private fun start() {
        when {
            accessStore.access.value == MessagingAccess.Verified -> loadFirstPage(refreshing = false)

            accessStore.access.value == MessagingAccess.Unknown -> probe()
            else -> _state.update { it.copy(access = accessStore.access.value, canRecheck = canRecheckNow()) }
        }
    }

    private fun probe() {
        val askedFor = account ?: return
        val asked = generation
        probeJob?.cancel()
        _state.update { it.copy(checking = true, probeError = null) }
        probeJob = viewModelScope.launch {
            when (val result = conversations.checkAccess()) {
                is ApiResult.Ok -> if (asked == generation) {
                    accessStore.set(askedFor, result.value)
                    _state.update { it.copy(checking = false, access = accessStore.access.value, canRecheck = canRecheckNow()) }
                    if (result.value == MessagingAccess.Verified) loadFirstPage(refreshing = false)
                }
                is ApiResult.Err -> if (asked == generation) {
                    _state.update { it.copy(checking = false, probeError = result.error.toFeedError()) }
                }
            }
        }
    }

    private fun canRecheckNow(): Boolean = accessStore.access.value is MessagingAccess.NoAccess && accessStore.mayProbe()

    fun setTab(status: ConversationListStatus) {
        if (status == _state.value.tab) return
        _state.update { it.copy(tab = status) }
        if (_state.value.verified) loadFirstPage(refreshing = false)
    }

    fun setQuery(raw: String) {
        val text = raw.take(MAX_QUERY_CHARS)
        if (text == _state.value.query) return
        _state.update { it.copy(query = text) }
        queryJob?.cancel()
        val effective = text.trim().takeIf { it.length >= MIN_QUERY_CHARS }
        if (effective == appliedQuery) return
        queryJob = viewModelScope.launch {
            if (effective != null) delay(queryDebounceMillis)
            appliedQuery = effective
            if (_state.value.verified) loadFirstPage(refreshing = false)
        }
    }

    fun refresh() {
        if (!_state.value.loggedIn) return
        when {
            _state.value.verified -> loadFirstPage(refreshing = _state.value.rows.isNotEmpty())
            accessStore.mayProbe() -> probe()
            else -> _state.update { it.copy(canRecheck = canRecheckNow()) }
        }
    }

    fun retry() {
        val current = _state.value
        when {
            !current.verified -> refresh()
            current.loadState is FeedLoadState.Error -> loadFirstPage(refreshing = false)
            current.appendError != null -> {
                _state.update { it.copy(appendError = null) }
                loadNext()
            }
            current.refreshError != null -> loadFirstPage(refreshing = loaded.isNotEmpty())
        }
    }

    fun loadNext() {
        val current = _state.value
        val offset = nextOffset ?: return
        if (!current.verified || current.loadState != FeedLoadState.Content || current.appending || current.refreshing || current.appendError != null) return
        val asked = generation
        val status = current.tab
        _state.update { it.copy(appending = true) }
        appendJob = viewModelScope.launch {
            when (val result = conversations.list(status, appliedQuery, offset, PAGE_SIZE)) {
                is ApiResult.Ok -> if (asked == generation) {
                    val known = loaded.mapTo(HashSet()) { it.uuid }
                    loaded = loaded + result.value.items.filter { known.add(it.uuid) }.distinctBy { it.uuid }
                    nextOffset = result.value.nextOffset
                    _state.update { it.copy(appending = false, endReached = nextOffset == null) }
                    publish()
                }
                is ApiResult.Err -> if (asked == generation) _state.update { it.copy(appending = false, appendError = result.error.toFeedError()) }
            }
        }
    }

    private fun loadFirstPage(refreshing: Boolean) {
        val asked = ++generation
        appendJob?.cancel()
        firstPageJob?.cancel()
        val status = _state.value.tab
        if (refreshing) {
            _state.update { it.copy(refreshing = true, appending = false, appendError = null, refreshError = null) }
        } else {
            loaded = emptyList()
            nextOffset = 0
            firstPageCount = 0
            _state.update {
                it.copy(rows = emptyList(), loadState = FeedLoadState.Initial, refreshing = false, appending = false, endReached = false, appendError = null, refreshError = null)
            }
        }
        firstPageJob = viewModelScope.launch {
            when (val result = conversations.list(status, appliedQuery, 0, PAGE_SIZE)) {
                is ApiResult.Ok -> if (asked == generation) showFirstPage(result.value.items, result.value.nextOffset, quiet = false)
                is ApiResult.Err -> if (asked == generation) {
                    val kind = result.error.toFeedError()
                    _state.update {
                        if (loaded.isNotEmpty()) it.copy(refreshing = false, refreshError = kind) else it.copy(refreshing = false, loadState = FeedLoadState.Error(kind))
                    }
                }
            }
        }
    }

    private fun showFirstPage(items: List<Conversation>, next: Int?, quiet: Boolean) {
        val fresh = items.distinctBy { it.uuid }
        seen.listShown(account, fresh)
        if (quiet && loaded.isNotEmpty()) {
            val tail = loaded.drop(firstPageCount).filter { old -> fresh.none { it.uuid == old.uuid } }
            loaded = fresh + tail
        } else {
            loaded = fresh
            nextOffset = next
        }
        firstPageCount = fresh.size
        val rows = visibleRows()
        _state.update {
            it.copy(
                rows = rows,
                loadState = if (rows.isEmpty()) FeedLoadState.Empty else FeedLoadState.Content,
                refreshing = false,
                appending = false,
                appendError = null,
                refreshError = null,
                endReached = nextOffset == null,
            )
        }
    }

    suspend fun pollWhileShown() {
        val backoff = PollBackoff(pollIntervalMillis)
        while (true) {
            val failure = pollOnce()
            delay(if (failure == null) backoff.afterSuccess() else backoff.afterFailure(failure))
        }
    }

    private suspend fun pollOnce(): ApiError? {
        val current = _state.value
        if (!current.loggedIn || !current.verified || current.refreshing || current.appending) return null
        if (firstPageJob?.isActive == true || appendJob?.isActive == true) return null

        if (writesInFlight > 0) return null
        val asked = generation
        val changesAtStart = changes
        return when (val result = conversations.list(current.tab, appliedQuery, 0, PAGE_SIZE)) {
            is ApiResult.Ok -> {
                if (asked == generation && changesAtStart == changes && writesInFlight == 0) {
                    showFirstPage(result.value.items, result.value.nextOffset, quiet = true)
                }
                null
            }
            is ApiResult.Err -> result.error
        }
    }

    fun opened(uuid: String) {
        val row = loaded.firstOrNull { it.uuid == uuid } ?: return
        if (row.isRead) return
        loaded = loaded.map { if (it.uuid == uuid) it.copy(isRead = true) else it }
        unreadMessages.noteOpened(uuid)
        publish()
    }

    fun archive(uuid: String) {
        val (row, index) = takeOut(uuid) ?: return
        writing {
            when (conversations.archive(uuid)) {
                is ApiResult.Ok -> messages.show(SnackbarMessage(SnackbarText.ConversationArchived(uuid), SnackbarAction(SnackbarActionLabel.Undo) { undoArchive(uuid) }))
                is ApiResult.Err -> putBack(row, index, ConversationAction.Archive)
            }
        }
    }

    private fun writing(block: suspend () -> Unit) {
        writesInFlight++
        viewModelScope.launch {
            try {
                block()
            } finally {
                writesInFlight--
            }
        }
    }

    private fun undoArchive(uuid: String) {
        writing {
            when (conversations.unarchive(uuid)) {
                is ApiResult.Ok -> if (_state.value.verified) loadFirstPage(refreshing = loaded.isNotEmpty())
                is ApiResult.Err -> messages.show(SnackbarMessage(SnackbarText.ConversationActionFailed(ConversationAction.Unarchive, uuid)))
            }
        }
    }

    fun unarchive(uuid: String) {
        val (row, index) = takeOut(uuid) ?: return
        writing {
            if (conversations.unarchive(uuid) is ApiResult.Err) putBack(row, index, ConversationAction.Unarchive)
        }
    }

    fun delete(uuid: String) {
        val (row, index) = takeOut(uuid) ?: return
        writing {
            if (conversations.delete(uuid) is ApiResult.Err) putBack(row, index, ConversationAction.Delete)
        }
    }

    private fun takeOut(uuid: String): Pair<Conversation, Int>? {
        val index = loaded.indexOfFirst { it.uuid == uuid }
        if (index < 0) return null
        val row = loaded[index]
        changes++
        loaded = loaded.filterIndexed { i, _ -> i != index }
        if (index < firstPageCount) firstPageCount--
        publish()
        return row to index
    }

    private fun putBack(row: Conversation, index: Int, what: ConversationAction) {
        changes++
        if (loaded.none { it.uuid == row.uuid }) {
            loaded = loaded.toMutableList().apply { add(index.coerceAtMost(size), row) }
            firstPageCount++
        }
        publish()
        messages.show(SnackbarMessage(SnackbarText.ConversationActionFailed(what, row.uuid)))
    }

    private fun resetForAccount() {
        generation++
        firstPageJob?.cancel()
        appendJob?.cancel()
        probeJob?.cancel()
        queryJob?.cancel()
        loaded = emptyList()
        nextOffset = 0
        firstPageCount = 0
        appliedQuery = null
        accessStore.bind(account)
        _state.value = MessagesUiState(loggedIn = account != null, access = accessStore.access.value)
    }

    private fun me(): String = viewer.username.value ?: account.orEmpty()

    private fun visibleRows(): List<ConversationRowUi> {
        val me = me()
        val mapper = MessageMapper(me, clock.now(), zone(), strings)
        val visible = loaded.filter { conversation -> conversation.counterpart(me)?.username?.let { !blocked.isBlocked(it) } ?: true }
        visible.forEach { conversation -> conversation.counterpart(me)?.let(knownPeople::noteUser) }
        return visible
            .map(mapper::row)
    }

    private fun publish() {
        val rows = visibleRows()
        _state.update { current ->
            val load = when {
                current.loadState == FeedLoadState.Content && rows.isEmpty() -> FeedLoadState.Empty
                current.loadState == FeedLoadState.Empty && rows.isNotEmpty() -> FeedLoadState.Content
                else -> current.loadState
            }
            current.copy(rows = rows, loadState = load)
        }
    }

    companion object {
        const val PAGE_SIZE = 20
        const val QUERY_DEBOUNCE_MILLIS = 400L
        const val POLL_INTERVAL_MILLIS = 20_000L
        const val MIN_QUERY_CHARS = 2
        const val MAX_QUERY_CHARS = 100
    }
}
