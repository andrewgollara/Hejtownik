package pl.hejtownik.android.tag

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.FeedViewModel
import pl.hejtownik.android.feed.PostListLoader
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.RelationActions
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.interact.RelationSubject
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.tagWrites
import pl.hejtownik.android.mute.toNotice
import pl.hejtownik.android.mute.MuteListStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.TagRepository
import java.time.ZoneId
import kotlin.time.Clock

class TagViewModel(
    private val name: String,
    private val tags: TagRepository,
    posts: PostRepository,
    private val sessionManager: SessionManager,
    interactions: PostInteractions,
    runner: InteractionRunner,
    messages: SnackbarController,
    strings: FeedStrings,
    private val savedState: SavedStateHandle,
    contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    private val muteList: MuteListStore? = null,
    clock: Clock = Clock.System,
    zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {

    private val _state = MutableStateFlow(restoredState())
    val state: StateFlow<TagUiState> = _state.asStateFlow()

    private var listStarted = false
    private var headerJob: Job? = null
    private var headerGeneration = 0
    private var tagKnown = false
    private val relations = RelationActions(
        subject = RelationSubject.Tag,
        name = name,
        runner = runner,
        messages = messages,
        writes = tagWrites(tags, name),
        change = { transform -> _state.update { it.copy(relation = transform(it.relation)) } },
    )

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
        muteExempt = { muteEntry },
        unmuted = (savedState.get<Any?>(KEY_UNMUTED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        onUnmutedChanged = { savedState[KEY_UNMUTED] = ArrayList(it) },
    )

    private val muteEntry = "#$name"

    init {
        loadHeader(keepContent = false)
        reloadWhenTheSessionChanges()
        followTheMuteList()
    }

    private fun followTheMuteList() {
        val store = muteList ?: return
        viewModelScope.launch {
            store.entries.map { entries -> entries.any { it.equals(muteEntry, ignoreCase = true) } }.distinctUntilChanged().collect { muted ->
                _state.update { it.copy(muted = muted, muteNotice = null) }
            }
        }
    }

    private fun queryFor(page: Int): FeedQuery {
        val current = _state.value
        return FeedQuery(
            sort = current.sort,

            period = if (current.sort == FeedSort.Newest) Period.All else current.period,
            tags = listOf(name),
            page = page,
            pageSize = FeedViewModel.PAGE_SIZE,
        )
    }



    private fun loadHeader(keepContent: Boolean) {
        headerJob?.cancel()
        val generation = ++headerGeneration
        if (!keepContent) _state.update { it.copy(header = TagHeaderState.Loading) }
        headerJob = viewModelScope.launch {
            when (val result = tags.tag(name)) {
                is ApiResult.Ok -> if (generation == headerGeneration) {
                    val tag = result.value
                    tagKnown = true
                    _state.update {
                        it.copy(
                            header = TagHeaderState.Content(tag.toHeaderUi()),
                            relation = RelationState(followed = tag.isFollowed, blocked = tag.isBlocked),
                        )
                    }
                    if (!listStarted) {
                        listStarted = true
                        list.start()
                    }
                }
                is ApiResult.Err -> if (generation == headerGeneration) showHeaderError(result.error, keepContent)
            }
        }
    }

    private fun showHeaderError(error: ApiError, keepContent: Boolean) {

        if (keepContent && _state.value.header is TagHeaderState.Content) return
        val header = if (error == ApiError.NotFound) TagHeaderState.NotFound else TagHeaderState.Error(error.toFeedError())
        _state.update { it.copy(header = header) }
    }

    private fun reloadWhenTheSessionChanges() {

        var shownForLoggedIn = sessionManager.state.value is SessionState.LoggedIn
        viewModelScope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                if (loggedIn != shownForLoggedIn) {
                    shownForLoggedIn = loggedIn
                    loadHeader(keepContent = _state.value.header is TagHeaderState.Content)
                }
            }
        }
    }

    fun refresh() {
        if (_state.value.header is TagHeaderState.Content) {
            loadHeader(keepContent = true)
            list.refresh()
        } else {
            loadHeader(keepContent = false)
        }
    }

    fun retry() {
        if (_state.value.header is TagHeaderState.Content) list.retry() else loadHeader(keepContent = false)
    }



    fun setSort(sort: FeedSort) {
        if (sort == _state.value.sort) return
        savedState[KEY_SORT] = sort.name
        _state.update { it.copy(sort = sort) }
        if (listStarted) list.loadFirstPage(refreshing = false)
    }

    fun setPeriod(period: Period) {
        if (period == _state.value.period) return
        savedState[KEY_PERIOD] = period.name
        _state.update { it.copy(period = period) }
        if (listStarted && _state.value.sort != FeedSort.Newest) list.loadFirstPage(refreshing = false)
    }



    fun loadNext() = list.loadNext()

    fun relabel() = list.relabel()

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) = list.toggleLike(slug, wantsLiked, onRequireLogin)

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) = list.toggleFavorite(slug, wantsFavorited, onRequireLogin)

    fun toggleFollowPost(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) = list.toggleFollow(slug, wantsFollowed, onRequireLogin)

    fun reveal(slug: String) = list.reveal(slug)

    fun continueAfterMute() = list.continueAfterMute()

    fun hidePost(slug: String) = list.hide(slug)

    fun toggleMute() {
        val store = muteList ?: return
        if (_state.value.muted) {
            store.remove(muteEntry)
            return
        }
        val result = store.add(muteEntry)
        _state.update { it.copy(muteNotice = result.toNotice()) }
    }



    fun toggleFollow(wantsFollowed: Boolean, onRequireLogin: () -> Unit) {
        if (tagKnown) relations.toggleFollow(wantsFollowed, onRequireLogin)
    }

    fun toggleBlock(wantsBlocked: Boolean, onRequireLogin: () -> Unit) {
        if (tagKnown) relations.toggleBlock(wantsBlocked, onRequireLogin)
    }



    private fun restoredState(): TagUiState {
        val sort = (savedState.get<Any?>(KEY_SORT) as? String)?.let { saved -> FeedSort.entries.firstOrNull { it.name == saved } }
        val period = (savedState.get<Any?>(KEY_PERIOD) as? String)?.let { saved -> Period.entries.firstOrNull { it.name == saved } }
        return TagUiState(sort = sort ?: TagUiState.DefaultSort, period = period ?: TagUiState.DefaultPeriod)
    }

    private companion object {
        const val KEY_SORT = "tag_sort"
        const val KEY_PERIOD = "tag_period"
        const val KEY_REVEALED = "tag_revealed"
        const val KEY_UNMUTED = "tag_unmuted"
    }
}
