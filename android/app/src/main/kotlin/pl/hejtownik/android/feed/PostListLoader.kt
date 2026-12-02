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
) {
    private var revealed: Set<String> = revealed

    private val seen = HashSet<String>()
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
    }

    private fun reset() {
        appendJob?.cancel()
        firstPageJob?.cancel()
        generation++
        seen.clear()
        nextPage = 1
        change { PostListState() }
    }

    fun start() {
        loadFirstPage(refreshing = false)
        reloadWhenTheSessionChanges()
        followTheStore()
        remapWhenBlurChanges()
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
        change { current ->
            current.copy(items = current.items.map { it.post.toFeedItem(now, zone, strings, revealed = it.slug in revealed, blurNsfw = blurNsfw(), rankedView = rankedView()) })
        }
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
            current.refreshing || current.appendError != null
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
                current.copy(refreshing = true, appending = false, appendError = null, refreshError = null)
            } else {
                current.copy(
                    items = emptyList(),
                    loadState = FeedLoadState.Initial,
                    refreshing = false,
                    appending = false,
                    endReached = false,
                    appendError = null,
                    refreshError = null,
                )
            }
        }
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
        val items = mapNew(page.items, asked)
        nextPage = 2
        change {
            it.copy(
                items = items,
                loadState = if (items.isEmpty()) FeedLoadState.Empty else FeedLoadState.Content,
                refreshing = false,
                appending = false,
                endReached = endOf(page),
                appendError = null,
                refreshError = null,
            )
        }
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
        val added = mapNew(page.items, asked)
        nextPage = pageNumber + 1
        change { it.copy(items = it.items + added, appending = false, endReached = endOf(page)) }
    }

    private fun mapNew(fetched: List<Post>, asked: Long): List<FeedItem> {
        val now = clock.now()
        val zone = zone()
        val unseen = fetched.filter { seen.add(it.slug) }
        return interactions.store.seedAll(unseen, asked).map { it.toFeedItem(now, zone, strings, revealed = it.slug in revealed, blurNsfw = blurNsfw(), rankedView = rankedView()) }
    }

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
        if (item.card.maskReason == null) return
        revealed = revealed + slug
        onRevealedChanged(revealed)

        change { current ->
            current.copy(items = current.items.map { if (it.slug == slug) it.post.toFeedItem(clock.now(), zone(), strings, revealed = true, blurNsfw = blurNsfw(), rankedView = rankedView()) else it })
        }
    }
}
