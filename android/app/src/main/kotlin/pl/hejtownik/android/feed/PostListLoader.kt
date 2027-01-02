package pl.hejtownik.android.feed

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.interact.PostFlags
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.SnackbarAction
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.mute.MuteListStore
import pl.hejtownik.android.mute.MuteMatch
import pl.hejtownik.android.mute.MutePost
import pl.hejtownik.android.mute.MuteRules
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.PostRepository
import java.time.ZoneId
import kotlin.time.Clock
import kotlin.time.Instant

class PostListLoader<S>(
    private val scope: CoroutineScope,
    private val posts: PostRepository,
    private val sessionManager: SessionManager,
    private val interactions: PostInteractions,
    private val strings: FeedStrings,
    private val clock: Clock,
    private val zone: () -> ZoneId,
    private val holder: MutableStateFlow<S>,
    private val read: (S) -> PostListState,
    private val write: (S, PostListState) -> S,
    private val queryFor: (page: Int) -> FeedQuery,
    private val fetchPage: suspend (FeedQuery) -> ApiResult<Page<Post>> = { posts.feed(it) },
    private val canLoad: () -> Boolean = { true },
    private val blurNsfw: () -> Boolean = { true },
    private val blurChanges: Flow<Boolean> = emptyFlow(),
    private val rankedView: () -> Boolean = { false },
    revealed: Set<String> = emptySet(),
    private val onRevealedChanged: (Set<String>) -> Unit = {},
    private val mute: MuteListStore? = null,
    private val muteApplies: () -> Boolean = { true },
    private val muteExempt: () -> String? = { null },
    unmuted: Set<String> = emptySet(),
    private val onUnmutedChanged: (Set<String>) -> Unit = {},
) {
    private var revealed: Set<String> = revealed
    private var unmuted: Set<String> = unmuted
    private var autoPages = 0
    private var hiddenSlugs: Set<String> = mute?.hidden?.value.orEmpty().toSet()
    private val setAside = HashMap<String, Post>()

    private val prepared = HashMap<String, MutePost>()

    private val seen = LinkedHashSet<String>()
    private var nextPage = 1
    private var generation = 0
    private var firstPageJob: Job? = null
    private var appendJob: Job? = null

    private var cleared = false

    private val list: PostListState get() = read(holder.value)

    private fun change(transform: (PostListState) -> PostListState) {
        holder.update { state -> write(state, transform(read(state))) }
    }

    fun clear() {
        reset()
        cleared = true

        if (revealed.isNotEmpty()) {
            revealed = emptySet()
            onRevealedChanged(revealed)
        }
        if (unmuted.isNotEmpty()) {
            unmuted = emptySet()
            onUnmutedChanged(unmuted)
        }
    }

    private fun reset() {
        appendJob?.cancel()
        firstPageJob?.cancel()
        generation++
        seen.clear()
        prepared.clear()
        setAside.clear()
        nextPage = 1
        autoPages = 0
        change { PostListState() }
    }

    fun start() {
        loadFirstPage(refreshing = false)
        reloadWhenTheSessionChanges()
        followTheStore()
        remapWhenBlurChanges()
        remapWhenMuteChanges()
        followTheHiddenPosts()
    }

    private fun followTheHiddenPosts() {
        val store = mute ?: return
        scope.launch { store.hidden.collect { refreshHidden(it) } }
    }

    private fun refreshHidden(slugs: List<String>) {
        val now = slugs.toSet()
        if (now == hiddenSlugs) return
        hiddenSlugs = now
        applyHidden()
    }

    private fun hides(slug: String): Boolean = slug in hiddenSlugs && muteApplies()

    private fun applyHidden() {
        val current = list
        val leaving = current.items.filter { hides(it.slug) }
        val returning = setAside.keys.filterNot { hides(it) }
        if (leaving.isEmpty() && returning.isEmpty()) return
        for (item in leaving) setAside[item.slug] = item.post
        val now = clock.now()
        val zone = zone()
        val flags = interactions.store.state.value
        val restored = returning.mapNotNull { slug ->
            setAside.remove(slug)?.let { post -> map(post, now, zone).let { item -> flags[slug]?.let(item::withFlags) ?: item } }
        }
        val order = HashMap<String, Int>(seen.size * 2)
        seen.forEachIndexed { index, slug -> order[slug] = index }
        val merged = (current.items.filterNot { hides(it.slug) } + restored).sortedBy { order[it.slug] ?: Int.MAX_VALUE }
        change {
            it.copy(
                items = merged,
                loadState = when {
                    it.loadState == FeedLoadState.Content && merged.isEmpty() && it.endReached -> FeedLoadState.Empty
                    it.loadState == FeedLoadState.Empty && merged.isNotEmpty() -> FeedLoadState.Content
                    else -> it.loadState
                },
            )
        }
    }

    fun hide(slug: String) {
        val store = mute ?: return
        if (!muteApplies() || list.items.none { it.slug == slug }) return
        store.hide(slug)
        refreshHidden(store.hidden.value)
        interactions.announce(
            SnackbarMessage(
                SnackbarText.PostHidden(slug),
                SnackbarAction(SnackbarActionLabel.Undo) {
                    store.unhide(slug)
                    refreshHidden(store.hidden.value)
                },
            ),
        )
    }

    private fun remapWhenMuteChanges() {
        val store = mute ?: return
        var shownWith = store.rules.value
        scope.launch {
            store.rules.collect { rules ->
                if (rules !== shownWith) {
                    shownWith = rules
                    remap()
                }
            }
        }
    }

    private fun remapWhenBlurChanges() {
        var shownWithBlur = blurNsfw()
        scope.launch {
            blurChanges.collect { blur ->
                if (blur != shownWithBlur) {
                    shownWithBlur = blur
                    remap()
                }
            }
        }
    }

    fun remap() {
        val now = clock.now()
        val zone = zone()
        change { current -> current.copy(items = current.items.map { map(it.post, now, zone) }) }
    }

    private fun map(post: Post, now: Instant, zone: ZoneId): FeedItem =
        post.toFeedItem(now, zone, strings, revealed = post.slug in revealed, blurNsfw = blurNsfw(), rankedView = rankedView())
            .let { item -> mutedBy(post)?.let { item.copy(mutedBy = it) } ?: item }

    private fun mutedBy(post: Post): MuteMatch? {
        val store = mute ?: return null
        if (post.slug in unmuted || !muteApplies()) return null
        val own = (sessionManager.state.value as? SessionState.LoggedIn)?.username
        if (own != null && post.author.username.equals(own, ignoreCase = true)) return null
        val rules = store.rules.value
        if (rules.isEmpty) return null
        return rules.firstMatch(prepared.getOrPut(post.slug) { MuteRules.prepare(post) }, muteExempt())
    }



    private fun reloadWhenTheSessionChanges() {

        var shownForLoggedIn = sessionManager.state.value is SessionState.LoggedIn
        scope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                if (loggedIn != shownForLoggedIn) {
                    shownForLoggedIn = loggedIn
                    reloadForNewSession()
                }
            }
        }
    }

    private fun reloadForNewSession() {
        if (cleared) return
        val current = list
        loadFirstPage(refreshing = current.loadState == FeedLoadState.Content && current.items.isNotEmpty())
    }

    fun refresh() {
        val current = list
        if (current.refreshing || current.loadState == FeedLoadState.Initial) return
        loadFirstPage(refreshing = true)
    }

    fun loadNext() {
        val current = list

        if (current.loadState != FeedLoadState.Content || current.endReached || current.appending ||
            current.refreshing || current.appendError != null || current.mutePaused
        ) {
            return
        }
        val requestGeneration = generation
        val page = nextPage
        val query = queryFor(page)
        val asked = interactions.store.stamp()
        change { it.copy(appending = true) }
        appendJob = scope.launch {
            when (val result = fetchPage(query)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showNextPage(result.value, page, asked)
                is ApiResult.Err -> if (requestGeneration == generation) {
                    change { it.copy(appending = false, appendError = result.error.toFeedError()) }
                }
            }
        }
    }

    fun retry() {
        val current = list
        when {
            current.loadState is FeedLoadState.Error -> loadFirstPage(refreshing = false)
            current.appendError != null -> {
                change { it.copy(appendError = null) }
                loadNext()
            }
            current.refreshError != null -> refresh()
        }
    }

    fun loadFirstPage(refreshing: Boolean) {
        cleared = false
        if (!canLoad()) {

            reset()
            return
        }
        appendJob?.cancel()
        firstPageJob?.cancel()
        val requestGeneration = ++generation
        change { current ->
            if (refreshing) {
                current.copy(refreshing = true, appending = false, appendError = null, refreshError = null, mutePaused = false)
            } else {
                current.copy(
                    items = emptyList(),
                    loadState = FeedLoadState.Initial,
                    refreshing = false,
                    appending = false,
                    endReached = false,
                    appendError = null,
                    refreshError = null,
                    mutePaused = false,
                )
            }
        }
        autoPages = 0
        val query = queryFor(1)
        val asked = interactions.store.stamp()
        firstPageJob = scope.launch {
            when (val result = fetchPage(query)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showFirstPage(result.value, asked)
                is ApiResult.Err -> if (requestGeneration == generation) showFirstPageError(result.error)
            }
        }
    }

    private fun showFirstPage(page: Page<Post>, asked: Long) {
        seen.clear()
        prepared.clear()
        setAside.clear()
        val mapped = mapNew(page.items, asked)
        val items = mapped.items
        nextPage = 2
        change {
            it.copy(
                items = items,
                loadState = if (items.isEmpty() && (mapped.setAside == 0 || endOf(page))) FeedLoadState.Empty else FeedLoadState.Content,
                refreshing = false,
                appending = false,
                endReached = endOf(page),
                appendError = null,
                refreshError = null,
                mutePaused = false,
            )
        }
        askAgainWhileEverythingIsHidden(items, mapped.setAside)
    }

    private fun showFirstPageError(error: ApiError) {
        val kind = error.toFeedError()
        change {
            if (it.items.isNotEmpty()) {

                it.copy(refreshing = false, refreshError = kind)
            } else {
                it.copy(refreshing = false, loadState = FeedLoadState.Error(kind))
            }
        }
    }

    private fun showNextPage(page: Page<Post>, pageNumber: Int, asked: Long) {
        val mapped = mapNew(page.items, asked)
        val added = mapped.items
        nextPage = pageNumber + 1
        change {
            val items = it.items + added
            it.copy(
                items = items,
                loadState = if (items.isEmpty() && mapped.setAside > 0 && endOf(page)) FeedLoadState.Empty else it.loadState,
                appending = false,
                endReached = endOf(page),
            )
        }
        askAgainWhileEverythingIsHidden(added, mapped.setAside)
    }

    private fun askAgainWhileEverythingIsHidden(added: List<FeedItem>, setAside: Int) {
        if (mute == null) return
        if ((added.isEmpty() && setAside == 0) || added.any { it.mutedBy == null }) {
            autoPages = 0
            return
        }
        val current = list
        if (current.endReached) return
        if (autoPages >= MAX_AUTO_PAGES) {
            change { it.copy(mutePaused = true) }
            return
        }
        autoPages++
        loadNext()
    }

    fun continueAfterMute() {
        if (!list.mutePaused) return
        autoPages = 0
        change { it.copy(mutePaused = false) }
        loadNext()
    }

    private fun mapNew(fetched: List<Post>, asked: Long): MappedPage {
        val now = clock.now()
        val zone = zone()
        val unseen = fetched.filter { seen.add(it.slug) }
        val (aside, shown) = interactions.store.seedAll(unseen, asked).partition { hides(it.slug) }
        for (post in aside) setAside[post.slug] = post
        return MappedPage(shown.map { map(it, now, zone) }, aside.size)
    }

    private class MappedPage(val items: List<FeedItem>, val setAside: Int)

    private fun endOf(page: Page<Post>): Boolean = !page.hasNext || page.items.isEmpty()

    fun relabel() {
        val now = clock.now()
        val zone = zone()
        change { current ->
            current.copy(
                items = current.items.map { item ->
                    val label = formatRelativeTime(item.post.createdAt, now, zone, strings)
                    if (label == item.card.timeLabel) item else item.copy(card = item.card.copy(timeLabel = label))
                },
            )
        }
    }



    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) {
        interactions.toggleLike(slug, wantsLiked, onRequireLogin)
        showStoredFlags()
    }

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) {
        interactions.toggleFavorite(slug, wantsFavorited, onRequireLogin)
        showStoredFlags()
    }

    fun toggleFollow(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) {
        interactions.toggleFollow(slug, wantsFollowed, onRequireLogin)
        showStoredFlags()
    }

    private fun followTheStore() {
        scope.launch {
            interactions.store.state.collect { showFlags(it) }
        }
    }

    private fun showStoredFlags() = showFlags(interactions.store.state.value)

    private fun showFlags(flags: Map<String, PostFlags>) {
        change { current ->
            var changed = false
            val items = current.items.map { item ->
                val known = flags[item.slug]
                val updated = if (known == null) item else item.withFlags(known)
                if (updated !== item) changed = true
                updated
            }
            if (changed) current.copy(items = items) else current
        }
    }

    fun reveal(slug: String) {
        val item = list.items.firstOrNull { it.slug == slug } ?: return
        if (item.mutedBy != null) {
            unmuted = unmuted + slug
            onUnmutedChanged(unmuted)
            remapOne(slug)
            return
        }
        if (item.card.maskReason == null) return
        revealed = revealed + slug
        onRevealedChanged(revealed)

        remapOne(slug)
    }

    private fun remapOne(slug: String) {
        val now = clock.now()
        val zone = zone()
        change { current -> current.copy(items = current.items.map { if (it.slug == slug) map(it.post, now, zone) else it }) }
    }

    companion object {
        const val MAX_AUTO_PAGES = 3
    }
}
