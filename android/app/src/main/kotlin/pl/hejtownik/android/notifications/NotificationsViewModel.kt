package pl.hejtownik.android.notifications

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.formatRelativeTime
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.SnackbarAction
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarLength
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.interact.WriteOutcome
import pl.hejtownik.android.interact.toCreateOutcome
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Notification
import pl.hejtownik.core.repo.NotificationRepository
import pl.hejtownik.core.repo.NotificationScope
import java.time.ZoneId
import kotlin.time.Clock

data class NotificationsUiState(
    val loggedIn: Boolean = false,
    val scope: NotificationScope = NotificationScope.My,
    val items: List<NotificationItem> = emptyList(),
    val loadState: FeedLoadState = FeedLoadState.Initial,
    val refreshing: Boolean = false,
    val appending: Boolean = false,
    val endReached: Boolean = false,
    val appendError: FeedError? = null,
    val refreshError: FeedError? = null,
    val markingRead: Boolean = false,
) {
    val hasUnread: Boolean get() = items.any { it.unread }

    fun canMarkAllRead(badgeCount: Int): Boolean = loggedIn && !markingRead && (hasUnread || badgeCount > 0)

    fun showsMarkAllRead(badgeCount: Int): Boolean = loggedIn && (items.isNotEmpty() || badgeCount > 0)
}

class NotificationsViewModel(
    private val notifications: NotificationRepository,
    private val sessionManager: SessionManager,
    private val unread: UnreadNotificationsStore,
    private val unreadCount: UnreadCountRefresher,
    private val messages: SnackbarController,
    private val strings: NotificationStrings,
    private val savedState: SavedStateHandle,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val pollIntervalMillis: Long = POLL_INTERVAL_MILLIS,
    private val uptimeMillis: () -> Long = { pl.hejtownik.android.clock.uptimeMillis() },
    private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val _state = MutableStateFlow(
        NotificationsUiState(loggedIn = sessionManager.state.value is SessionState.LoggedIn, scope = restoredScope()),
    )
    val state: StateFlow<NotificationsUiState> = _state.asStateFlow()

    private val seen = HashSet<String>()
    private var nextPage = 1
    private var generation = 0
    private var firstPageJob: Job? = null
    private var appendJob: Job? = null

    private val marking = HashSet<String>()

    private val readLocally = HashMap<String, Int>()

    private val pendingSwipes = HashMap<String, PendingSwipe>()

    private class PendingSwipe(val message: SnackbarMessage, val badgeDrop: Int) {
        lateinit var waiting: Job
    }

    private fun dropPendingSwipes() {
        val dropped = pendingSwipes.values.toList()
        pendingSwipes.clear()
        for (swipe in dropped) {
            swipe.waiting.cancel()
            messages.withdraw(swipe.message)
        }
    }

    private var markedAll = 0

    private var lastLoadedAt: Long? = null

    init {
        if (_state.value.loggedIn) loadFirstPage(refreshing = false)
        reloadWhenTheSessionChanges()
    }



    private fun reloadWhenTheSessionChanges() {

        var shownForLoggedIn = _state.value.loggedIn
        viewModelScope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                if (loggedIn != shownForLoggedIn) {
                    shownForLoggedIn = loggedIn
                    if (loggedIn) {
                        _state.update { it.copy(loggedIn = true) }
                        loadFirstPage(refreshing = false)
                    } else {
                        resetForGuest()
                    }
                }
            }
        }
    }

    private fun resetForGuest() {
        appendJob?.cancel()
        firstPageJob?.cancel()
        generation++
        seen.clear()
        fallbackIds.clear()
        firstShape = null
        marking.clear()
        readLocally.clear()

        dropPendingSwipes()
        nextPage = 1
        lastLoadedAt = null
        _state.update { NotificationsUiState(loggedIn = false, scope = it.scope) }
    }

    private fun isLoggedIn() = sessionManager.state.value is SessionState.LoggedIn

    private fun currentUser(): String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username



    fun setScope(scope: NotificationScope) {
        if (scope == _state.value.scope) return
        savedState[KEY_SCOPE] = scope.name
        _state.update { it.copy(scope = scope) }
        if (_state.value.loggedIn) loadFirstPage(refreshing = false)
    }

    fun refresh() {
        val current = _state.value
        if (!current.loggedIn || current.refreshing || current.loadState == FeedLoadState.Initial) return
        loadFirstPage(refreshing = true)
    }

    fun loadNext() {
        val current = _state.value
        if (!current.loggedIn || current.loadState != FeedLoadState.Content || current.endReached || current.appending ||
            current.refreshing || current.appendError != null
        ) {
            return
        }
        val requestGeneration = generation
        val page = nextPage
        val scope = current.scope
        val markedAllAtRequest = markedAll
        _state.update { it.copy(appending = true) }
        appendJob = viewModelScope.launch {
            when (val result = notifications.list(page = page, scope = scope, pageSize = PAGE_SIZE)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showNextPage(result.value, page, markedAllAtRequest)
                is ApiResult.Err -> if (requestGeneration == generation) {
                    _state.update { it.copy(appending = false, appendError = result.error.toFeedError()) }
                }
            }
        }
    }

    fun retry() {
        val current = _state.value
        when {
            current.loadState is FeedLoadState.Error -> loadFirstPage(refreshing = false)
            current.appendError != null -> {
                _state.update { it.copy(appendError = null) }
                loadNext()
            }
            current.refreshError != null -> refresh()
        }
    }

    private fun loadFirstPage(refreshing: Boolean) {
        appendJob?.cancel()
        firstPageJob?.cancel()
        val requestGeneration = ++generation
        val scope = _state.value.scope
        _state.update { current ->
            if (refreshing) {
                current.copy(refreshing = true, appending = false, appendError = null, refreshError = null)
            } else {
                current.copy(
                    items = emptyList(),
                    loadState = FeedLoadState.Initial,
                    refreshing = false,
                    appending = false,
                    endReached = false,
                    appendError = null,
                    refreshError = null,
                )
            }
        }
        val markedAllAtRequest = markedAll
        firstPageJob = viewModelScope.launch {
            when (val result = notifications.list(page = 1, scope = scope, pageSize = PAGE_SIZE)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showFirstPage(result.value, markedAllAtRequest)
                is ApiResult.Err -> if (requestGeneration == generation) showFirstPageError(result.error.toFeedError())
            }
        }
    }

    private val fallbackIds = HashSet<String>()

    private var firstShape: String? = null

    fun shapeReport(): String? = firstShape

    private fun showFirstPage(page: Page<Notification>, markedAllAtRequest: Int) {
        seen.clear()
        firstShape = describeShapes(page.items).takeIf { it.isNotEmpty() }
        var items = mapNew(page.items, markedAllAtRequest)
        fallbackIds.clear()
        if (_state.value.scope == NotificationScope.My && markedAll == markedAllAtRequest && marking.isEmpty() && readLocally.isEmpty()) {
            val shown = withBadgeFallback(items, unread.count.value)
            fallbackIds.addAll(shown.filterIndexed { i, row -> row.unread && !items[i].unread }.map { it.id })
            items = shown
        }
        nextPage = 2
        lastLoadedAt = uptimeMillis()
        _state.update {
            it.copy(
                items = items,
                loadState = if (items.isEmpty()) FeedLoadState.Empty else FeedLoadState.Content,
                refreshing = false,
                appending = false,
                endReached = endOf(page),
                appendError = null,
                refreshError = null,
            )
        }
    }

    private fun showFirstPageError(kind: FeedError) {
        lastLoadedAt = uptimeMillis()
        _state.update {
            if (it.items.isNotEmpty()) {

                it.copy(refreshing = false, refreshError = kind)
            } else {
                it.copy(refreshing = false, loadState = FeedLoadState.Error(kind))
            }
        }
    }

    private fun showNextPage(page: Page<Notification>, pageNumber: Int, markedAllAtRequest: Int) {
        val added = mapNew(page.items, markedAllAtRequest)
        nextPage = pageNumber + 1
        _state.update { it.copy(items = it.items + added, appending = false, endReached = endOf(page)) }
    }

    private fun mapNew(fetched: List<Notification>, markedAllAtRequest: Int): List<NotificationItem> {
        val now = clock.now()
        val zone = zone()
        return fetched.filter { seen.add(it.uuid) }.map { it.toItem(now, zone, strings).keepingLocalRead().readAfterMarkAll(markedAllAtRequest) }
    }

    private fun NotificationItem.keepingLocalRead(): NotificationItem {
        val readWith = readLocally[id] ?: return this
        if (!unread || groupCount > readWith) {
            readLocally.remove(id)
            return this
        }
        return copy(unread = false)
    }

    private fun NotificationItem.readAfterMarkAll(markedAllAtRequest: Int): NotificationItem =
        if (unread && markedAll != markedAllAtRequest) copy(unread = false) else this

    private fun endOf(page: Page<Notification>): Boolean = !page.hasNext || page.items.isEmpty()

    fun relabel() {
        val now = clock.now()
        val zone = zone()
        _state.update { current ->
            current.copy(
                items = current.items.map { item ->
                    val label = formatRelativeTime(item.createdAt, now, zone, strings)
                    val day = notificationDayOf(item.createdAt, now, zone)
                    if (label == item.timeLabel && day == item.day) item else item.copy(timeLabel = label, day = day)
                },
            )
        }
    }



    suspend fun pollWhileShown() {
        sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collectLatest { loggedIn ->
            if (!loggedIn) return@collectLatest
            while (true) {
                val last = lastLoadedAt
                val wait = if (last == null) pollIntervalMillis else last + pollIntervalMillis - uptimeMillis()
                if (wait > 0) delay(wait)
                quietRefresh()

                lastLoadedAt = uptimeMillis()
            }
        }
    }

    private suspend fun quietRefresh() {
        val current = _state.value
        val idle = current.loadState == FeedLoadState.Content || current.loadState == FeedLoadState.Empty
        if (!current.loggedIn || !idle || current.refreshing || current.appending) return
        val requestGeneration = generation
        val scope = current.scope
        val markedAllAtRequest = markedAll
        when (val result = notifications.list(page = 1, scope = scope, pageSize = PAGE_SIZE)) {
            is ApiResult.Ok -> if (requestGeneration == generation && _state.value.let { !it.refreshing && !it.appending }) merge(result.value, markedAllAtRequest)

            is ApiResult.Err -> Unit
        }
    }

    private fun merge(page: Page<Notification>, markedAllAtRequest: Int) {
        val now = clock.now()
        val zone = zone()
        val shownUnread = _state.value.items.filter { it.unread && it.id in fallbackIds }.mapTo(HashSet()) { it.id }
        val fresh = page.items.distinctBy { it.uuid }.map { it.toItem(now, zone, strings).keepingLocalRead().readAfterMarkAll(markedAllAtRequest) }
            .map { if (it.id in shownUnread && markedAll == markedAllAtRequest) it.copy(unread = true) else it }
        val freshIds = fresh.mapTo(HashSet()) { it.id }
        seen.addAll(freshIds)
        _state.update { current ->
            val items = fresh + current.items.filter { it.id !in freshIds }
            val wasEmpty = current.items.isEmpty()
            if (wasEmpty) nextPage = 2
            current.copy(
                items = items,
                loadState = if (items.isEmpty()) FeedLoadState.Empty else FeedLoadState.Content,
                endReached = if (wasEmpty) endOf(page) else current.endReached,
            )
        }
    }



    fun markRead(id: String) {
        if (!isLoggedIn()) return
        val row = _state.value.items.firstOrNull { it.id == id } ?: return
        if (!row.unread) return
        val owner = currentUser() ?: return
        setUnread(id, unread = false)
        unread.set(unread.count.value - 1)
        readLocally[id] = row.groupCount
        marking += id
        val markedAllBefore = markedAll
        val postSlug = (row.target as? NotificationTarget.Post)?.slug


        applicationScope.launch {






            if (postSlug != null && row.kind != NotificationKind.Post) {
                delay(POST_MARK_GRACE_MILLIS)


                if (currentUser() != owner || markedAll != markedAllBefore || id !in readLocally) {
                    marking -= id
                    return@launch
                }
            }
            sendRead(id, markedAllBefore, owner = owner, postSlug = postSlug)
        }
    }

    fun markReadWithUndo(id: String) {
        if (!isLoggedIn()) return
        val row = _state.value.items.firstOrNull { it.id == id } ?: return
        if (!row.unread || id in marking) return
        setUnread(id, unread = false)
        readLocally[id] = row.groupCount

        val badgeBefore = unread.count.value
        unread.set(badgeBefore - 1)
        val badgeDrop = badgeBefore - unread.count.value
        marking += id
        val markedAllBefore = markedAll
        val message = SnackbarMessage(
            text = SnackbarText.NotificationMarkedRead(id),
            action = SnackbarAction(SnackbarActionLabel.Undo) { undoSwipe(id) },
        )
        val postSlug = (row.target as? NotificationTarget.Post)?.slug
        val owner = currentUser() ?: return
        val swipe = PendingSwipe(message, badgeDrop)
        pendingSwipes[id] = swipe
        swipe.waiting = viewModelScope.launch {

            val shown = withTimeoutOrNull(UNDO_FALLBACK_MILLIS) { messages.current.first { it === message } } != null
            if (shown) messages.current.first { it !== message }

            delay(UNDO_GRACE_MILLIS)
            pendingSwipes.remove(id)

            applicationScope.launch { sendRead(id, markedAllBefore, owner, badgeDrop, postSlug) }
        }
        messages.show(message)
    }

    private fun undoSwipe(id: String) {
        val swipe = pendingSwipes.remove(id) ?: return
        swipe.waiting.cancel()
        marking -= id
        readLocally -= id
        setUnread(id, unread = true)
        unread.set(unread.count.value + swipe.badgeDrop)
    }

    internal fun flushPendingReads() {
        val ids = pendingSwipes.keys.toList()
        if (ids.isEmpty()) return
        dropPendingSwipes()
        applicationScope.launch {
            if (notifications.markRead(ids) is ApiResult.Ok) unreadCount.refresh()
        }
    }

    override fun onCleared() {
        flushPendingReads()
        super.onCleared()
    }

    private suspend fun sendRead(id: String, markedAllBefore: Int, owner: String, badgeDrop: Int = 1, postSlug: String? = null) {
        if (currentUser() != owner) {
            marking -= id
            return
        }
        var result = notifications.markRead(listOf(id))
        var outcome = result.toCreateOutcome()
        for (waitMillis in WRITE_RETRY_DELAYS_MILLIS) {
            if (outcome !is WriteOutcome.Failed || outcome.reason == FailureReason.Forbidden) break
            delay(waitMillis)
            if (currentUser() != owner || markedAll != markedAllBefore) break
            result = notifications.markRead(listOf(id))
            outcome = result.toCreateOutcome()
        }
        marking -= id
        if (outcome == WriteOutcome.Done) {
            if (currentUser() != owner) return

            unreadCount.refresh()
            if ((result as? ApiResult.Ok)?.value == 0) settleNothingMarked(id, markedAllBefore, owner, postSlug)
            return
        }
        if (markedAll != markedAllBefore || currentUser() != owner) return

        readLocally -= id
        setUnread(id, unread = true)
        unread.set(unread.count.value + badgeDrop)
        if (outcome is WriteOutcome.Failed) {
            messages.show(
                SnackbarMessage(
                    text = SnackbarText.WriteFailed(WriteKind.MarkRead, outcome.reason, ""),
                    action = SnackbarAction(SnackbarActionLabel.Retry) { markRead(id) },
                ),
            )
        }
    }

    private suspend fun settleNothingMarked(id: String, markedAllBefore: Int, owner: String, postSlug: String?) {
        if (!serverStillHoldsUnread(id, owner)) return
        if (markedAll != markedAllBefore || currentUser() != owner) return
        if (postSlug != null) {
            val viaPost = notifications.markPostRead(postSlug)
            if (viaPost is ApiResult.Ok && viaPost.value != 0) {
                unreadCount.refresh()
                return
            }
        }
        if (markedAll != markedAllBefore || currentUser() != owner) return
        readLocally -= id
        setUnread(id, unread = true)
        messages.show(SnackbarMessage(SnackbarText.WriteFailed(WriteKind.MarkRead, FailureReason.Other, "")))
    }

    private suspend fun serverStillHoldsUnread(id: String, owner: String): Boolean {
        val requestGeneration = generation
        val markedAllAtRequest = markedAll
        val result = notifications.list(page = 1, scope = _state.value.scope, pageSize = PAGE_SIZE) as? ApiResult.Ok ?: return false

        if (currentUser() != owner) return false
        val page = result.value
        val row = page.items.firstOrNull { it.uuid == id }?.toItem(clock.now(), zone(), strings)
        if (row?.unread == true) return true
        if (requestGeneration == generation && _state.value.let { it.loggedIn && !it.refreshing && !it.appending }) merge(page, markedAllAtRequest)
        return false
    }

    private fun setUnread(id: String, unread: Boolean) {
        _state.update { current ->
            current.copy(items = current.items.map { if (it.id == id && it.unread != unread) it.copy(unread = unread) else it })
        }
    }



    fun markAllRead(onRequireLogin: () -> Unit) {
        if (!isLoggedIn()) {
            onRequireLogin()
            return
        }
        if (_state.value.markingRead) return
        _state.update { it.copy(markingRead = true) }
        viewModelScope.launch {
            val outcome = notifications.markAllRead().toCreateOutcome()
            _state.update { it.copy(markingRead = false) }
            when (outcome) {
                WriteOutcome.Done -> {

                    _state.value.items.filter { it.unread }.forEach { readLocally[it.id] = it.groupCount }
                    _state.update { current -> current.copy(items = current.items.map { it.copy(unread = false) }) }
                    markedAll++

                    marking -= pendingSwipes.keys
                    dropPendingSwipes()

                    unread.clear()
                    messages.show(SnackbarMessage(SnackbarText.NotificationsMarkedRead))
                }
                WriteOutcome.LoginNeeded -> onRequireLogin()
                is WriteOutcome.Failed -> messages.show(
                    SnackbarMessage(
                        text = SnackbarText.WriteFailed(WriteKind.MarkAllRead, outcome.reason, ""),
                        action = SnackbarAction(SnackbarActionLabel.Retry) { markAllRead(onRequireLogin) },
                        length = SnackbarLength.Long,
                    ),
                )
            }
        }
    }



    private fun restoredScope(): NotificationScope =
        (savedState.get<Any?>(KEY_SCOPE) as? String)?.let { saved -> NotificationScope.entries.firstOrNull { it.name == saved } }
            ?: NotificationScope.My

    companion object {
        const val PAGE_SIZE = 20

        const val POLL_INTERVAL_MILLIS = 60_000L

        const val UNDO_GRACE_MILLIS = 50L

        const val UNDO_FALLBACK_MILLIS = 30_000L

        const val POST_MARK_GRACE_MILLIS = 20_000L

        val WRITE_RETRY_DELAYS_MILLIS: List<Long> = listOf(2_000L, 5_000L)

        internal const val KEY_SCOPE = "notifications_scope"
    }
}
