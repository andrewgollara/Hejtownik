package pl.hejtownik.android.profile

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.android.feed.formatRelativeTime
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.ProfileOrder
import pl.hejtownik.designsystem.component.CommentUi
import java.time.ZoneId
import kotlin.time.Clock

class UserCommentsLoader(
    private val scope: CoroutineScope,
    private val posts: PostRepository,
    private val sessionManager: SessionManager,
    private val strings: RelativeTimeStrings,
    private val clock: Clock,
    private val zone: () -> ZoneId,
    private val holder: MutableStateFlow<ProfileUiState>,
    private val asked: () -> Pair<String, ProfileOrder>,
) {
    private val seen = HashSet<String>()
    private var nextPage = 1
    private var generation = 0
    private var firstPageJob: Job? = null
    private var appendJob: Job? = null
    private var cleared = false

    private val list: UserCommentsState get() = holder.value.comments

    private fun change(transform: (UserCommentsState) -> UserCommentsState) {
        holder.update { it.copy(comments = transform(it.comments)) }
    }

    fun start() {
        loadFirstPage(refreshing = false)
        var shownForLoggedIn = sessionManager.state.value is SessionState.LoggedIn
        scope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                if (loggedIn != shownForLoggedIn) {
                    shownForLoggedIn = loggedIn
                    if (!cleared) loadFirstPage(refreshing = list.loadState == FeedLoadState.Content && list.items.isNotEmpty())
                }
            }
        }
    }

    fun clear() {
        appendJob?.cancel()
        firstPageJob?.cancel()
        generation++
        seen.clear()
        nextPage = 1
        cleared = true
        change { UserCommentsState() }
    }

    fun refresh() {
        val current = list
        if (current.refreshing || current.loadState == FeedLoadState.Initial) return
        loadFirstPage(refreshing = true)
    }

    fun loadFirstPage(refreshing: Boolean) {
        cleared = false
        appendJob?.cancel()
        firstPageJob?.cancel()
        val requestGeneration = ++generation
        change { current ->
            if (refreshing) {
                current.copy(refreshing = true, appending = false, appendError = null, refreshError = null)
            } else {
                UserCommentsState()
            }
        }
        val (username, order) = asked()
        firstPageJob = scope.launch {
            when (val result = posts.userComments(username, page = 1, order = order)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showFirstPage(result.value)
                is ApiResult.Err -> if (requestGeneration == generation) {
                    val kind = result.error.toFeedError()
                    change {
                        if (it.items.isNotEmpty()) it.copy(refreshing = false, refreshError = kind) else it.copy(refreshing = false, loadState = FeedLoadState.Error(kind))
                    }
                }
            }
        }
    }

    fun loadNext() {
        val current = list
        if (current.loadState != FeedLoadState.Content || current.endReached || current.appending || current.refreshing || current.appendError != null) return
        val requestGeneration = generation
        val page = nextPage
        val (username, order) = asked()
        change { it.copy(appending = true) }
        appendJob = scope.launch {
            when (val result = posts.userComments(username, page = page, order = order)) {
                is ApiResult.Ok -> if (requestGeneration == generation) {
                    val added = mapNew(result.value.items)
                    nextPage = page + 1
                    change { it.copy(items = it.items + added, appending = false, endReached = endOf(result.value)) }
                    if (added.isEmpty() && !endOf(result.value)) loadNext()
                }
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

    private fun showFirstPage(page: Page<Comment>) {
        seen.clear()
        val items = mapNew(page.items)
        nextPage = 2
        change {
            it.copy(
                items = items,
                loadState = if (items.isEmpty() && endOf(page)) FeedLoadState.Empty else FeedLoadState.Content,
                refreshing = false,
                appending = false,
                endReached = endOf(page),
                appendError = null,
                refreshError = null,
            )
        }

        if (items.isEmpty() && !endOf(page)) loadNext()
    }

    private fun mapNew(fetched: List<Comment>): List<ProfileCommentUi> {
        val now = clock.now()
        val zone = zone()
        return fetched.mapNotNull { comment ->
            if (comment.uuid in seen) null else comment.toProfileComment(now, zone, strings)?.also { seen += comment.uuid }
        }
    }

    private fun endOf(page: Page<Comment>): Boolean = !page.hasNext || page.items.isEmpty()

    fun relabel() {
        val now = clock.now()
        val zone = zone()
        change { current ->
            current.copy(
                items = current.items.map { item ->
                    val label = formatRelativeTime(item.createdAt, now, zone, strings)
                    if (label == item.comment.timeLabel) item else item.copy(comment = item.comment.copy(timeLabel = label))
                },
            )
        }
    }

    fun update(commentId: String, transform: (CommentUi) -> CommentUi): Boolean {
        var found = false
        change { current ->
            current.copy(
                items = current.items.map { item ->
                    if (item.id != commentId) item else item.copy(comment = transform(item.comment)).also { found = true }
                },
            )
        }
        return found
    }

    fun find(commentId: String): ProfileCommentUi? = list.items.firstOrNull { it.id == commentId }
}
