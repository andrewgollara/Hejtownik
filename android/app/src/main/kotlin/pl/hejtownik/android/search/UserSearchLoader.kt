package pl.hejtownik.android.search

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.UserRepository

data class UserListState(
    val items: List<UserResultUi> = emptyList(),
    val loadState: FeedLoadState = FeedLoadState.Initial,
    val refreshing: Boolean = false,
    val appending: Boolean = false,
    val endReached: Boolean = false,
    val appendError: FeedError? = null,
    val refreshError: FeedError? = null,
)

class UserSearchLoader<S>(
    private val scope: CoroutineScope,
    private val users: UserRepository,
    private val holder: MutableStateFlow<S>,
    private val read: (S) -> UserListState,
    private val write: (S, UserListState) -> S,
    private val queryFor: () -> String?,
    private val pageSize: Int,

    private val isBlocked: (String) -> Boolean = { false },
) {
    private val seen = HashSet<String>()
    private var nextPage = 1
    private var generation = 0
    private var firstPageJob: Job? = null
    private var appendJob: Job? = null

    private val list: UserListState get() = read(holder.value)

    private fun change(transform: (UserListState) -> UserListState) {
        holder.update { state -> write(state, transform(read(state))) }
    }

    fun clear() {
        appendJob?.cancel()
        firstPageJob?.cancel()
        generation++
        seen.clear()
        nextPage = 1
        change { UserListState() }
    }

    fun loadFirstPage(refreshing: Boolean) {
        val query = queryFor()
        if (query == null) {
            clear()
            return
        }
        appendJob?.cancel()
        firstPageJob?.cancel()
        val requestGeneration = ++generation
        change { current ->
            if (refreshing) {
                current.copy(refreshing = true, appending = false, appendError = null, refreshError = null)
            } else {
                UserListState()
            }
        }
        firstPageJob = scope.launch {
            when (val result = users.search(query, page = 1, pageSize = pageSize)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showFirstPage(result.value)
                is ApiResult.Err -> if (requestGeneration == generation) showFirstPageError(result.error)
            }
        }
    }

    fun refresh() {
        val current = list
        if (current.refreshing || current.loadState == FeedLoadState.Initial) return
        loadFirstPage(refreshing = true)
    }

    fun loadNext() {
        val current = list
        if (current.loadState != FeedLoadState.Content || current.endReached || current.appending ||
            current.refreshing || current.appendError != null
        ) {
            return
        }
        val query = queryFor() ?: return
        val requestGeneration = generation
        val page = nextPage
        change { it.copy(appending = true) }
        appendJob = scope.launch {
            when (val result = users.search(query, page = page, pageSize = pageSize)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showNextPage(result.value, page)
                is ApiResult.Err -> if (requestGeneration == generation) {
                    change { it.copy(appending = false, appendError = result.error.toFeedError()) }
                }
            }
        }
    }

    fun retry() {
        val current = list
        when {
            current.loadState is FeedLoadState.Error -> loadFirstPage(refreshing = false)
            current.appendError != null -> {
                change { it.copy(appendError = null) }
                loadNext()
            }
            current.refreshError != null -> refresh()
        }
    }

    private fun showFirstPage(page: Page<UserProfile>) {
        seen.clear()
        val items = mapNew(page)
        nextPage = 2
        change {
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

    private fun showFirstPageError(error: ApiError) {
        val kind = error.toFeedError()
        change {
            if (it.items.isNotEmpty()) it.copy(refreshing = false, refreshError = kind) else it.copy(refreshing = false, loadState = FeedLoadState.Error(kind))
        }
    }

    private fun showNextPage(page: Page<UserProfile>, pageNumber: Int) {
        val added = mapNew(page)
        nextPage = pageNumber + 1
        change { it.copy(items = it.items + added, appending = false, endReached = endOf(page)) }
    }

    private fun mapNew(page: Page<UserProfile>): List<UserResultUi> =
        page.items.filter { !isBlocked(it.username) && seen.add(it.username.lowercase()) }.map { it.toUserResult() }

    private fun endOf(page: Page<UserProfile>): Boolean = !page.hasNext || page.items.isEmpty()
}
