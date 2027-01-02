package pl.hejtownik.android.feed

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.community.decodePick
import pl.hejtownik.android.community.encode
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.mute.MuteListStore
import pl.hejtownik.android.settings.HomeChoice
import pl.hejtownik.android.settings.HomeTarget
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.settings.MemoryLocalSettings
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.Period
import pl.hejtownik.core.repo.PostRepository
import java.time.ZoneId
import kotlin.time.Clock

class FeedViewModel(
    posts: PostRepository,
    private val sessionManager: SessionManager,
    private val interactions: PostInteractions,
    strings: FeedStrings,
    private val savedState: SavedStateHandle,
    private val localSettings: LocalSettingsStore = MemoryLocalSettings(),
    private val contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    muteList: MuteListStore? = null,
    clock: Clock = Clock.System,
    zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {

    private var viewChosenByPerson: Boolean = savedState.contains(KEY_VIEW)

    private val _state = MutableStateFlow(restoredState())
    val state: StateFlow<FeedUiState> = _state.asStateFlow()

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
        canLoad = ::mayAskForTheCurrentView,
        revealed = restoredRevealed(),
        onRevealedChanged = { savedState[KEY_REVEALED] = ArrayList(it) },
        blurNsfw = { contentPreferences.preferences.value.blurNsfw },
        blurChanges = contentPreferences.preferences.map { it.blurNsfw },
        rankedView = { _state.value.view.ranked },
        mute = muteList,
        muteApplies = { _state.value.view != FeedView.Saved },
        unmuted = (savedState.get<Any?>(KEY_UNMUTED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        onUnmutedChanged = { savedState[KEY_UNMUTED] = ArrayList(it) },
    )

    init {
        list.start()
        followTheSession()
        followTheHomeChoice()
        followTheContentPreferences()
        showTheNewPostsWhenAPostIsPublished()
        loadAgainWhenAnOwnPostChanges()
    }



    fun refresh() = list.refresh()

    fun loadNext() = list.loadNext()

    fun retry() = list.retry()

    fun relabel() = list.relabel()

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) = list.toggleLike(slug, wantsLiked, onRequireLogin)

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) = list.toggleFavorite(slug, wantsFavorited, onRequireLogin)

    fun toggleFollow(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) = list.toggleFollow(slug, wantsFollowed, onRequireLogin)

    fun reveal(slug: String) = list.reveal(slug)

    fun continueAfterMute() = list.continueAfterMute()

    fun hidePost(slug: String) = list.hide(slug)

    private fun queryFor(page: Int): FeedQuery {
        val current = _state.value
        val view = current.view
        val query = FeedQuery(
            sort = view.sort,

            period = current.shownPeriod ?: Period.All,
            tags = current.tags,
            community = current.community?.slug,
            types = current.typeFilter.types,
            page = page,
            pageSize = PAGE_SIZE,
            followed = view == FeedView.Followed,
            favorited = view == FeedView.Saved,
            homepage = view == FeedView.Homepage,
        )
        return contentPreferences.preferences.value.shape(query, view)
    }

    private fun mayAskForTheCurrentView(): Boolean =
        contentPreferences.preferences.value.settled &&
            (!_state.value.view.needsLogin || sessionManager.state.value is SessionState.LoggedIn)

    private fun followTheSession() {
        viewModelScope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                _state.update { it.copy(loggedIn = loggedIn) }
            }
        }
    }



    fun setView(view: FeedView) {
        if (view == _state.value.view) return
        viewChosenByPerson = true
        savedState[KEY_VIEW] = view.name

        _state.value.typeChoice?.let { saveTypeChoice(it) }
        _state.update { it.copy(view = view) }
        list.loadFirstPage(refreshing = false)
    }

    fun showFromMenu(view: FeedView, typeChoice: FeedTypeFilter?) {
        val before = _state.value
        viewChosenByPerson = true
        savedState[KEY_VIEW] = view.name
        saveTypeChoice(typeChoice)
        _state.update { it.copy(view = view, typeChoice = typeChoice) }
        if (view != before.view || _state.value.typeFilter != before.typeFilter) list.loadFirstPage(refreshing = false)
    }

    fun setPeriod(period: Period) {
        val before = _state.value
        if (period == before.period) return
        savedState[KEY_PERIOD] = period.name
        _state.update { it.copy(period = period) }
        if (_state.value.shownPeriod != before.shownPeriod) list.loadFirstPage(refreshing = false)
    }

    fun setTags(tags: List<String>) {
        val clean = cleanTags(tags)
        if (clean == _state.value.tags) return
        savedState[KEY_TAGS] = ArrayList(clean)
        _state.update { it.copy(tags = clean) }
        list.loadFirstPage(refreshing = false)
    }

    fun setFilters(tags: List<String>, filter: FeedTypeFilter, community: CommunityPick?) {
        val before = _state.value
        val clean = cleanTags(tags)
        val tagsChanged = clean != before.tags
        val typeChanged = filter != before.typeFilter
        val communityChanged = community != before.community
        if (!tagsChanged && !typeChanged && !communityChanged) return
        if (tagsChanged) savedState[KEY_TAGS] = ArrayList(clean)
        if (communityChanged) saveCommunity(community)


        val pinType = typeChanged || before.typeChoice != null
        if (pinType) saveTypeChoice(filter)
        _state.update { if (pinType) it.copy(tags = clean, community = community, typeChoice = filter) else it.copy(tags = clean, community = community) }
        list.loadFirstPage(refreshing = false)
    }

    fun setCommunity(community: CommunityPick?) {
        if (community == _state.value.community) return
        saveCommunity(community)
        _state.update { it.copy(community = community) }
        list.loadFirstPage(refreshing = false)
    }

    private fun saveCommunity(community: CommunityPick?) {
        if (community == null) savedState.remove<String>(KEY_COMMUNITY) else savedState[KEY_COMMUNITY] = community.encode()
    }

    fun setTypeFilter(filter: FeedTypeFilter) {
        val before = _state.value
        if (filter == before.typeChoice) return
        saveTypeChoice(filter)
        _state.update { it.copy(typeChoice = filter) }


        if (filter != before.typeFilter) list.loadFirstPage(refreshing = false)
    }

    private fun saveTypeChoice(choice: FeedTypeFilter?) {
        if (choice == null) savedState.remove<String>(KEY_TYPE) else savedState[KEY_TYPE] = choice.name
    }

    private fun loadAgainWhenAnOwnPostChanges() {
        viewModelScope.launch {
            interactions.ownContentChanged.collect { event ->
                if (event.change == OwnChange.PostEdited || event.change == OwnChange.PostDeleted) list.refresh()
            }
        }
    }

    private fun showTheNewPostsWhenAPostIsPublished() {
        viewModelScope.launch {
            interactions.postPublished.collect {
                val current = _state.value
                if (current.view == FeedView.New && current.typeFilter == FeedTypeFilter.All) {
                    list.refresh()
                } else {
                    viewChosenByPerson = true
                    savedState[KEY_VIEW] = FeedView.New.name
                    saveTypeChoice(FeedTypeFilter.All)
                    _state.update { it.copy(view = FeedView.New, typeChoice = FeedTypeFilter.All) }
                    list.loadFirstPage(refreshing = false)
                }
            }
        }
    }



    private fun homeTarget(): HomeTarget = localSettings.settings.value.homeView.resolve(
        loggedIn = sessionManager.state.value is SessionState.LoggedIn,
        accountSort = contentPreferences.preferences.value.defaultSort,
    )

    private fun applyHome(byChoice: Boolean): Boolean {
        if (!byChoice && viewChosenByPerson) return false
        val target = homeTarget()
        val before = _state.value
        val period = target.period ?: before.period


        val typeChoice = if (byChoice) target.typeFilter else before.typeChoice
        if (target.view == before.view && period == before.period && typeChoice == before.typeChoice) return false
        if (byChoice) {
            viewChosenByPerson = true
            savedState[KEY_VIEW] = target.view.name
            saveTypeChoice(typeChoice)
        }
        savedState[KEY_PERIOD] = period.name
        _state.update { it.copy(view = target.view, period = period, typeChoice = typeChoice) }
        list.loadFirstPage(refreshing = false)
        return true
    }

    private fun followTheHomeChoice() {
        viewModelScope.launch {
            localSettings.settings.map { it.homeView }.distinctUntilChanged().drop(1).collect { applyHome(byChoice = true) }
        }
    }

    private fun followTheContentPreferences() {
        var seen = contentPreferences.preferences.value
        viewModelScope.launch {
            contentPreferences.preferences.collect { now ->
                val before = seen
                seen = now
                if (now == before) return@collect

                val shownBefore = _state.value.typeFilter
                _state.update { it.copy(defaultType = now.typeFilter) }
                val homeChanged = localSettings.settings.value.homeView == HomeChoice.Account && now.defaultSort != before.defaultSort
                if (homeChanged && applyHome(byChoice = false)) return@collect

                val typeFilterMoved = _state.value.typeFilter != shownBefore
                val restChanged = now.affectingTheFeed().copy(postType = DefaultPostType.All) !=
                    before.affectingTheFeed().copy(postType = DefaultPostType.All)
                if (now.settled != before.settled || restChanged || typeFilterMoved) {
                    val current = _state.value.list
                    list.loadFirstPage(refreshing = current.loadState == FeedLoadState.Content && current.items.isNotEmpty())
                }
            }
        }
    }



    private fun restoredState(): FeedUiState {
        val period = (savedState.get<Any?>(KEY_PERIOD) as? String)?.let { name -> Period.entries.firstOrNull { it.name == name } }
        val tags = (savedState.get<Any?>(KEY_TAGS) as? List<*>)?.filterIsInstance<String>().orEmpty()
        val saved = FeedView.fromSavedName(savedState.get<Any?>(KEY_VIEW))

        val home = if (saved == null) homeTarget() else null
        return FeedUiState(
            view = saved ?: home?.view ?: FeedView.Default,
            period = period ?: home?.period ?: FeedView.DefaultPeriod,
            tags = cleanTags(tags),
            community = decodePick(savedState.get<Any?>(KEY_COMMUNITY) as? String),
            typeChoice = FeedTypeFilter.fromSavedName(savedState.get<Any?>(KEY_TYPE)) ?: home?.typeFilter,
            defaultType = contentPreferences.preferences.value.typeFilter,
            loggedIn = sessionManager.state.value is SessionState.LoggedIn,
        )
    }

    private fun restoredRevealed(): Set<String> =
        (savedState.get<Any?>(KEY_REVEALED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty()

    companion object {
        const val PAGE_SIZE = 20

        internal const val KEY_VIEW = "feed_view"
        internal const val KEY_PERIOD = "feed_period"
        internal const val KEY_TAGS = "feed_tags"
        internal const val KEY_TYPE = "feed_type"
        internal const val KEY_COMMUNITY = "feed_community"
        internal const val KEY_REVEALED = "feed_revealed"
        internal const val KEY_UNMUTED = "feed_unmuted"

        internal fun cleanTags(tags: List<String>): List<String> = tags.mapNotNull(::normalizeTag).distinct()
    }
}
