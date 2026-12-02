package pl.hejtownik.android.users

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.search.UserResultUi
import pl.hejtownik.android.search.toUserResult
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.core.repo.UserSort

@Immutable
data class UsersDirectoryState(
    val sort: UserSort = UserSort.Followers,
    val ascending: Boolean = false,
    val query: String = "",
    val page: Int = 1,
    val users: List<UserResultUi> = emptyList(),
    val loadState: FeedLoadState = FeedLoadState.Initial,
    val loadingPage: Boolean = false,
    val pageError: FeedError? = null,
    val lastPage: Int? = null,
) {
    val hasPrevious: Boolean get() = page > 1

    val hasNext: Boolean
        get() = loadState == FeedLoadState.Content &&
            page < UsersDirectoryViewModel.MAX_RESULTS / UsersDirectoryViewModel.PAGE_SIZE &&
            (lastPage == null || page < lastPage)
}

class UsersDirectoryViewModel(
    private val users: UserRepository,
    private val savedState: SavedStateHandle,
    private val blocked: BlockedUsersStore = BlockedUsersStore(),
) : ViewModel() {

    private val _state = MutableStateFlow(restored())
    val state: StateFlow<UsersDirectoryState> = _state.asStateFlow()

    private var generation = 0
    private var job: Job? = null

    private var failedPage: Int? = null

    init {
        load(_state.value.page, keepPeople = false, debounce = false)
    }

    fun next() {
        val current = _state.value
        if (current.loadingPage || !current.hasNext) return
        goTo(current.page + 1)
    }

    fun previous() {
        val current = _state.value
        if (current.loadingPage || !current.hasPrevious) return
        goTo(current.page - 1)
    }

    private fun goTo(page: Int) {
        savedState[KEY_PAGE] = page
        load(page, keepPeople = true, debounce = false)
    }

    fun setSort(sort: UserSort) {
        val before = _state.value
        if (sort == before.sort) return
        val ascending = sort == UserSort.Name
        savedState[KEY_SORT] = sort.name
        savedState[KEY_ASCENDING] = ascending
        startOver { it.copy(sort = sort, ascending = ascending) }
    }

    fun setAscending(ascending: Boolean) {
        if (ascending == _state.value.ascending) return
        savedState[KEY_ASCENDING] = ascending
        startOver { it.copy(ascending = ascending) }
    }

    fun setQuery(text: String) {
        val clean = text.take(MAX_QUERY_LENGTH)
        if (clean == _state.value.query) return
        savedState[KEY_QUERY] = clean
        _state.update { it.copy(query = clean, page = 1, lastPage = null) }
        savedState[KEY_PAGE] = 1
        load(1, keepPeople = true, debounce = true)
    }

    fun retry() {
        val current = _state.value
        if (current.loadState !is FeedLoadState.Error && current.pageError == null) return
        val page = failedPage ?: current.page
        load(page, keepPeople = current.users.isNotEmpty(), debounce = false)
    }

    private fun startOver(change: (UsersDirectoryState) -> UsersDirectoryState) {
        savedState[KEY_PAGE] = 1
        _state.update { change(it).copy(page = 1, lastPage = null) }
        load(1, keepPeople = false, debounce = false)
    }

    private fun load(page: Int, keepPeople: Boolean, debounce: Boolean) {
        job?.cancel()
        val requestGeneration = ++generation
        failedPage = null
        _state.update {
            if (keepPeople) {
                it.copy(loadingPage = true, pageError = null)
            } else {
                it.copy(users = emptyList(), loadState = FeedLoadState.Initial, loadingPage = true, pageError = null)
            }
        }
        val snapshot = _state.value
        job = viewModelScope.launch {
            if (debounce) delay(DEBOUNCE_MILLIS)
            val result = users.users(
                sort = snapshot.sort,
                ascending = snapshot.ascending,
                query = _state.value.query.trim().ifEmpty { null },
                page = page,
                pageSize = PAGE_SIZE,
            )
            if (requestGeneration != generation) return@launch
            when (result) {
                is ApiResult.Ok -> showPage(page, result.value.items)
                is ApiResult.Err -> showError(page, result.error)
            }
        }
    }

    private fun showPage(page: Int, items: List<UserProfile>) {
        val shown = items.filter { !blocked.isBlocked(it.username) }.map { it.toUserResult() }
        val received = items.size
        val short = received < PAGE_SIZE
        _state.update {
            it.copy(
                page = page,
                users = shown,
                loadState = if (received == 0) FeedLoadState.Empty else FeedLoadState.Content,
                loadingPage = false,
                pageError = null,
                lastPage = if (short) page else it.lastPage,
            )
        }
    }

    private fun showError(page: Int, error: ApiError) {
        val current = _state.value
        if (error == ApiError.NotFound && page > 1 && current.users.isNotEmpty()) {

            savedState[KEY_PAGE] = current.page
            _state.update { it.copy(loadingPage = false, lastPage = (page - 1)) }
            return
        }
        if (error == ApiError.NotFound && page > 1) {

            savedState[KEY_PAGE] = 1
            _state.update { it.copy(page = 1, lastPage = null) }
            load(1, keepPeople = false, debounce = false)
            return
        }
        val kind = error.toFeedError()
        failedPage = page
        _state.update {
            if (it.users.isNotEmpty()) {
                it.copy(loadingPage = false, pageError = kind)
            } else {
                it.copy(loadingPage = false, loadState = FeedLoadState.Error(kind))
            }
        }

        if (current.users.isNotEmpty()) savedState[KEY_PAGE] = current.page
    }

    private fun restored(): UsersDirectoryState {
        val sort = (savedState.get<Any?>(KEY_SORT) as? String)?.let { name -> UserSort.entries.firstOrNull { it.name == name } } ?: UserSort.Followers
        val ascending = savedState.get<Any?>(KEY_ASCENDING) as? Boolean ?: (sort == UserSort.Name)
        val page = (savedState.get<Any?>(KEY_PAGE) as? Int)?.coerceIn(1, MAX_RESULTS / PAGE_SIZE) ?: 1
        val query = (savedState.get<Any?>(KEY_QUERY) as? String).orEmpty().take(MAX_QUERY_LENGTH)
        return UsersDirectoryState(sort = sort, ascending = ascending, query = query, page = page)
    }

    companion object {

        const val PAGE_SIZE = 20

        const val DEBOUNCE_MILLIS = 400L

        const val MAX_RESULTS = 1000

        const val MAX_QUERY_LENGTH = 100

        private const val KEY_SORT = "users_sort"
        private const val KEY_ASCENDING = "users_ascending"
        private const val KEY_QUERY = "users_query"
        private const val KEY_PAGE = "users_page"
    }
}
