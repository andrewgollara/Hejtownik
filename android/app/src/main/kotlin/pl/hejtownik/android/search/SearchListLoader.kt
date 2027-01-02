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

data class ResultListState<R>(
    val items: List<R> = emptyList(),
    val loadState: FeedLoadState = FeedLoadState.Initial,
    val refreshing: Boolean = false,
    val appending: Boolean = false,
    val endReached: Boolean = false,
    val appendError: FeedError? = null,
    val refreshError: FeedError? = null,
)

class SearchListLoader<S, T, R>(
    private val scope: CoroutineScope,
    private val holder: MutableStateFlow<S>,
    private val read: (S) -> ResultListState<R>,
    private val write: (S, ResultListState<R>) -> S,
    private val queryFor: () -> String?,
    private val fetch: suspend (query: String, page: Int) -> ApiResult<Page<T>>,
    private val keyOf: (T) -> String,
    private val toUi: (T) -> R,
    private val accept: (T) -> Boolean = { true },
) {
    private val seen = HashSet<String>()
    private var nextPage = 1
    private var generation = 0
    private var firstPageJob: Job? = null
    private var appendJob: Job? = null

    private val list: ResultListState<R> get() = read(holder.value)

    private fun change(transform: (ResultListState<R>) -> ResultListState<R>) {
        holder.update { state -> write(state, transform(read(state))) }
    }

    fun clear() {
        appendJob?.cancel()
        firstPageJob?.cancel()
        generation++
        seen.clear()
        nextPage = 1
        change { ResultListState<R>() }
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
                ResultListState<R>()
            }
        }
        firstPageJob = scope.launch {
            when (val result = fetch(query, 1)) {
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
            when (val result = fetch(query, page)) {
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

    private fun showFirstPage(page: Page<T>) {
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

    private fun showNextPage(page: Page<T>, pageNumber: Int) {
        val added = mapNew(page)
        nextPage = pageNumber + 1
        change { it.copy(items = it.items + added, appending = false, endReached = endOf(page)) }
    }

    private fun mapNew(page: Page<T>): List<R> =
        page.items.filter { accept(it) && seen.add(keyOf(it)) }.map(toUi)

    private fun endOf(page: Page<T>): Boolean = !page.hasNext || page.items.isEmpty()
}
