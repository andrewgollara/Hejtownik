package pl.hejtownik.android.feed

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.PostRepository
import java.time.ZoneId
import kotlin.time.Clock

data class SavedPostsUiState(
    val list: PostListState = PostListState(),
    val loggedIn: Boolean = false,
) {
    val loginRequired: Boolean get() = !loggedIn

    val shownList: PostListState
        get() = if (loginRequired) PostListState(loadState = FeedLoadState.Empty, endReached = true) else list.withoutUnsaved()
}

class SavedPostsViewModel(
    posts: PostRepository,
    private val sessionManager: SessionManager,
    interactions: PostInteractions,
    strings: FeedStrings,
    private val savedState: SavedStateHandle,
    contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    clock: Clock = Clock.System,
    zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {

    private val _state = MutableStateFlow(SavedPostsUiState(loggedIn = sessionManager.state.value is SessionState.LoggedIn))
    val state: StateFlow<SavedPostsUiState> = _state.asStateFlow()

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
        queryFor = { page -> FeedQuery(favorited = true, page = page, pageSize = FeedViewModel.PAGE_SIZE) },
        canLoad = { sessionManager.state.value is SessionState.LoggedIn },
        revealed = (savedState.get<Any?>(KEY_REVEALED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        onRevealedChanged = { savedState[KEY_REVEALED] = ArrayList(it) },
        blurNsfw = { contentPreferences.preferences.value.blurNsfw },
        blurChanges = contentPreferences.preferences.map { it.blurNsfw },
    )

    init {
        list.start()
        viewModelScope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                _state.update { it.copy(loggedIn = loggedIn) }
            }
        }
    }

    fun refresh() = list.refresh()

    fun loadNext() = list.loadNext()

    fun retry() = list.retry()

    fun relabel() = list.relabel()

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) = list.toggleLike(slug, wantsLiked, onRequireLogin)

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) = list.toggleFavorite(slug, wantsFavorited, onRequireLogin)

    fun toggleFollow(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) = list.toggleFollow(slug, wantsFollowed, onRequireLogin)

    fun reveal(slug: String) = list.reveal(slug)

    private companion object {
        const val KEY_REVEALED = "saved_posts_revealed"
    }
}
