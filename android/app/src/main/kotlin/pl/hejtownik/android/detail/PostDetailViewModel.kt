package pl.hejtownik.android.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.formatRelativeTime
import pl.hejtownik.android.feed.maskReasonOf
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.interact.toFailureReason
import pl.hejtownik.android.interact.PostFlags
import pl.hejtownik.android.comment.CommentEditDraft
import pl.hejtownik.android.comment.KeptImage
import pl.hejtownik.android.editor.KnownPeople
import pl.hejtownik.android.editor.noteUser
import pl.hejtownik.android.profile.hejtoImageOrNull
import pl.hejtownik.android.owncontent.OwnContentActions
import pl.hejtownik.core.repo.EditableText
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.SnackbarAction
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.withFlags
import pl.hejtownik.android.notifications.UnreadCountRefresher
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.android.useractions.withoutAuthors
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.repo.CommentOrder
import pl.hejtownik.core.repo.MAX_COMMENTS_LIMIT
import pl.hejtownik.core.repo.commentThread
import pl.hejtownik.core.repo.NotificationRepository
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.designsystem.component.CommentUi
import java.time.ZoneId
import kotlin.time.Clock
import kotlin.time.Instant

class PostDetailViewModel(
    private val slug: String,
    private val fromNotification: Boolean,
    private val posts: PostRepository,
    private val notifications: NotificationRepository,
    private val sessionManager: SessionManager,
    private val interactions: PostInteractions,
    private val unreadCount: UnreadCountRefresher,
    private val applicationScope: CoroutineScope,
    private val strings: FeedStrings,
    private val savedState: SavedStateHandle,
    private val contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val blocked: BlockedUsersStore = BlockedUsersStore(),
    private val focusComment: String? = null,
    private val knownPeople: KnownPeople = KnownPeople(),
) : ViewModel() {

    private val _state = MutableStateFlow(restoredState())
    val state: StateFlow<PostDetailUiState> = _state.asStateFlow()

    private var rawPost: Post? = null
    private var revealed: Boolean = restoredRevealed()

    private val seen = HashSet<String>()

    private val createdAt = HashMap<String, Instant>()
    private var nextPage = 1

    private var pageLimit = MAX_COMMENTS_LIMIT

    private var postGeneration = 0
    private var commentsGeneration = 0
    private var postJob: Job? = null
    private var firstCommentsJob: Job? = null
    private var appendJob: Job? = null

    private var postRefreshing = false
    private var commentsRefreshing = false

    private val rawComments = HashMap<String, Comment>()

    val own = OwnContentActions(slug, posts, sessionManager, interactions, applicationScope, rawPost = { rawPost }, clock = clock)

    private var scrollRequests = 0

    private var newNotifiedComments: List<String>? = null
    private var readNotifiedComments: List<String>? = null
    private var newNotificationCount = 0
    private var readAsked = false
    private var readMarkStarted = false
    private var firstCommentsShown = false
    private var anchorDecided = false

    private var stepper: UnreadStepper? = null
    private var barDismissed = false
    private var stepNotFound = false
    private var stepJob: Job? = null

    init {
        loadPost(refreshing = false)
        loadFirstComments(refreshing = false)
        loadNotifiedComments()
        reloadWhenTheSessionChanges()
        followTheStore()
        showTheThreadWhenTheViewerComments()
        mirrorOwnContent()
    }

    private fun mirrorOwnContent() {
        viewModelScope.launch { own.state.collect { ui -> _state.update { it.copy(own = ui) } } }
        viewModelScope.launch {
            interactions.ownContentChanged.filter { it.slug == slug }.collect { event ->
                if (_state.value.loadState != PostLoadState.Content) return@collect
                when (event.change) {
                    OwnChange.PostEdited -> loadPost(refreshing = true)
                    OwnChange.CommentEdited, OwnChange.CommentDeleted -> loadFirstComments(refreshing = true)
                    OwnChange.PostDeleted -> Unit
                }
            }
        }
    }

    fun votePoll(option: Int, onRequireLogin: () -> Unit) {
        if (!isLoggedIn()) {
            onRequireLogin()
            return
        }
        val poll = rawPost?.poll ?: return
        if (poll.hasVoted || poll.isClosed || _state.value.pollVoting || poll.options.none { it.num == option }) return
        _state.update { it.copy(pollVoting = true) }
        applicationScope.launch {
            val result = posts.votePoll(poll.uuid, option)
            _state.update { it.copy(pollVoting = false) }
            when {
                result is ApiResult.Ok -> showVote(poll.uuid, option)
                result is ApiResult.Err && result.error == ApiError.Conflict -> loadPost(refreshing = true)
                result is ApiResult.Err && (result.error == ApiError.Unauthorized || result.error is ApiError.LoginFailed) -> onRequireLogin()
                result is ApiResult.Err -> interactions.announce(
                    SnackbarMessage(SnackbarText.WriteFailed(WriteKind.PollVote, result.error.toFailureReason(), slug)),
                )
            }
        }
    }

    private fun showVote(pollUuid: String, option: Int) {
        val raw = rawPost ?: return
        val poll = raw.poll?.takeIf { it.uuid == pollUuid } ?: return
        val updated = raw.copy(poll = poll.withVote(option))
        rawPost = updated
        val ui = mapPost(updated)
        _state.update { it.copy(post = ui) }
    }

    fun commentForEdit(commentId: String): CommentEditDraft? {
        val comment = rawComments[commentId] ?: return null

        val source = EditableText.of(comment.content.ifBlank { comment.contentPlain })
        val pictures = comment.images.sortedBy { it.position ?: Int.MAX_VALUE }.filter { it.uuid != null }
        return CommentEditDraft(
            commentId = commentId,
            text = source.text,
            parent = comment.parent,
            imageUuids = pictures.mapNotNull { it.uuid },
            source = source,
            images = pictures.map { KeptImage(it.uuid.orEmpty(), it.bestFor(THUMBNAIL_MIN_WIDTH)?.hejtoImageOrNull()) },
            imagesUnknown = comment.images.any { it.uuid.isNullOrBlank() },
        )
    }

    private fun reloadWhenTheSessionChanges() {

        var shownForLoggedIn = isLoggedIn()
        viewModelScope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                if (loggedIn != shownForLoggedIn) {
                    shownForLoggedIn = loggedIn
                    reloadForNewSession()
                }
            }
        }
    }

    private fun reloadForNewSession() {
        if (_state.value.loadState == PostLoadState.Content) {
            loadPost(refreshing = true)
            loadFirstComments(refreshing = true)
        } else {
            reloadEverything()
        }
    }

    fun refresh() {
        val current = _state.value
        if (current.refreshing) return
        when (current.loadState) {
            PostLoadState.Loading -> return
            PostLoadState.Content -> {
                loadPost(refreshing = true)
                loadFirstComments(refreshing = true)
            }
            PostLoadState.NotFound, is PostLoadState.Error -> reloadEverything()
        }
    }

    fun retry() {
        val current = _state.value
        when {
            current.loadState is PostLoadState.Error || current.loadState == PostLoadState.NotFound -> reloadEverything()
            current.comments.fetch is CommentsFetch.Failed -> loadFirstComments(refreshing = false)
            current.comments.appendError != null -> {
                _state.update { it.copy(comments = it.comments.copy(appendError = null)) }
                loadMoreComments()
            }
            current.refreshError != null -> refresh()
        }
    }

    private fun reloadEverything() {
        loadPost(refreshing = false)
        loadFirstComments(refreshing = false)
    }

    private fun loadPost(refreshing: Boolean) {
        postJob?.cancel()
        val generation = ++postGeneration
        val asked = interactions.store.stamp()
        postRefreshing = refreshing
        _state.update { current ->
            if (refreshing) {
                current.copy(refreshError = null, refreshing = true)
            } else {
                current.copy(loadState = PostLoadState.Loading, post = null, refreshError = null, refreshing = commentsRefreshing)
            }
        }
        postJob = viewModelScope.launch {
            when (val result = posts.post(slug)) {
                is ApiResult.Ok -> if (generation == postGeneration) showPost(result.value, asked)
                is ApiResult.Err -> if (generation == postGeneration) showPostError(result.error)
            }
        }
    }

    private fun showPost(fetched: Post, asked: Long) {

        val post = interactions.store.seed(fetched, asked)
        rawPost = post
        if (!blocked.isBlocked(post.author.username)) knownPeople.noteUser(post.author)
        postRefreshing = false
        val ui = mapPost(post)
        _state.update { it.copy(loadState = PostLoadState.Content, post = ui, refreshing = commentsRefreshing) }
        own.refreshEditable(rawComments.values)
    }

    private fun showPostError(error: ApiError) {
        postRefreshing = false
        _state.update { current ->
            when {
                error is ApiError.NotFound -> {
                    rawPost = null
                    current.copy(loadState = PostLoadState.NotFound, post = null, refreshing = commentsRefreshing)
                }

                current.post != null -> current.copy(refreshError = error.toFeedError(), refreshing = commentsRefreshing)
                else -> current.copy(loadState = PostLoadState.Error(error.toFeedError()), refreshing = commentsRefreshing)
            }
        }
    }

    private fun loadFirstComments(refreshing: Boolean) {
        appendJob?.cancel()
        firstCommentsJob?.cancel()
        val generation = ++commentsGeneration
        val order = _state.value.order
        commentsRefreshing = refreshing
        _state.update { current ->
            val comments = if (refreshing) {
                current.comments.copy(appending = false, appendError = null)
            } else {
                CommentsUiState(fetch = CommentsFetch.Loading)
            }
            current.copy(comments = comments, refreshing = postRefreshing || commentsRefreshing)
        }
        firstCommentsJob = viewModelScope.launch {
            when (val result = posts.commentThread(slug, order)) {
                is ApiResult.Ok -> if (generation == commentsGeneration) showFirstComments(result.value)
                is ApiResult.Err -> if (generation == commentsGeneration) showFirstCommentsError(result.error)
            }
        }
    }

    private fun showFirstComments(page: Page<Comment>) {
        seen.clear()
        createdAt.clear()
        rawComments.clear()
        val items = mapComments(page.items)
        nextPage = 2
        pageLimit = page.limit
        commentsRefreshing = false
        _state.update {
            it.copy(
                comments = CommentsUiState(items = items, fetch = CommentsFetch.Loaded, endReached = endOf(page)),
                refreshing = postRefreshing,
            )
        }
        firstCommentsShown = true
        decideAnchor()
        markNewNotificationsRead()
    }

    private fun loadNotifiedComments() {
        if (!isLoggedIn()) return
        viewModelScope.launch {
            val fresh = when (val result = notifications.forPost(slug, status = "new")) {
                is ApiResult.Ok -> result.value.items
                is ApiResult.Err -> emptyList()
            }
            newNotificationCount = fresh.size
            newNotifiedComments = fresh.mapNotNull { it.commentUuid?.takeIf(String::isNotEmpty) }

            stepper = UnreadStepper(
                fresh.sortedWith(compareBy(nullsLast()) { it.createdAt }).mapNotNull { it.commentUuid?.takeIf(String::isNotEmpty) }.distinct(),
            )
            publishBar()
            decideAnchor()
            markNewNotificationsRead()
        }
    }

    private suspend fun askReadNotifiedComments(): List<String> =
        when (val result = notifications.forPost(slug, status = "read")) {
            is ApiResult.Ok -> result.value.items.mapNotNull { it.commentUuid?.takeIf(String::isNotEmpty) }
            is ApiResult.Err -> emptyList()
        }

    private fun markNewNotificationsRead() {
        if (readMarkStarted || !firstCommentsShown || newNotifiedComments == null) return
        readMarkStarted = true
        if (newNotificationCount == 0) return

        applicationScope.launch {
            notifications.markPostRead(slug)
            unreadCount.refresh()
        }
    }

    private fun decideAnchor() {
        if (focusComment != null) return focusOnRequestedComment(focusComment)
        if (!fromNotification || anchorDecided || !firstCommentsShown) return
        val fresh = newNotifiedComments ?: return
        fresh.firstOrNull { it in seen }?.let { return anchorAt(it) }
        val read = readNotifiedComments
        if (read == null) {
            if (!readAsked) {
                readAsked = true
                viewModelScope.launch {
                    readNotifiedComments = askReadNotifiedComments()
                    decideAnchor()
                }
            }
            return
        }
        anchorDecided = true
        read.firstOrNull { it in seen }?.let { anchorAt(it) }
    }

    private fun focusOnRequestedComment(commentId: String) {
        if (anchorDecided || !firstCommentsShown) return
        anchorDecided = true
        viewModelScope.launch {
            if (loadUntilFound(commentId, MAX_FOCUS_PAGES) != StepLoad.Found) return@launch
            openAncestorsOf(commentId)
            _state.update { it.copy(anchor = CommentAnchor(id = ++scrollRequests, commentId = commentId)) }
        }
    }

    private fun anchorAt(commentId: String) {
        anchorDecided = true

        stepper?.visit(commentId)
        stepNotFound = false
        _state.update { it.copy(anchor = CommentAnchor(id = ++scrollRequests, commentId = commentId)) }
        publishBar()
    }

    private fun publishBar() {
        val bar = if (barDismissed) null else stepper?.bar(stepNotFound)
        _state.update { if (it.unread == bar) it else it.copy(unread = bar) }
    }

    fun nextUnread() = stepUnread { it.next() }

    fun previousUnread() = stepUnread { it.previous() }

    fun dismissUnread() {
        barDismissed = true
        stepJob?.cancel()
        publishBar()
    }

    private fun stepUnread(pick: (UnreadStepper) -> String?) {
        val walk = stepper ?: return
        if (stepJob?.isActive == true || _state.value.comments.fetch != CommentsFetch.Loaded) return
        val target = pick(walk) ?: return
        stepJob = viewModelScope.launch {
            when (loadUntilFound(target)) {
                StepLoad.Unavailable -> return@launch
                StepLoad.Missing -> {

                    walk.visit(target)
                    stepNotFound = true
                    publishBar()
                }
                StepLoad.Found -> {

                    openAncestorsOf(target)
                    walk.visit(target)
                    stepNotFound = false
                    _state.update { it.copy(anchor = CommentAnchor(id = ++scrollRequests, commentId = target)) }
                    publishBar()
                }
            }
        }
    }

    private enum class StepLoad { Found, Missing, Unavailable }

    private suspend fun loadUntilFound(commentId: String, maxPages: Int = MAX_STEP_PAGES): StepLoad {
        var pages = 0
        while (findComment(_state.value.comments.items, commentId) == null) {
            val comments = _state.value.comments
            if (comments.endReached) return StepLoad.Missing
            if (pages >= maxPages) return StepLoad.Missing
            if (comments.appending) {

                _state.first { !it.comments.appending }
                continue
            }
            if (!mayAppendComments()) return StepLoad.Unavailable
            pages++
            appendNextComments()
            if (_state.value.comments.appendError != null) return StepLoad.Unavailable
        }
        return StepLoad.Found
    }

    fun anchorHandled(id: Int) {
        _state.update { if (it.anchor?.id == id) it.copy(anchor = null) else it }
    }

    private fun showFirstCommentsError(error: ApiError) {
        val kind = error.toFeedError()
        commentsRefreshing = false
        _state.update { current ->
            if (current.comments.fetch == CommentsFetch.Loaded) {

                current.copy(refreshError = kind, refreshing = postRefreshing)
            } else {
                current.copy(comments = current.comments.copy(fetch = CommentsFetch.Failed(kind)), refreshing = postRefreshing)
            }
        }
    }

    fun loadMoreComments() {
        if (!mayAppendComments()) return
        appendJob = viewModelScope.launch { appendNextComments() }
    }

    private fun mayAppendComments(): Boolean {
        val current = _state.value
        val comments = current.comments

        return comments.fetch == CommentsFetch.Loaded && !comments.endReached && !comments.appending &&
            comments.appendError == null && !current.refreshing
    }

    private suspend fun appendNextComments(): Boolean {
        if (!mayAppendComments()) return false
        val generation = commentsGeneration
        val page = nextPage
        val order = _state.value.order
        _state.update { it.copy(comments = it.comments.copy(appending = true)) }
        return when (val result = posts.comments(slug, page = page, order = order, pageSize = pageLimit)) {
            is ApiResult.Ok -> if (generation == commentsGeneration) {
                showNextComments(result.value, page)
                !_state.value.comments.endReached
            } else {
                false
            }
            is ApiResult.Err -> {
                if (generation == commentsGeneration) {
                    _state.update { it.copy(comments = it.comments.copy(appending = false, appendError = result.error.toFeedError())) }
                }
                false
            }
        }
    }

    private fun showNextComments(page: Page<Comment>, pageNumber: Int) {
        val added = mapComments(page.items)
        nextPage = pageNumber + 1
        _state.update {
            it.copy(comments = it.comments.copy(items = it.comments.items + added, appending = false, endReached = endOf(page)))
        }
    }

    private fun endOf(page: Page<Comment>): Boolean = !page.hasNext || page.items.isEmpty()

    fun setOrder(order: CommentOrder) {
        if (order == _state.value.order) return
        savedState[KEY_ORDER] = order.name
        _state.update { it.copy(order = order) }

        firstCommentsShown = false
        loadFirstComments(refreshing = false)
    }

    fun toggleCollapsed(commentId: String) {
        val collapsed = _state.value.collapsed.let { if (commentId in it) it - commentId else it + commentId }
        savedState[KEY_COLLAPSED] = ArrayList(collapsed)
        _state.update { it.copy(collapsed = collapsed) }
    }

    fun reveal() {
        val post = rawPost ?: return
        if (maskReasonOf(post, contentPreferences.preferences.value.blurNsfw) == null || revealed) return
        revealed = true
        savedState[KEY_REVEALED] = true
        val ui = mapPost(post)
        _state.update { it.copy(post = ui) }
    }

    fun toggleLike(wantsLiked: Boolean, onRequireLogin: () -> Unit) {
        interactions.toggleLike(slug, wantsLiked, onRequireLogin)
        showStoredFlags()
    }

    fun toggleFavorite(wantsFavorited: Boolean, onRequireLogin: () -> Unit) {
        interactions.toggleFavorite(slug, wantsFavorited, onRequireLogin)
        showStoredFlags()
    }

    fun toggleFollow(wantsFollowed: Boolean, onRequireLogin: () -> Unit) {
        interactions.toggleFollow(slug, wantsFollowed, onRequireLogin)
        showStoredFlags()
    }

    fun toggleCommentLike(commentId: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) {
        var countBefore = 0
        interactions.toggleCommentLike(
            slug = slug,
            commentId = commentId,
            wantsLiked = wantsLiked,
            apply = apply@{
                val comment = findComment(_state.value.comments.items, commentId) ?: return@apply false
                if (!comment.likesEnabled || comment.liked == wantsLiked) return@apply false
                countBefore = comment.likeCount
                updateComment(commentId) { it.withLike(wantsLiked, (countBefore + if (wantsLiked) 1 else -1).coerceAtLeast(0)) }
                true
            },

            rollback = { updateComment(commentId) { if (it.liked == wantsLiked) it.withLike(!wantsLiked, countBefore) else it } },
            onRequireLogin = onRequireLogin,
        )
    }

    private fun followTheStore() {
        viewModelScope.launch {
            interactions.store.state.map { it[slug] }.distinctUntilChanged().collect { showFlags(it) }
        }
    }

    private fun showStoredFlags() = showFlags(interactions.store.get(slug))

    private fun showFlags(flags: PostFlags?) {
        val raw = rawPost
        if (flags == null || raw == null) return
        val updated = raw.withFlags(flags)
        if (updated === raw) return
        rawPost = updated
        _state.update { current ->
            current.copy(
                post = current.post?.copy(
                    liked = flags.liked,
                    likeCount = flags.likeCount,
                    favorited = flags.favorited,
                    followed = flags.followed,
                    commentCount = flags.commentCount,
                ),
            )
        }
    }

    private fun isLoggedIn(): Boolean = sessionManager.state.value is SessionState.LoggedIn

    private fun updateComment(commentId: String, transform: (CommentUi) -> CommentUi) {
        _state.update { current ->
            val updated = current.comments.items.withUpdated(commentId, transform)
            if (updated === current.comments.items) current else current.copy(comments = current.comments.copy(items = updated))
        }
    }

    private fun CommentUi.withLike(liked: Boolean, count: Int): CommentUi = copy(liked = liked, likeCount = count)

    private fun showTheThreadWhenTheViewerComments() {
        viewModelScope.launch {
            interactions.commentPosted.filter { it == slug }.collect {
                if (_state.value.loadState != PostLoadState.Content) return@collect
                postedCommentId = null
                interactions.announce(
                    SnackbarMessage(
                        text = SnackbarText.CommentPosted(slug),
                        action = SnackbarAction(SnackbarActionLabel.Show) { showNewComment() },
                    ),
                )
                revealPostedComment()
            }
        }
    }

    private var postedCommentId: String? = null

    private suspend fun revealPostedComment() {
        val before = HashSet(seen)
        for (attempt in 0..POSTED_RETRIES) {
            if (attempt > 0) delay(POSTED_RETRY_DELAY_MS)
            loadFirstComments(refreshing = true)
            firstCommentsJob?.join()
            val added = seen.filter { it !in before }
            if (added.isEmpty()) continue
            val viewer = (sessionManager.state.value as? SessionState.LoggedIn)?.username
            val mine = added.filter { id -> viewer != null && rawComments[id]?.author?.username.equals(viewer, ignoreCase = true) }
            val id = (mine.ifEmpty { added }).maxByOrNull { createdAt[it] ?: Instant.DISTANT_PAST } ?: continue
            postedCommentId = id
            anchorPosted(id)
            return
        }
    }

    private fun anchorPosted(commentId: String) {
        openAncestorsOf(commentId)
        _state.update { it.copy(anchor = CommentAnchor(id = ++scrollRequests, commentId = commentId)) }
    }

    private fun openAncestorsOf(commentId: String) {
        val hidden = ancestorsOf(_state.value.comments.items, commentId).orEmpty().filter { it in _state.value.collapsed }
        if (hidden.isEmpty()) return
        val collapsed = _state.value.collapsed - hidden.toSet()
        savedState[KEY_COLLAPSED] = ArrayList(collapsed)
        _state.update { it.copy(collapsed = collapsed) }
    }

    fun showNewComment() {
        postedCommentId?.takeIf { findComment(_state.value.comments.items, it) != null }?.let { return anchorPosted(it) }
        val order = _state.value.order
        appendJob?.cancel()
        appendJob = viewModelScope.launch {
            if (order == CommentOrder.Oldest) {
                for (round in 1..MAX_JUMP_PAGES) {

                    _state.first { !it.refreshing && !it.comments.appending }
                    if (!appendNextComments()) break
                }
            }
            val target = if (order == CommentOrder.Oldest) ScrollTarget.CommentsEnd else ScrollTarget.CommentsStart
            _state.update { it.copy(scrollRequest = ScrollRequest(id = ++scrollRequests, target = target)) }
        }
    }

    fun scrollHandled(id: Int) {
        _state.update { if (it.scrollRequest?.id == id) it.copy(scrollRequest = null) else it }
    }

    fun relabel() {
        val now = clock.now()
        val zone = zone()
        own.refreshEditable(rawComments.values)
        val raw = rawPost
        _state.update { current ->
            val post = if (raw != null && current.post != null) {
                val label = formatRelativeTime(raw.createdAt, now, zone, strings)
                if (label == current.post.timeLabel) current.post else current.post.copy(timeLabel = label)
            } else {
                current.post
            }
            val items = current.comments.items.relabeled(now, zone)
            if (post === current.post && items === current.comments.items) {
                current
            } else {
                current.copy(post = post, comments = current.comments.copy(items = items))
            }
        }
    }

    private fun List<CommentUi>.relabeled(now: Instant, zone: ZoneId): List<CommentUi> {
        var changed = false
        val result = map { comment ->
            val written = createdAt[comment.id]
            val label = if (written != null) formatRelativeTime(written, now, zone, strings) else comment.timeLabel
            val replies = if (comment.replies.isEmpty()) comment.replies else comment.replies.relabeled(now, zone)
            if (label == comment.timeLabel && replies === comment.replies) {
                comment
            } else {
                changed = true
                comment.copy(timeLabel = label, replies = replies)
            }
        }
        return if (changed) result else this
    }

    private fun mapPost(post: Post) = post.toPostDetailUi(clock.now(), zone(), strings, revealed, contentPreferences.preferences.value.blurNsfw)

    private fun mapComments(fetched: List<Comment>): List<CommentUi> {
        recordCreatedAt(fetched)

        return fetched.withoutAuthors(blocked::isBlocked).toCommentTree(clock.now(), zone(), strings, seen, showRanks = contentPreferences.preferences.value.showRanksInComments, moderation = strings.moderation)
    }

    private fun recordCreatedAt(fetched: List<Comment>) {

        val pending = ArrayList<Comment>(fetched)
        while (pending.isNotEmpty()) {
            val comment = pending.removeAt(pending.lastIndex)
            createdAt.putIfAbsent(comment.uuid, comment.createdAt)
            if (!blocked.isBlocked(comment.author.username)) knownPeople.noteUser(comment.author)
            rawComments[comment.uuid] = comment
            pending.addAll(comment.replies)
        }
        own.refreshEditable(rawComments.values)
    }

    private fun restoredState(): PostDetailUiState {
        val order = (savedState.get<Any?>(KEY_ORDER) as? String)?.let { name -> CommentOrder.entries.firstOrNull { it.name == name } }
        val collapsed = (savedState.get<Any?>(KEY_COLLAPSED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty()
        return PostDetailUiState(slug = slug, order = order ?: PostDetailUiState.DefaultCommentOrder, collapsed = collapsed)
    }

    private fun restoredRevealed(): Boolean = savedState.get<Any?>(KEY_REVEALED) as? Boolean ?: false

    companion object {

        private const val THUMBNAIL_MIN_WIDTH = 200

        internal const val KEY_ORDER = "detail_order"
        internal const val KEY_COLLAPSED = "detail_collapsed"
        internal const val KEY_REVEALED = "detail_revealed"

        const val MAX_STEP_PAGES = 5

        const val MAX_FOCUS_PAGES = 25

        const val MAX_JUMP_PAGES = 15

        const val POSTED_RETRIES = 2
        const val POSTED_RETRY_DELAY_MS = 1_500L
    }
}

internal fun findComment(roots: List<CommentUi>, id: String): CommentUi? {
    val pending = ArrayList<CommentUi>(roots)
    while (pending.isNotEmpty()) {
        val comment = pending.removeAt(pending.lastIndex)
        if (comment.id == id) return comment
        pending.addAll(comment.replies)
    }
    return null
}

internal data class CommentPlaceUi(val depth: Int, val rootId: String)

internal fun commentPlaceIn(roots: List<CommentUi>, id: String): CommentPlaceUi? {
    for (root in roots) {
        val found = findComment(listOf(root), id) ?: continue
        return CommentPlaceUi(found.depth, root.id)
    }
    return null
}

internal fun List<CommentUi>.withUpdated(id: String, transform: (CommentUi) -> CommentUi): List<CommentUi> {
    var found = false
    val result = map { comment ->
        when {
            found -> comment
            comment.id == id -> {
                found = true
                transform(comment)
            }
            comment.replies.isEmpty() -> comment
            else -> {
                val updated = comment.replies.withUpdated(id, transform)
                if (updated === comment.replies) {
                    comment
                } else {
                    found = true
                    comment.copy(replies = updated)
                }
            }
        }
    }
    return if (found) result else this
}
