package pl.hejtownik.android.community

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.FeedViewModel
import pl.hejtownik.android.feed.PostListLoader
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import pl.hejtownik.android.mute.MuteListStore
import pl.hejtownik.core.repo.PostRepository
import java.time.ZoneId
import kotlin.time.Clock

data class CommunityPostsState(
    val sort: FeedSort = DefaultSort,
    val period: Period = DefaultPeriod,
    val list: PostListState = PostListState(),
) {
    val showsPeriod: Boolean get() = sort != FeedSort.Newest

    companion object {
        val DefaultSort: FeedSort = FeedSort.Newest
        val DefaultPeriod: Period = Period.Hours24
    }
}

class CommunityPostsViewModel(
    private val slug: String,
    posts: PostRepository,
    sessionManager: SessionManager,
    interactions: PostInteractions,
    strings: FeedStrings,
    private val savedState: SavedStateHandle,
    contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    muteList: MuteListStore? = null,
    clock: Clock = Clock.System,
    zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {

    private val _state = MutableStateFlow(restored())
    val state: StateFlow<CommunityPostsState> = _state.asStateFlow()

    private val list = PostListLoader(
        scope = viewModelScope,
        posts = posts,
        sessionManager = sessionManager,
        interactions = interactions,
        strings = strings,
        clock = clock,
        zone = zone,
        holder = _state,
        read = { it.list },
        write = { state, list -> state.copy(list = list) },
        queryFor = ::queryFor,
        revealed = (savedState.get<Any?>(KEY_REVEALED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        onRevealedChanged = { savedState[KEY_REVEALED] = ArrayList(it) },
        blurNsfw = { contentPreferences.preferences.value.blurNsfw },
        blurChanges = contentPreferences.preferences.map { it.blurNsfw },
        mute = muteList,
        unmuted = (savedState.get<Any?>(KEY_UNMUTED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        onUnmutedChanged = { savedState[KEY_UNMUTED] = ArrayList(it) },
    )

    init {
        list.start()
    }

    private fun queryFor(page: Int): FeedQuery {
        val current = _state.value
        return FeedQuery(
            sort = current.sort,

            period = if (current.sort == FeedSort.Newest) Period.All else current.period,
            community = slug,
            page = page,
            pageSize = FeedViewModel.PAGE_SIZE,
        )
    }

    fun setSort(sort: FeedSort) {
        if (sort == _state.value.sort) return
        savedState[KEY_SORT] = sort.name
        _state.value = _state.value.copy(sort = sort)
        list.loadFirstPage(refreshing = false)
    }

    fun setPeriod(period: Period) {
        if (period == _state.value.period) return
        savedState[KEY_PERIOD] = period.name
        _state.value = _state.value.copy(period = period)
        if (_state.value.sort != FeedSort.Newest) list.loadFirstPage(refreshing = false)
    }

    fun refresh() = list.refresh()

    fun retry() = list.retry()

    fun loadNext() = list.loadNext()

    fun relabel() = list.relabel()

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) = list.toggleLike(slug, wantsLiked, onRequireLogin)

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) = list.toggleFavorite(slug, wantsFavorited, onRequireLogin)

    fun toggleFollowPost(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) = list.toggleFollow(slug, wantsFollowed, onRequireLogin)

    fun reveal(slug: String) = list.reveal(slug)

    fun continueAfterMute() = list.continueAfterMute()

    fun hidePost(slug: String) = list.hide(slug)

    private fun restored(): CommunityPostsState {
        val sort = (savedState.get<Any?>(KEY_SORT) as? String)?.let { saved -> FeedSort.entries.firstOrNull { it.name == saved } }
        val period = (savedState.get<Any?>(KEY_PERIOD) as? String)?.let { saved -> Period.entries.firstOrNull { it.name == saved } }
        return CommunityPostsState(sort = sort ?: CommunityPostsState.DefaultSort, period = period ?: CommunityPostsState.DefaultPeriod)
    }

    private companion object {
        const val KEY_SORT = "community_posts_sort"
        const val KEY_PERIOD = "community_posts_period"
        const val KEY_REVEALED = "community_posts_revealed"
        const val KEY_UNMUTED = "community_posts_unmuted"
    }
}
