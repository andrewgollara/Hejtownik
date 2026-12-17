package pl.hejtownik.android.detail

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.ContentPreferences
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.headline
import pl.hejtownik.android.feed.toFeedItem
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.repo.PostRepository
import java.time.ZoneId
import kotlin.time.Clock

@Immutable
data class SimilarPostUi(
    val slug: String,
    val title: String,
    val communityName: String?,
    val likeCount: Int,
    val imageUrl: String?,
)

@Immutable
data class SimilarPostsUiState(val items: List<SimilarPostUi> = emptyList())

class SimilarPostsViewModel(
    private val slug: String,
    private val posts: PostRepository,
    private val sessionManager: SessionManager,
    private val contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    private val strings: FeedStrings,
    private val blocked: BlockedUsersStore = BlockedUsersStore(),
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {

    private val _state = MutableStateFlow(SimilarPostsUiState())
    val state: StateFlow<SimilarPostsUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            combine(
                contentPreferences.preferences.map { Wanted(it.settled, it.showSimilarPosts, it.showNsfw, it.showControversial, it.showWarContent) },
                sessionManager.state.map { it is SessionState.LoggedIn },
            ) { wanted, loggedIn -> wanted to loggedIn }
                .distinctUntilChanged()
                .collect { (wanted, _) -> if (wanted.settled && wanted.enabled) load() else stop() }
        }
    }

    private data class Wanted(val settled: Boolean, val enabled: Boolean, val nsfw: Boolean?, val controversial: Boolean?, val war: Boolean?)

    private fun stop() {
        job?.cancel()
        _state.value = SimilarPostsUiState()
    }

    private fun load() {
        job?.cancel()
        val prefs = contentPreferences.preferences.value

        val nsfw = prefs.showNsfw ?: if (sessionManager.state.value is SessionState.LoggedIn) null else false
        job = viewModelScope.launch {
            when (val result = posts.similar(slug, nsfw, prefs.showControversial, prefs.showWarContent)) {
                is ApiResult.Ok -> _state.value = SimilarPostsUiState(result.value.mapNotNull { it.toCard(prefs.copy(showNsfw = nsfw)) }.take(MAX))
                is ApiResult.Err -> _state.value = SimilarPostsUiState()
            }
        }
    }

    private fun Post.toCard(prefs: ContentPreferences): SimilarPostUi? {
        if (this.slug.isBlank() || this.slug == this@SimilarPostsViewModel.slug) return null
        if (masked || blocked.isBlocked(author.username)) return null
        if (prefs.showNsfw == false && nsfw) return null
        if (prefs.showControversial == false && controversial) return null
        if (prefs.showWarContent == false && warContent) return null
        val card = toFeedItem(clock.now(), zone(), strings, revealed = false, blurNsfw = true).card

        if (card.maskReason != null) return null
        return SimilarPostUi(
            slug = slug,
            title = card.headline(),
            communityName = card.communityName,
            likeCount = card.likeCount,
            imageUrl = card.imageUrl,
        )
    }

    private companion object {
        const val MAX = 6
    }
}
