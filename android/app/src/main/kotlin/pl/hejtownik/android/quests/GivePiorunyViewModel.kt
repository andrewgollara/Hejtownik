package pl.hejtownik.android.quests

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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.FeedView
import pl.hejtownik.android.feed.PostListLoader
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.UserQuest
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.QuestPlan
import pl.hejtownik.core.repo.QuestReader
import java.time.ZoneId
import kotlin.time.Clock

enum class GiveMode { Hot, New }

@Immutable
data class GivePiorunyUiState(
    val list: PostListState = PostListState(),
    val loggedIn: Boolean = false,
    val mode: GiveMode = GiveMode.Hot,
    val likedHere: Set<String> = emptySet(),
    val quest: UserQuest? = null,
) {
    val loginRequired: Boolean get() = !loggedIn

    fun shownList(ownName: String?): PostListState {
        if (loginRequired) return PostListState(loadState = FeedLoadState.Empty, endReached = true)
        return list.withoutGiven(likedHere, ownName).withLocks(likedHere)
    }
}

fun PostListState.withoutGiven(likedHere: Set<String>, ownName: String?): PostListState {
    if (loadState != FeedLoadState.Content) return this
    val kept = items.filter { item ->
        (!item.card.liked || item.slug in likedHere) && ownName?.let { !item.post.author.username.equals(it, ignoreCase = true) } != false
    }
    if (kept.size == items.size) return this
    return copy(items = kept, loadState = if (kept.isEmpty() && endReached) FeedLoadState.Empty else loadState)
}

fun PostListState.withLocks(likedHere: Set<String>): PostListState {
    if (likedHere.isEmpty() || loadState != FeedLoadState.Content) return this
    val locked = items.map { item -> if (item.slug in likedHere && item.card.liked && !item.card.likeLocked) item.copy(card = item.card.copy(likeLocked = true)) else item }
    return if (locked.indices.all { locked[it] === items[it] }) this else copy(items = locked)
}

class GivePiorunyViewModel(
    posts: PostRepository,
    private val quests: QuestReader,
    private val sessionManager: SessionManager,
    interactions: PostInteractions,
    strings: FeedStrings,
    private val savedState: SavedStateHandle,
    private val contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    private val clock: Clock = Clock.System,
    zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {

    private val _state = MutableStateFlow(
        GivePiorunyUiState(
            loggedIn = sessionManager.state.value is SessionState.LoggedIn,
            mode = savedState.get<String>(KEY_MODE)?.let { stored -> GiveMode.entries.firstOrNull { it.name == stored } } ?: GiveMode.Hot,
        ),
    )
    val state: StateFlow<GivePiorunyUiState> = _state.asStateFlow()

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
        canLoad = { sessionManager.state.value is SessionState.LoggedIn },
        revealed = (savedState.get<Any?>(KEY_REVEALED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        onRevealedChanged = { savedState[KEY_REVEALED] = ArrayList(it) },
        blurNsfw = { contentPreferences.preferences.value.blurNsfw },
        blurChanges = contentPreferences.preferences.map { it.blurNsfw },
        rankedView = { _state.value.mode == GiveMode.Hot },
    )

    private var progressJob: Job? = null
    private var lastProgressAt: Long? = null

    init {
        list.start()
        viewModelScope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                _state.update { if (loggedIn) it.copy(loggedIn = true) else it.copy(loggedIn = false, likedHere = emptySet(), quest = null) }
                if (loggedIn) readProgress()
            }
        }
    }

    private fun queryFor(page: Int): FeedQuery {
        val query = when (_state.value.mode) {
            GiveMode.Hot -> FeedQuery(sort = FeedSort.Hot, period = Period.Hours24, page = page, pageSize = PAGE_SIZE)
            GiveMode.New -> FeedQuery(sort = FeedSort.Newest, period = Period.All, page = page, pageSize = PAGE_SIZE)
        }
        return contentPreferences.preferences.value.shape(query, if (_state.value.mode == GiveMode.Hot) FeedView.Hot else FeedView.New)
    }

    fun setMode(mode: GiveMode) {
        if (_state.value.mode == mode) return
        savedState[KEY_MODE] = mode.name
        _state.update { it.copy(mode = mode) }
        list.loadFirstPage(refreshing = false)
    }

    fun refresh() {
        list.refresh()
        readProgress()
    }

    fun loadNext() = list.loadNext()

    fun retry() = list.retry()

    fun relabel() = list.relabel()

    fun reveal(slug: String) = list.reveal(slug)

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) = list.toggleFavorite(slug, wantsFavorited, onRequireLogin)

    fun toggleFollow(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) = list.toggleFollow(slug, wantsFollowed, onRequireLogin)

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) {
        val here = slug in _state.value.likedHere
        if (here && !wantsLiked) return
        if (here && _state.value.list.items.any { it.slug == slug && it.card.liked }) return
        list.toggleLike(slug, wantsLiked, onRequireLogin)
        if (wantsLiked && sessionManager.state.value is SessionState.LoggedIn) {
            _state.update { it.copy(likedHere = it.likedHere + slug) }
            progressSoon()
        }
    }

    fun readProgress() {
        if (sessionManager.state.value !is SessionState.LoggedIn) return
        val now = clock.now().toEpochMilliseconds()
        val last = lastProgressAt
        if (last != null && now - last < MIN_PROGRESS_GAP_MILLIS) return
        lastProgressAt = now
        viewModelScope.launch {
            when (val result = quests.list()) {
                is ApiResult.Ok -> _state.update { it.copy(quest = QuestPlan.current(result.value.items, clock.now())) }

                is ApiResult.Err -> Unit
            }
        }
    }

    private fun progressSoon() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            delay(PROGRESS_DELAY_MILLIS)
            lastProgressAt = null
            readProgress()
        }
    }

    companion object {
        const val PAGE_SIZE = 20
        const val PROGRESS_DELAY_MILLIS = 3_000L
        const val MIN_PROGRESS_GAP_MILLIS = 5_000L
        private const val KEY_MODE = "give_pioruny_mode"
        private const val KEY_REVEALED = "give_pioruny_revealed"
    }
}
