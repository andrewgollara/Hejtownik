package pl.hejtownik.android.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.FeedView
import pl.hejtownik.android.feed.PostListLoader
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.repo.CommunityRepository
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.PostSearchQuery
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UserRepository
import java.time.ZoneId
import kotlin.time.Clock

class SearchViewModel(
    private val posts: PostRepository,
    users: UserRepository,
    communities: CommunityRepository,
    tags: TagRepository,
    private val sessionManager: SessionManager,
    interactions: PostInteractions,
    strings: FeedStrings,
    private val history: SearchHistoryStore,
    private val savedState: SavedStateHandle,
    private val contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    private val debounceMillis: Long = DEBOUNCE_MILLIS,
    clock: Clock = Clock.System,
    zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val blocked: BlockedUsersStore = BlockedUsersStore(),
) : ViewModel() {

    private val _state = MutableStateFlow(restoredState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var postsFor: String? = null
    private var usersFor: String? = null
    private var communitiesFor: String? = null
    private var tagsFor: String? = null
    private var pendingAsk: Job? = null

    private val postList = PostListLoader(
        scope = viewModelScope,
        posts = posts,
        sessionManager = sessionManager,
        interactions = interactions,
        strings = strings,
        clock = clock,
        zone = zone,
        holder = _state,
        read = { it.posts },
        write = { state, list -> state.copy(posts = list) },
        queryFor = ::postQuery,
        fetchPage = ::searchPage,
        canLoad = ::postsMayLoad,
        revealed = (savedState.get<Any?>(KEY_REVEALED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        onRevealedChanged = { savedState[KEY_REVEALED] = ArrayList(it) },
        blurNsfw = { contentPreferences.preferences.value.blurNsfw },
        blurChanges = contentPreferences.preferences.map { it.blurNsfw },
    )

    private val userList = UserSearchLoader(
        scope = viewModelScope,
        users = users,
        holder = _state,
        read = { it.users },
        write = { state, list -> state.copy(users = list) },
        queryFor = { _state.value.query.takeIf { it.isNotEmpty() } },
        pageSize = USER_PAGE_SIZE,
        isBlocked = blocked::isBlocked,
    )

    private val communityList = SearchListLoader(
        scope = viewModelScope,
        holder = _state,
        read = { it.communities },
        write = { state, list -> state.copy(communities = list) },
        queryFor = ::queryForLists,
        fetch = { query, page -> communities.communities(query = query, page = page, pageSize = LIST_PAGE_SIZE) },
        keyOf = { it.slug.lowercase() },
        toUi = Community::toSearchResult,
    )

    private val tagList = SearchListLoader(
        scope = viewModelScope,
        holder = _state,
        read = { it.tags },
        write = { state, list -> state.copy(tags = list) },
        queryFor = ::queryForLists,
        fetch = { query, page -> tags.tags(query = query, page = page, pageSize = LIST_PAGE_SIZE) },
        keyOf = { it.name.lowercase() },
        toUi = Tag::toSearchResult,
    )

    init {

        postList.start()
        if (_state.value.tab != SearchTab.Posts) ensureLoaded(_state.value.tab)
        viewModelScope.launch { history.recent.collect { recent -> _state.update { it.copy(recent = recent) } } }
        startOverWhenTheContentSettingsChange()
    }

    private fun postsMayLoad(): Boolean {
        val current = _state.value
        val may = current.postsQueryLongEnough && current.tab == SearchTab.Posts && contentPreferences.preferences.value.settled
        postsFor = if (may) current.query else null
        return may
    }

    private fun postQuery(page: Int): FeedQuery {
        val query = FeedQuery(search = _state.value.query, page = page)

        return contentPreferences.preferences.value.shape(query, FeedView.Homepage)
    }

    private suspend fun searchPage(query: FeedQuery) = posts.searchPosts(
        PostSearchQuery(
            text = query.search.orEmpty(),
            page = query.page,
            showNsfw = query.showNsfw,
            showControversial = query.showControversial,
            showWarContent = query.showWarContent,
        ),
    )

    private fun queryForLists(): String? = _state.value.query.takeIf { it.length >= PostSearchQuery.MIN_LENGTH }



    fun onInputChange(raw: String) {
        val text = raw.take(RecentSearches.MAX_LENGTH)
        if (text == _state.value.input) return
        savedState[KEY_INPUT] = text
        _state.update { it.copy(input = text) }
        pendingAsk?.cancel()
        val query = RecentSearches.normalize(text)
        when {
            query == null -> applyQuery("")
            query == _state.value.query -> Unit
            else -> pendingAsk = viewModelScope.launch {
                delay(debounceMillis)
                applyQuery(query)
            }
        }
    }

    fun submit(raw: String = _state.value.input) {
        val text = raw.take(RecentSearches.MAX_LENGTH)
        pendingAsk?.cancel()
        if (text != _state.value.input) {
            savedState[KEY_INPUT] = text
            _state.update { it.copy(input = text) }
        }
        val query = RecentSearches.normalize(text) ?: return applyQuery("")
        history.remember(query)
        if (query == _state.value.query) retry() else applyQuery(query)
    }

    private fun applyQuery(query: String) {
        if (query == _state.value.query) return
        _state.update { it.copy(query = query) }
        postsFor = null
        usersFor = null
        communitiesFor = null
        tagsFor = null

        postList.clear()
        userList.clear()
        communityList.clear()
        tagList.clear()
        if (query.isNotEmpty()) ensureLoaded(_state.value.tab)
    }

    private fun ensureLoaded(tab: SearchTab) {
        val query = _state.value.query
        if (query.isEmpty()) return
        when (tab) {
            SearchTab.Posts -> if (postsFor != query) postList.loadFirstPage(refreshing = false)
            SearchTab.Users -> if (usersFor != query) {
                usersFor = query
                userList.loadFirstPage(refreshing = false)
            }
            SearchTab.Communities -> if (communitiesFor != query) {
                communitiesFor = query
                communityList.loadFirstPage(refreshing = false)
            }
            SearchTab.Tags -> if (tagsFor != query) {
                tagsFor = query
                tagList.loadFirstPage(refreshing = false)
            }
        }
    }

    fun selectTab(tab: SearchTab) {
        if (tab == _state.value.tab) return
        savedState[KEY_TAB] = tab.name
        _state.update { it.copy(tab = tab) }
        ensureLoaded(tab)
    }

    private fun startOverWhenTheContentSettingsChange() {
        var seen = contentPreferences.preferences.value
        viewModelScope.launch {
            contentPreferences.preferences.collect { now ->
                val before = seen
                seen = now
                if (now == before) return@collect

                val restChanged = now.affectingTheFeed().copy(postType = DefaultPostType.All) != before.affectingTheFeed().copy(postType = DefaultPostType.All)

                if ((now.settled != before.settled || restChanged) && _state.value.hasQuery && _state.value.tab == SearchTab.Posts) {
                    val current = _state.value.posts
                    postList.loadFirstPage(refreshing = current.loadState == FeedLoadState.Content && current.items.isNotEmpty())
                }
            }
        }
    }



    fun refresh() = when (_state.value.tab) {
        SearchTab.Posts -> postList.refresh()
        SearchTab.Users -> userList.refresh()
        SearchTab.Communities -> communityList.refresh()
        SearchTab.Tags -> tagList.refresh()
    }

    fun loadNext() = when (_state.value.tab) {
        SearchTab.Posts -> postList.loadNext()
        SearchTab.Users -> userList.loadNext()
        SearchTab.Communities -> communityList.loadNext()
        SearchTab.Tags -> tagList.loadNext()
    }

    fun retry() = when (_state.value.tab) {
        SearchTab.Posts -> postList.retry()
        SearchTab.Users -> userList.retry()
        SearchTab.Communities -> communityList.retry()
        SearchTab.Tags -> tagList.retry()
    }

    fun relabel() = postList.relabel()

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) = postList.toggleLike(slug, wantsLiked, onRequireLogin)

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) = postList.toggleFavorite(slug, wantsFavorited, onRequireLogin)

    fun toggleFollow(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) = postList.toggleFollow(slug, wantsFollowed, onRequireLogin)

    fun reveal(slug: String) = postList.reveal(slug)



    fun onResultOpened() {
        _state.value.query.takeIf { it.isNotEmpty() }?.let(history::remember)
    }

    fun forgetRecent(query: String) = history.forget(query)

    fun clearRecent() = history.clear()



    private fun restoredState(): SearchUiState {
        val input = (savedState.get<Any?>(KEY_INPUT) as? String).orEmpty().take(RecentSearches.MAX_LENGTH)
        return SearchUiState(
            input = input,
            query = RecentSearches.normalize(input).orEmpty(),
            tab = SearchTab.fromSavedName(savedState.get<Any?>(KEY_TAB)),
            recent = history.recent.value,
        )
    }

    companion object {
        const val DEBOUNCE_MILLIS = 400L

        const val USER_PAGE_SIZE = 20

        const val LIST_PAGE_SIZE = 20

        internal const val KEY_INPUT = "search_input"
        internal const val KEY_TAB = "search_tab"
        internal const val KEY_REVEALED = "search_revealed"
    }
}
