package pl.hejtownik.android.feed

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.media.mediaOf
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.designsystem.component.MediaUi
import java.time.ZoneId
import kotlin.time.Clock

data class VideoFeedUiState(
    val list: PostListState = PostListState(),
    val activeSlug: String? = null,
    val muted: Boolean = true,
) {

    val pages: List<FeedItem> get() = list.items.filter(::isVideoPage)
}

internal fun isVideoPage(item: FeedItem): Boolean = item.card.maskReason != null || uploadedVideoOf(item) != null

internal fun uploadedVideoOf(item: FeedItem): MediaUi.UploadedVideo? =
    mediaOf(item.post, 1).firstOrNull() as? MediaUi.UploadedVideo

class VideoFeedViewModel(
    posts: PostRepository,
    private val sessionManager: SessionManager,
    interactions: PostInteractions,
    strings: FeedStrings,
    private val savedState: SavedStateHandle,
    private val contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    clock: Clock = Clock.System,
    zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {

    private val _state = MutableStateFlow(VideoFeedUiState())
    val state: StateFlow<VideoFeedUiState> = _state.asStateFlow()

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
    )

    init {
        list.start()
    }

    private fun queryFor(page: Int): FeedQuery {
        val query = FeedQuery(sort = FeedSort.Random, period = Period.All, page = page, pageSize = PAGE_SIZE, video = true)
        val shaped = contentPreferences.preferences.value.shape(query, FeedView.Homepage)

        val guest = sessionManager.state.value !is SessionState.LoggedIn
        return if (guest && shaped.showNsfw == null) shaped.copy(showNsfw = false) else shaped
    }

    fun onPageSettled(slug: String) {
        if (_state.value.activeSlug != slug) {
            _state.value = _state.value.copy(activeSlug = slug)
        }
        val pages = _state.value.pages
        val index = pages.indexOfFirst { it.slug == slug }
        if (index >= 0 && pages.size - 1 - index < PRELOAD_AHEAD) list.loadNext()
    }

    fun toggleMuted() {
        _state.value = _state.value.copy(muted = !_state.value.muted)
    }

    fun refresh() = list.refresh()

    fun loadNext() = list.loadNext()

    fun retry() = list.retry()

    fun relabel() = list.relabel()

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) = list.toggleLike(slug, wantsLiked, onRequireLogin)

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) = list.toggleFavorite(slug, wantsFavorited, onRequireLogin)

    fun reveal(slug: String) = list.reveal(slug)

    companion object {

        const val PAGE_SIZE = 10

        const val PRELOAD_AHEAD = 3

        private const val KEY_REVEALED = "video_feed_revealed"
    }
}
