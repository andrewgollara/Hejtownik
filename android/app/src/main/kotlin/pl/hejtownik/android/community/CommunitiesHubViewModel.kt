package pl.hejtownik.android.community

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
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
import pl.hejtownik.android.profile.AVATAR_MIN_WIDTH
import pl.hejtownik.android.profile.hejtoImageOrNull
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.repo.CommunityRepository
import pl.hejtownik.core.repo.CommunitySort

enum class CommunitiesTab { Mine, All }

@Immutable
data class CommunityRowUi(
    val slug: String,
    val name: String,
    val description: String?,
    val avatarUrl: String?,
    val members: Int,
    val posts: Int,
    val joined: Boolean,
)

internal fun Community.toRow() = CommunityRowUi(
    slug = slug,
    name = name.ifBlank { slug },
    description = description?.trim()?.takeIf { it.isNotEmpty() },
    avatarUrl = avatar?.bestFor(AVATAR_MIN_WIDTH)?.hejtoImageOrNull(),
    members = numMembers.coerceAtLeast(0),
    posts = numPosts.coerceAtLeast(0),
    joined = isMember,
)

@Immutable
data class CommunityListState(
    val rows: List<CommunityRowUi> = emptyList(),
    val loading: Boolean = true,
    val appending: Boolean = false,
    val endReached: Boolean = false,
    val error: FeedError? = null,
)

@Immutable
data class CommunitiesHubState(
    val tab: CommunitiesTab = CommunitiesTab.All,
    val query: String = "",
    val sort: CommunitySort = CommunitySort.MostPosts,

    val loggedIn: Boolean = false,
    val mine: CommunityListState = CommunityListState(),
    val all: CommunityListState = CommunityListState(),
) {
    val current: CommunityListState get() = if (tab == CommunitiesTab.Mine) mine else all
}

class CommunitiesHubViewModel(
    private val communities: CommunityRepository,
    private val sessionManager: SessionManager,
    private val localSettings: LocalSettingsStore,
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {

    private val _state = MutableStateFlow(initial())
    val state: StateFlow<CommunitiesHubState> = _state.asStateFlow()

    private val slots = mapOf(CommunitiesTab.All to Slot(CommunitiesTab.All), CommunitiesTab.Mine to Slot(CommunitiesTab.Mine))

    init {
        reloadAll(debounce = false)

        viewModelScope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().drop(1).collect { loggedIn ->
                _state.update { it.copy(loggedIn = loggedIn) }
                reloadAll(debounce = false)
            }
        }
    }

    fun selectTab(tab: CommunitiesTab) {
        if (tab == _state.value.tab) return
        savedState[KEY_TAB] = tab.name
        _state.update { it.copy(tab = tab) }
    }

    fun setSort(sort: CommunitySort) {
        if (sort == _state.value.sort) return
        localSettings.update { it.copy(communitySort = sort) }
        _state.update { it.copy(sort = sort) }
        reloadAll(debounce = false)
    }

    fun setQuery(text: String) {
        val clean = text.take(MAX_QUERY_LENGTH)
        if (clean == _state.value.query) return
        savedState[KEY_QUERY] = clean
        _state.update { it.copy(query = clean) }
        reloadAll(debounce = clean.isNotBlank())
    }

    fun loadMore() = slots.getValue(_state.value.tab).loadMore()

    fun reload() = reloadAll(debounce = false)

    fun retry() {
        val slot = slots.getValue(_state.value.tab)
        if (_state.value.current.error != null) slot.retry()
    }

    private fun reloadAll(debounce: Boolean) {
        slots.getValue(CommunitiesTab.All).reload(debounce)
        slots.getValue(CommunitiesTab.Mine).reload(debounce)
    }

    private fun initial() = CommunitiesHubState(
        tab = (savedState.get<Any?>(KEY_TAB) as? String)?.let { name -> CommunitiesTab.entries.firstOrNull { it.name == name } } ?: CommunitiesTab.All,
        query = (savedState.get<Any?>(KEY_QUERY) as? String).orEmpty().take(MAX_QUERY_LENGTH),
        sort = localSettings.settings.value.communitySort,
        loggedIn = sessionManager.state.value is SessionState.LoggedIn,
    )

    private inner class Slot(private val tab: CommunitiesTab) {
        private var generation = 0
        private var nextPage = 1
        private var job: Job? = null

        private fun change(transform: (CommunityListState) -> CommunityListState) {
            _state.update { if (tab == CommunitiesTab.Mine) it.copy(mine = transform(it.mine)) else it.copy(all = transform(it.all)) }
        }

        private fun list() = if (tab == CommunitiesTab.Mine) _state.value.mine else _state.value.all

        private fun asks() = tab == CommunitiesTab.All || _state.value.loggedIn

        private fun query() = _state.value.query.trim().ifEmpty { null }

        fun reload(debounce: Boolean) {
            job?.cancel()
            val mine = generation + 1
            generation = mine
            if (!asks()) {
                change { CommunityListState(loading = false, endReached = true) }
                return
            }

            change { it.copy(loading = true, appending = false, endReached = false, error = null) }
            job = viewModelScope.launch {
                if (debounce) delay(DEBOUNCE_MILLIS)
                when (val result = fetch(page = 1)) {
                    is ApiResult.Ok -> if (mine == generation) {
                        nextPage = 2
                        val page = result.value
                        change {
                            CommunityListState(rows = page.items.toRows(), loading = false, endReached = page.items.isEmpty() || !page.hasNext)
                        }
                    }

                    is ApiResult.Err -> if (mine == generation) change { CommunityListState(loading = false, error = result.error.toFeedError()) }
                }
            }
        }

        fun loadMore() {
            val current = list()
            if (!asks() || current.loading || current.appending || current.endReached || current.error != null || current.rows.isEmpty()) return
            val mine = generation
            val page = nextPage
            change { it.copy(appending = true) }
            job = viewModelScope.launch {
                when (val result = fetch(page)) {
                    is ApiResult.Ok -> if (mine == generation) {
                        nextPage = page + 1
                        val received = result.value
                        change { now ->
                            val known = now.rows.mapTo(HashSet()) { it.slug }
                            now.copy(
                                rows = now.rows + received.items.toRows().filter { known.add(it.slug) },
                                appending = false,
                                endReached = received.items.isEmpty() || !received.hasNext,
                            )
                        }
                    }
                    is ApiResult.Err -> if (mine == generation) change { it.copy(appending = false, error = result.error.toFeedError()) }
                }
            }
        }

        fun retry() {
            if (list().rows.isEmpty()) {
                reload(debounce = false)
            } else {
                change { it.copy(error = null) }
                loadMore()
            }
        }

        private suspend fun fetch(page: Int) = communities.communities(
            query = query(),
            onlyJoined = tab == CommunitiesTab.Mine,
            page = page,
            pageSize = PAGE_SIZE,
            sort = _state.value.sort,
        )

        private fun List<Community>.toRows() = map(Community::toRow).distinctBy { it.slug }
    }

    companion object {

        const val DEBOUNCE_MILLIS = 300L

        const val PAGE_SIZE = 20

        const val MAX_QUERY_LENGTH = 100

        private const val KEY_TAB = "communities_tab"
        private const val KEY_QUERY = "communities_query"
    }
}
