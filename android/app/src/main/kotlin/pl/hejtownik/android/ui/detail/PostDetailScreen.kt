package pl.hejtownik.android.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.content.Context
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.editor.rememberCompletionController
import pl.hejtownik.android.R
import pl.hejtownik.android.comment.CommentComposerViewModel
import pl.hejtownik.android.ui.messages.rememberPickedPictures
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.ui.useractions.ReportHost
import pl.hejtownik.android.summon.SummonRequest
import pl.hejtownik.android.ui.summon.SummonSheet
import pl.hejtownik.android.useractions.ReportViewModel
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.ReportTarget
import pl.hejtownik.android.moderation.ContentModerationViewModel
import pl.hejtownik.designsystem.component.HejtoPoll
import pl.hejtownik.designsystem.component.HejtoQuotableSelection
import pl.hejtownik.android.owncontent.DeleteTarget
import pl.hejtownik.android.ui.owncontent.DeleteOwnContentDialog
import pl.hejtownik.android.moderation.ModerationEffectTexts
import pl.hejtownik.android.moderation.ModerationTarget
import pl.hejtownik.android.ui.SecureWindowWhile
import pl.hejtownik.android.ui.moderation.ContentModerationSheet
import pl.hejtownik.android.ui.moderation.ModerationFlowHost
import pl.hejtownik.core.moderation.DecisionTarget
import pl.hejtownik.core.moderation.ModerationFlowState
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.android.detail.CommentsSection
import pl.hejtownik.android.detail.FocusComment
import pl.hejtownik.android.detail.SimilarPostsUiState
import pl.hejtownik.android.detail.SimilarPostsViewModel
import pl.hejtownik.android.detail.CommentAnchor
import pl.hejtownik.android.detail.ScrollTarget
import pl.hejtownik.android.detail.PostDetailUiState
import pl.hejtownik.android.detail.PostDetailViewModel
import pl.hejtownik.android.detail.PostLoadState
import pl.hejtownik.android.detail.commentPlaceIn
import pl.hejtownik.android.detail.commentsHeaderIndex
import pl.hejtownik.android.detail.showsLinkCard
import pl.hejtownik.android.media.MediaPlayback
import pl.hejtownik.android.media.playbackId
import pl.hejtownik.android.ui.media.PlayableMedia
import pl.hejtownik.android.ui.media.rememberMediaPlayback
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.nav.ReactionTarget
import pl.hejtownik.android.detail.ScrollRequest
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.FeedFooter
import pl.hejtownik.android.ui.feed.FeedRefreshErrorBar
import pl.hejtownik.android.ui.feed.messageRes
import pl.hejtownik.designsystem.component.HejtoImageViewer
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.media.LongPressImageSave
import pl.hejtownik.android.ui.media.SavableImageViewer
import pl.hejtownik.android.ui.openHejtoLink
import pl.hejtownik.android.ui.postHeroModifiers
import pl.hejtownik.core.repo.CommentOrder
import pl.hejtownik.designsystem.component.CommentRowUi
import pl.hejtownik.designsystem.component.DetailImageUi
import pl.hejtownik.designsystem.component.HejtoCommentItem
import pl.hejtownik.designsystem.component.HejtoImageCarousel
import pl.hejtownik.designsystem.component.HejtoLinkCard
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoMaskedPanel
import pl.hejtownik.designsystem.component.HejtoOfferCard
import pl.hejtownik.designsystem.component.HejtoPostBottomBar
import pl.hejtownik.designsystem.component.HejtoPostHeader
import pl.hejtownik.designsystem.component.HejtoPostMoreMenu
import pl.hejtownik.designsystem.component.HejtoPostSkeleton
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.component.HejtoPostTopBar
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.component.hejtoPostTopBarScrollBehavior
import pl.hejtownik.designsystem.component.postBarShowsAuthor
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.component.HejtoTagLabels
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.component.flattenComments
import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.markdown.HejtoMarkdown
import pl.hejtownik.designsystem.markdown.hejtoPostUrl
import pl.hejtownik.designsystem.markdown.openExternalUrl
import pl.hejtownik.designsystem.markdown.shareText
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.text.splitMarkdownBlocks
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import pl.hejtownik.android.ui.route.ExternalLeaveGate
import pl.hejtownik.android.ui.route.LeaveKind
import pl.hejtownik.android.ui.route.LocalExternalLeave

private const val PrefetchDistance = 4

private val BottomSpaceAboveBar = HejtoSpacing.m

private val SideMargin = HejtoSpacing.screenMargin

private const val CommentsGraceMillis = 2_500L

private const val HighlightMillis = 3_000L

private val SectionPadding = PaddingValues(horizontal = SideMargin, vertical = HejtoSpacing.s)
private val TextPadding = PaddingValues(horizontal = SideMargin, vertical = HejtoSpacing.xs)

private val CommentOrders = listOf(CommentOrder.Oldest, CommentOrder.Newest, CommentOrder.MostLiked)

@Composable
fun PostDetailScreen(
    slug: String,
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    fromNotification: Boolean = false,
    commentUuid: String? = null,
    viewModel: PostDetailViewModel = koinViewModel(
        parameters = {
            when {
                commentUuid != null -> parametersOf(slug, FocusComment(commentUuid))
                fromNotification -> parametersOf(slug, true)
                else -> parametersOf(slug)
            }
        },
    ),
    composer: CommentComposerViewModel = koinViewModel(parameters = { parametersOf(slug) }),
    similarViewModel: SimilarPostsViewModel = koinViewModel(parameters = { parametersOf(slug) }),
    reportViewModel: ReportViewModel = koinViewModel(),
    moderationViewModel: ContentModerationViewModel = koinViewModel(),
    moderationTexts: ModerationEffectTexts = koinInject(),
    viewer: ViewerStore = koinInject(),
    sessions: SessionManager = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val composerState by composer.state.collectAsStateWithLifecycle()
    val commentCompletion = rememberCompletionController()
    val pickedPictures = rememberPickedPictures()
    val openPicker = rememberCommentImagePicker(remaining = composerState.imageLimit - composerState.imageCount, onPicked = composer::addImages)
    val similar by similarViewModel.state.collectAsStateWithLifecycle()
    val viewerName by viewer.username.collectAsStateWithLifecycle()
    val loggedIn by sessions.state.collectAsStateWithLifecycle()


    val moderatorLevel by viewer.moderatorLevel.collectAsStateWithLifecycle()
    val post = state.post
    val postTarget = remember(slug, post?.authorName, post?.deletedNotice) {
        post?.let { ModerationTarget(DecisionTarget.Post, slug, slug, it.authorName, it.deletedNotice != null) }
    }
    val commentTargets = remember(slug, state.comments.items) { commentTargetsOf(slug, state.comments.items) }

    val isOwnPost = viewerName != null && post != null && viewerName.equals(post.authorName, ignoreCase = true)
    val ownCommentIds = remember(viewerName, state.comments.items) { ownCommentIdsOf(viewerName, state.comments.items) }
    var summonOpen by rememberSaveable(slug) { mutableStateOf(false) }
    val reports = remember(reportViewModel, viewerName, loggedIn is SessionState.LoggedIn, slug, onRequireLogin, moderatorLevel, postTarget, commentTargets, isOwnPost, ownCommentIds, state.own, navigation) {
        DetailReportActions(
            onModeratePost = postTarget?.takeIf { moderationViewModel.offered(it) }?.let { t -> { moderationViewModel.open(t) } },
            onModeratableComments = commentTargets.filterValues { moderationViewModel.offered(it) }.keys,
            onModerateComment = if (commentTargets.values.any { moderationViewModel.offered(it) }) { id -> commentTargets[id]?.let(moderationViewModel::open) } else null,
            onEditPost = if (isOwnPost && state.own.postEditable) ({ openPostEditor(loggedIn is SessionState.LoggedIn, slug, navigation, onRequireLogin) }) else null,
            onDeletePost = if (isOwnPost) ({ viewModel.own.askDelete(DeleteTarget.ThePost, onRequireLogin) }) else null,
            ownComments = ownCommentIds,
            editableOwnComments = ownCommentIds.filterTo(HashSet()) { it in state.own.editableComments },
            onEditComment = { id ->
                viewModel.commentForEdit(id)?.let { composer.startEdit(it.commentId, it.text, it.parent, it.imageUuids, onRequireLogin, it.source, it.kept, it.imagesUnknown) }
            },
            onDeleteComment = { id -> viewModel.own.askDelete(DeleteTarget.TheComment(id), onRequireLogin) },
            onPost = { reportViewModel.start(ReportTarget.Post(slug), onRequireLogin) },
            onComment = { commentId -> reportViewModel.start(ReportTarget.Comment(commentId), onRequireLogin) },
            viewerName = viewerName,
            loggedIn = loggedIn is SessionState.LoggedIn,
            onSummon = { summonOpen = true },
        )
    }
    if (summonOpen && post != null) {
        SummonSheet(request = SummonRequest(slug = slug, authorName = post.authorName, viewerName = viewerName), onDismiss = { summonOpen = false })
    }
    PostDetailContent(
        state = state,
        similar = similar,
        signedIn = loggedIn is SessionState.LoggedIn,
        commentArea = {
            CommentBar(
                state = composerState,
                onDraftChange = composer::onDraftChange,
                onSend = { composer.send(onRequireLogin) },
                onClearReply = composer::clearReply,
                onRequireLogin = onRequireLogin,
                onCancelEdit = composer::cancelEdit,
                initialSelection = composer.savedSelection(),
                onSelectionChange = composer::onSelectionChange,
                initialPreviewing = composer.savedPreviewing(),
                onPreviewingChange = composer::onPreviewingChange,
                pictures = pickedPictures,
                onPickImages = openPicker,
                onRemoveImage = composer::removeImage,
                onRemoveKeptImage = composer::removeKeptImage,
                completion = commentCompletion,
            )
        },
        onReply = { commentId, authorName ->


            val place = commentPlaceIn(state.comments.items, commentId)
            if (place != null) composer.reply(commentId, authorName, onRequireLogin, depth = place.depth, threadRootId = place.rootId)
        },
        onQuote = { commentId, authorName, text ->

            if (commentId == null) {
                composer.quote(text, authorName, commentId = null, onRequireLogin = onRequireLogin)
            } else {
                commentPlaceIn(state.comments.items, commentId)?.let { place ->
                    composer.quote(text, authorName, commentId = commentId, onRequireLogin = onRequireLogin, depth = place.depth, threadRootId = place.rootId)
                }
            }
        },
        onScrollHandled = viewModel::scrollHandled,
        onAnchorHandled = viewModel::anchorHandled,
        onPollVote = { option -> viewModel.votePoll(option, onRequireLogin) },
        onBack = onBack,
        navigation = navigation,
        onLikeToggle = { wantsLiked -> viewModel.toggleLike(wantsLiked, onRequireLogin) },
        onFavoriteToggle = { wants -> viewModel.toggleFavorite(wants, onRequireLogin) },
        onFollowToggle = { wants -> viewModel.toggleFollow(wants, onRequireLogin) },
        onCommentLikeToggle = { id, wantsLiked -> viewModel.toggleCommentLike(id, wantsLiked, onRequireLogin) },
        onToggleCollapse = viewModel::toggleCollapsed,
        onOrderChange = viewModel::setOrder,
        onReveal = viewModel::reveal,
        onRefresh = viewModel::refresh,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMoreComments,
        onResume = viewModel::relabel,
        modifier = modifier,
        reports = reports,
        onPreviousUnread = viewModel::previousUnread,
        onNextUnread = viewModel::nextUnread,
        onDismissUnread = viewModel::dismissUnread,
        saveMedia = true,
    )
    ReportHost(viewModel = reportViewModel, onRequireLogin = onRequireLogin)

    LaunchedEffect(state.own.postGone) { if (state.own.postGone) onBack() }
    state.own.confirmDelete?.let { target ->
        DeleteOwnContentDialog(
            target = target,
            deleting = state.own.deleting,
            onConfirm = { viewModel.own.confirmDelete(onRequireLogin = onRequireLogin) },
            onCancel = viewModel.own::cancelDelete,
        )
    }
    val moderationStep by moderationViewModel.step.collectAsStateWithLifecycle()
    val moderationFlow by moderationViewModel.flowState.collectAsStateWithLifecycle()
    val sheetStep = moderationStep

    SecureWindowWhile(secure = sheetStep != null || moderationFlow != ModerationFlowState.Idle)
    if (sheetStep != null && moderationFlow == ModerationFlowState.Idle) {
        ContentModerationSheet(
            step = sheetStep,
            onChoose = moderationViewModel::choose,
            onEdit = { reason, text -> moderationViewModel.edit(reason, text) },
            onSubmit = moderationViewModel::submitInput,
            onClose = moderationViewModel::close,
        )
    }
    ModerationFlowHost(
        state = moderationFlow,
        texts = moderationTexts,
        onConfirm = moderationViewModel::confirm,
        onCancel = moderationViewModel::cancelConfirmation,
        onAcknowledge = { if (moderationViewModel.acknowledge()) viewModel.refresh() },
    )
}

private fun ownCommentIdsOf(viewerName: String?, items: List<CommentUi>): Set<String> {
    if (viewerName == null) return emptySet()
    val out = HashSet<String>()
    val pending = ArrayList<CommentUi>(items)
    while (pending.isNotEmpty()) {
        val c = pending.removeAt(pending.lastIndex)
        if (c.authorName.equals(viewerName, ignoreCase = true)) out += c.id
        pending.addAll(c.replies)
    }
    return out
}

private fun commentTargetsOf(slug: String, items: List<CommentUi>): Map<String, ModerationTarget> {
    val out = HashMap<String, ModerationTarget>()
    fun walk(list: List<CommentUi>) {
        for (c in list) {
            out[c.id] = ModerationTarget(DecisionTarget.Comment, c.id, slug, c.authorName, c.deletedNotice != null)
            walk(c.replies)
        }
    }
    walk(items)
    return out
}

class DetailReportActions(
    val onPost: (() -> Unit)? = null,
    val onComment: ((commentId: String) -> Unit)? = null,
    val viewerName: String? = null,
    val loggedIn: Boolean = false,
    val onModeratePost: (() -> Unit)? = null,
    val onModerateComment: ((commentId: String) -> Unit)? = null,
    val onModeratableComments: Set<String> = emptySet(),
    val onEditPost: (() -> Unit)? = null,
    val onDeletePost: (() -> Unit)? = null,
    val onEditComment: ((commentId: String) -> Unit)? = null,
    val onDeleteComment: ((commentId: String) -> Unit)? = null,
    val ownComments: Set<String> = emptySet(),
    val editableOwnComments: Set<String> = emptySet(),
    val onSummon: (() -> Unit)? = null,
) {
    fun isViewer(authorName: String): Boolean =
        if (viewerName == null) loggedIn else viewerName.equals(authorName, ignoreCase = true)

    companion object {
        val None = DetailReportActions()
    }
}

@Composable
fun PostDetailContent(
    state: PostDetailUiState,
    similar: SimilarPostsUiState = SimilarPostsUiState(),
    commentArea: @Composable () -> Unit,
    onReply: (commentId: String, authorName: String) -> Unit,
    onScrollHandled: (requestId: Int) -> Unit,
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onLikeToggle: (wantsLiked: Boolean) -> Unit,
    onFavoriteToggle: (wantsFavorited: Boolean) -> Unit,
    onFollowToggle: (wantsFollowed: Boolean) -> Unit,
    onCommentLikeToggle: (commentId: String, wantsLiked: Boolean) -> Unit,
    onToggleCollapse: (commentId: String) -> Unit,
    onOrderChange: (CommentOrder) -> Unit,
    onReveal: () -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
    onAnchorHandled: (anchorId: Int) -> Unit = {},
    onPollVote: (option: Int) -> Unit = {},
    onQuote: ((commentId: String?, authorName: String, text: String) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    reports: DetailReportActions = DetailReportActions.None,
    signedIn: Boolean = true,
    onPreviousUnread: () -> Unit = {},
    onNextUnread: () -> Unit = {},
    onDismissUnread: () -> Unit = {},
    saveMedia: Boolean = false,
) {
    val context = LocalContext.current
    val leave = LocalExternalLeave.current
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val shareTitle = stringResource(R.string.detail_share_chooser)
    val hero = postHeroModifiers(state.slug)

    val shareUrl = if (state.post != null) hejtoPostUrl(state.slug) else null

    var viewerIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var viewerCommentImage by rememberSaveable { mutableStateOf<String?>(null) }

    var savePendingUrl by rememberSaveable { mutableStateOf<String?>(null) }

    var listShown by remember { mutableStateOf(state.contentSettled) }
    LaunchedEffect(state.contentSettled) { if (state.contentSettled) listShown = true }

    LaunchedEffect(state.loadState) {
        if (state.loadState == PostLoadState.Content) {
            delay(CommentsGraceMillis)
            listShown = true
        }
    }


    LifecycleResumeEffect(Unit) {
        onResume()
        onPauseOrDispose {}
    }


    val blocks = remember(state.post?.contentMarkdown) { splitMarkdownBlocks(state.post?.contentMarkdown.orEmpty()) }
    val topBarBehavior = hejtoPostTopBarScrollBehavior()


    val thresholdPx = with(LocalDensity.current) { (MinTouchTarget + HejtoSpacing.s).roundToPx() }
    val showAuthor by remember(listState, thresholdPx) {
        derivedStateOf { postBarShowsAuthor(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, thresholdPx) }
    }
    val post = state.post

    val commentsIndex = post?.let { commentsHeaderIndex(it, blocks.size, similarRow = similar.items.isNotEmpty()) }
    val jumpToComments: (() -> Unit)? = commentsIndex?.let { index ->
        {
            scope.launch {
                if (reducedMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index)
            }
        }
    }

    Scaffold(


        modifier = modifier.then(hero.container).nestedScroll(topBarBehavior.nestedScrollConnection),
        topBar = {
            HejtoPostTopBar(
                authorName = post?.authorName.orEmpty(),
                communityName = post?.communityName,
                showAuthor = showAuthor && post != null,
                onBack = onBack,
                scrollBehavior = topBarBehavior,
                actions = {

                    if (post != null && state.loadState == PostLoadState.Content) {
                        HejtoPostMoreMenu(
                            favorited = false,
                            followed = post.followed,
                            onFollowToggle = onFollowToggle,
                            onReport = reports.onPost?.takeUnless { reports.isViewer(post.authorName) },
                            onModerate = reports.onModeratePost,
                            onEdit = reports.onEditPost,
                            onDelete = reports.onDeletePost,
                            onSummon = reports.onSummon,
                            onOpenCommunity = post.communitySlug?.let { community -> { navigation.openCommunity(community) } },
                        )
                    }
                },
            )
        },

        bottomBar = {
            if (post != null && state.loadState == PostLoadState.Content) {
                HejtoPostBottomBar(
                    liked = post.liked,
                    likeCount = post.likeCount,
                    onLikeToggle = onLikeToggle,
                    commentCount = post.commentCount,
                    onCommentsClick = jumpToComments,
                    favorited = post.favorited,
                    onFavoriteToggle = onFavoriteToggle,
                    likesEnabled = post.likesEnabled,
                    favoritesEnabled = post.favoritesEnabled,
                    likeHaptics = signedIn,
                    onShowReactions = { navigation.openReactions(ReactionTarget.Post(state.slug)) },
                    onShare = shareUrl?.let { url -> { sharePost(context, leave, url, shareTitle) } },
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    commentArea = commentArea,
                )
            }
        },

        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        when (val load = state.loadState) {
            PostLoadState.Loading -> LoadingState(Modifier.padding(innerPadding))
            PostLoadState.NotFound -> NotFoundState(onBack = onBack, modifier = Modifier.padding(innerPadding))
            is PostLoadState.Error -> Box(Modifier.fillMaxSize().padding(innerPadding)) {
                FeedErrorState(kind = load.kind, onRetry = onRetry, modifier = Modifier.align(Alignment.TopCenter))
            }


            PostLoadState.Content -> if (!listShown) {
                LoadingState(Modifier.padding(innerPadding))
            } else {
                LoadNextNearTheEnd(listState, state, onLoadMore)
                val layoutDirection = LocalLayoutDirection.current
                HejtoPullToRefresh(
                    isRefreshing = state.refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize().padding(
                        start = innerPadding.calculateStartPadding(layoutDirection),
                        top = innerPadding.calculateTopPadding(),
                        end = innerPadding.calculateEndPadding(layoutDirection),
                    ),
                ) {
                    PostDetailList(
                        state = state,
                        similar = similar,
                        blocks = blocks,
                        signedIn = signedIn,
                        listState = listState,
                        contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding() + BottomSpaceAboveBar),
                        titleModifier = hero.title,
                        imageModifier = hero.image,
                        avatarModifier = hero.avatar,
                        navigation = navigation,
                        onCommentLikeToggle = onCommentLikeToggle,
                        onReply = onReply,
                        onScrollHandled = onScrollHandled,
                        onAnchorHandled = onAnchorHandled,
                        onToggleCollapse = onToggleCollapse,
                        onOrderChange = onOrderChange,
                        onReveal = onReveal,
                        onRetry = onRetry,
                        onOpenImage = { viewerIndex = it },
                        onOpenCommentImage = { viewerCommentImage = it },
                        onSaveImage = if (saveMedia) ({ url -> savePendingUrl = url }) else null,
                        reports = reports,
                        onPollVote = onPollVote,
                        onQuote = onQuote,
                    )


                    state.unread?.takeIf { post?.maskReason == null }?.let { bar ->
                        UnreadNotificationsBar(
                            bar = bar,
                            onPrevious = onPreviousUnread,
                            onNext = onNextUnread,
                            onDismiss = onDismissUnread,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }


                    state.refreshError?.let { kind ->
                        FeedRefreshErrorBar(
                            kind = kind,
                            onRetry = onRetry,
                            modifier = Modifier.align(Alignment.TopCenter).padding(SectionPadding),
                        )
                    }
                }
            }
        }
    }

    val index = viewerIndex
    if (post != null && index != null && post.images.isNotEmpty()) {
        if (saveMedia) {
            SavableImageViewer(images = post.images, startIndex = index, onDismiss = { viewerIndex = null })
        } else {
            HejtoImageViewer(images = post.images, startIndex = index, onDismiss = { viewerIndex = null })
        }
    }
    viewerCommentImage?.let { url ->
        if (saveMedia) {
            SavableImageViewer(images = listOf(DetailImageUi(url)), startIndex = 0, onDismiss = { viewerCommentImage = null })
        } else {
            HejtoImageViewer(images = listOf(DetailImageUi(url)), startIndex = 0, onDismiss = { viewerCommentImage = null })
        }
    }
    if (saveMedia) LongPressImageSave(pendingUrl = savePendingUrl, onConsumed = { savePendingUrl = null })
}

private fun sharePost(context: Context, leave: ExternalLeaveGate, url: String, chooserTitle: String) {

    leave.request(LeaveKind.Share) { context.shareText(url, chooserTitle) }
}

@Composable
private fun PostDetailList(
    state: PostDetailUiState,
    similar: SimilarPostsUiState,
    blocks: List<String>,
    signedIn: Boolean,
    listState: LazyListState,
    contentPadding: PaddingValues,
    titleModifier: Modifier,
    imageModifier: Modifier,
    avatarModifier: Modifier,
    navigation: ContentNavigation,
    onCommentLikeToggle: (String, Boolean) -> Unit,
    onReply: (commentId: String, authorName: String) -> Unit,
    onScrollHandled: (requestId: Int) -> Unit,
    onAnchorHandled: (anchorId: Int) -> Unit,
    onToggleCollapse: (String) -> Unit,
    onOrderChange: (CommentOrder) -> Unit,
    onReveal: () -> Unit,
    onRetry: () -> Unit,
    onOpenImage: (Int) -> Unit,
    onOpenCommentImage: (String) -> Unit,
    onSaveImage: ((url: String) -> Unit)?,
    reports: DetailReportActions,
    onPollVote: (option: Int) -> Unit,
    onQuote: ((commentId: String?, authorName: String, text: String) -> Unit)?,
) {
    val uriHandler = LocalUriHandler.current
    val onLinkClick: (HejtoLink) -> Unit = { link -> uriHandler.openHejtoLink(link, navigation) }
    val post = checkNotNull(state.post) { "the list is only shown with a post" }

    val quote = onQuote.takeIf { post.commentsEnabled }

    val playback = rememberMediaPlayback()
    val rows = remember(state.comments.items, state.collapsed) { flattenComments(state.comments.items, state.collapsed) }
    ScrollWhenAsked(listState, state.scrollRequest, rows.size, onScrollHandled)
    val showsComments = post.maskReason == null && state.commentsSection == CommentsSection.Content
    val highlighted = rememberCommentHighlight(listState, state.anchor, rows, showsComments, onAnchorHandled)

    val scope = rememberCoroutineScope()
    val jumpToParent: (String) -> Unit = { parentId ->

        val rowIndex = rows.indexOfFirst { it.comment.id == parentId }
        if (rowIndex >= 0) {
            val total = listState.layoutInfo.totalItemsCount
            val index = (total - 1 - rows.size + rowIndex).coerceIn(0, (total - 1).coerceAtLeast(0))
            scope.launch { listState.animateScrollToItem(index) }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {




        item(key = "#header", contentType = "header") {
            HejtoPostHeader(
                post = post,
                titleModifier = titleModifier,
                avatarModifier = avatarModifier,
                onAuthorClick = { navigation.openProfile(post.authorName) },
                modifier = Modifier.padding(SectionPadding),
            )
        }
        val maskReason = post.maskReason
        if (maskReason != null) {
            item(key = "#masked", contentType = "masked") {
                HejtoMaskedPanel(reason = maskReason, onReveal = onReveal, modifier = Modifier.padding(SectionPadding))
            }
        } else {
            itemsOfBody(blocks, onLinkClick, onQuote = quote?.let { q -> { text: String -> q(null, post.authorName, text) } })
            post.poll?.let { poll ->
                item(key = "#poll", contentType = "poll") {
                    HejtoPoll(
                        poll = poll.copy(voting = state.pollVoting),
                        onVote = onPollVote,
                        loginHint = if (signedIn) null else stringResource(R.string.poll_login_hint),
                        modifier = Modifier.padding(SectionPadding),
                    )
                }
            }
            if (post.images.isNotEmpty()) {
                item(key = "#images", contentType = "images") {

                    HejtoImageCarousel(
                        images = post.images,
                        onImageClick = onOpenImage,
                        onImageLongClick = onSaveImage?.let { save -> { index: Int -> post.images.getOrNull(index)?.let { save(it.fullUrl) }; Unit } },
                        firstImageModifier = imageModifier,
                        modifier = Modifier.padding(vertical = HejtoSpacing.s),
                        shape = RectangleShape,
                    )
                }
            }

            itemsIndexed(items = post.media, key = { index, _ -> "#media-$index" }, contentType = { _, _ -> "media" }) { _, media ->
                PlayableMedia(
                    media = media,
                    playbackId = playbackId(state.slug, media.key),
                    playback = playback,
                    modifier = Modifier.padding(SectionPadding),
                    descriptionMaxLines = 3,
                )
            }

            post.link?.takeIf { post.showsLinkCard() }?.let { link ->
                item(key = "#link", contentType = "link") {
                    HejtoLinkCard(
                        link = link,
                        onClick = { uriHandler.openExternalUrl(link.url) },
                        modifier = Modifier.padding(SectionPadding),
                    )
                }
            }
            post.offer?.let { offer ->
                item(key = "#offer", contentType = "offer") {
                    HejtoOfferCard(
                        offer = offer,
                        onOpenStore = { offer.storeUrl?.let { uriHandler.openExternalUrl(it) } },
                        modifier = Modifier.padding(SectionPadding),
                    )
                }
            }
        }
        if (post.tags.isNotEmpty()) {
            item(key = "#tags", contentType = "tags") {
                HejtoTagLabels(tags = post.tags, onTagClick = navigation.openTag, modifier = Modifier.padding(SectionPadding))
            }
        }

        if (post.maskReason == null && similar.items.isNotEmpty()) {
            item(key = "#similar", contentType = "similar") {
                SimilarPostsRow(items = similar.items, onOpenPost = navigation.openPost)
            }
        }

        if (post.maskReason == null) {
            commentsSection(
                state = state,
                playback = playback,
                rows = rows,
                onOrderChange = onOrderChange,
                onCommentLikeToggle = onCommentLikeToggle,

                onReply = if (post.commentsEnabled) onReply else null,
                onToggleCollapse = onToggleCollapse,
                onLinkClick = onLinkClick,
                onOpenCommentImage = onOpenCommentImage,
                onSaveImage = onSaveImage,
                onRetry = onRetry,
                highlightedCommentId = highlighted,
                reports = reports,
                signedIn = signedIn,
                onShowReactions = { commentId -> navigation.openReactions(ReactionTarget.Comment(state.slug, commentId)) },
                onAuthorClick = navigation.openProfile,
                postAuthorName = post.authorName,
                commentCount = post.commentCount,
                onJumpToParent = jumpToParent,
                onQuote = quote,
            )
        }
    }
}

private fun LazyListScope.itemsOfBody(blocks: List<String>, onLinkClick: (HejtoLink) -> Unit, onQuote: ((text: String) -> Unit)?) {
    items(count = blocks.size, key = { "#body-$it" }, contentType = { "body" }) { index ->
        val whole = if (index == 0 && onQuote != null) remember(blocks) { blocks.joinToString("\n\n") } else null
        HejtoQuotableSelection(onQuote = onQuote, wholeMarkdown = whole) {
            HejtoMarkdown(
                content = blocks[index],
                onLinkClick = onLinkClick,
                modifier = Modifier.fillMaxWidth().padding(TextPadding),
            )
        }
    }
}

private fun LazyListScope.commentsSection(
    state: PostDetailUiState,
    playback: MediaPlayback,
    rows: List<CommentRowUi>,
    onOrderChange: (CommentOrder) -> Unit,
    onCommentLikeToggle: (String, Boolean) -> Unit,
    onReply: ((commentId: String, authorName: String) -> Unit)?,
    onToggleCollapse: (String) -> Unit,
    onLinkClick: (HejtoLink) -> Unit,
    onOpenCommentImage: (String) -> Unit,
    onSaveImage: ((url: String) -> Unit)?,
    onRetry: () -> Unit,
    highlightedCommentId: String?,
    reports: DetailReportActions,
    signedIn: Boolean,
    onShowReactions: (commentId: String) -> Unit,
    onAuthorClick: (authorName: String) -> Unit,
    postAuthorName: String,
    commentCount: Int,
    onJumpToParent: (parentId: String) -> Unit,
    onQuote: ((commentId: String?, authorName: String, text: String) -> Unit)?,
) {
    item(key = "#comments-header", contentType = "comments-header") {
        CommentsHeader(order = state.order, onOrderChange = onOrderChange, count = commentCount)
    }
    when (val section = state.commentsSection) {
        CommentsSection.Loading -> item(key = "#comments-loading", contentType = "comments-loading") {
            CommentsLoading()
        }
        CommentsSection.Empty -> item(key = "#comments-empty", contentType = "comments-empty") {
            CommentsEmpty(canComment = onReply != null)
        }
        CommentsSection.Disabled -> item(key = "#comments-disabled", contentType = "comments-note") {
            CommentsNote(text = stringResource(R.string.detail_comments_disabled))
        }
        is CommentsSection.Error -> item(key = "#comments-error", contentType = "comments-error") {
            CommentsError(message = stringResource(section.kind.messageRes), onRetry = onRetry)
        }
        CommentsSection.Content -> {
            items(items = rows, key = { "comment:${it.comment.id}" }, contentType = { "comment" }) { row ->
                HejtoCommentItem(
                    row = row,
                    onLikeToggle = onCommentLikeToggle,
                    onToggleCollapse = onToggleCollapse,
                    onLinkClick = onLinkClick,
                    onImageClick = onOpenCommentImage,
                    onImageLongClick = onSaveImage,
                    onReply = onReply,
                    highlighted = row.comment.id == highlightedCommentId,
                    onReport = reports.onComment?.takeUnless { reports.isViewer(row.comment.authorName) },
                    onModerate = reports.onModerateComment?.takeIf { row.comment.id in reports.onModeratableComments },
                    onEdit = reports.onEditComment?.takeIf { row.comment.id in reports.editableOwnComments },
                    onDelete = reports.onDeleteComment?.takeIf { row.comment.id in reports.ownComments },
                    likeHaptics = signedIn,
                    onShowReactions = onShowReactions,
                    onAuthorClick = onAuthorClick,
                    onSummon = reports.onSummon,
                    authorBadge = when {
                        row.comment.id in reports.ownComments -> stringResource(R.string.detail_badge_you)
                        row.comment.authorName.equals(postAuthorName, ignoreCase = true) -> stringResource(R.string.detail_badge_post_author)
                        else -> null
                    },
                    onJumpToParent = onJumpToParent,
                    onQuote = onQuote?.let { q -> { id: String, author: String, text: String -> q(id, author, text) } },
                    modifier = Modifier.padding(horizontal = HejtoSpacing.m),
                    mediaContent = { media, number ->

                        PlayableMedia(media = media, playbackId = playbackId(state.slug, "comment:${row.comment.id}|${media.key}"), playback = playback, number = number)
                    },
                )
            }
            item(key = "#comments-footer", contentType = "footer") {
                FeedFooter(
                    appending = state.comments.appending,
                    appendError = state.comments.appendError,
                    endReached = state.comments.endReached,
                    onRetry = onRetry,
                )
            }
        }
    }
}

@Composable
private fun CommentsHeader(order: CommentOrder, onOrderChange: (CommentOrder) -> Unit, count: Int) {
    val options = listOf(
        stringResource(R.string.detail_order_oldest),
        stringResource(R.string.detail_order_newest),
        stringResource(R.string.detail_order_top),
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = HejtoSpacing.l, bottom = HejtoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        Text(
            text = if (count > 0) stringResource(R.string.detail_comments_heading_count, count) else stringResource(R.string.detail_comments_heading),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = SideMargin).semantics { heading() },
        )

        HejtoSegmentedControl(
            options = options,
            selectedIndex = CommentOrders.indexOf(order),
            onSelect = { index -> onOrderChange(CommentOrders[index]) },
            groupLabel = stringResource(R.string.detail_order_label),
            modifier = Modifier.padding(horizontal = SideMargin),
        )
    }
}

@Composable
private fun CommentsLoading() {
    val loading = stringResource(R.string.detail_comments_loading)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HejtoCardMetrics.loadingBlockHeight)
            .semantics {
                contentDescription = loading
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            },
        contentAlignment = Alignment.Center,
    ) {
        HejtoLoadingIndicator()
    }
}

@Composable
private fun CommentsNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HejtoSpacing.xxl, vertical = HejtoSpacing.xl)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun CommentsEmpty(canComment: Boolean) {
    HejtoState(
        kind = HejtoStateKind.Empty,
        title = stringResource(R.string.detail_comments_empty),
        body = if (canComment) stringResource(R.string.detail_comments_empty_hint) else null,
    )
}

@Composable
private fun CommentsError(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.xxl, vertical = HejtoSpacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        Text(
            text = stringResource(R.string.detail_comments_error),
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Button(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.feed_retry))
        }
    }
}

@Composable
private fun LoadingState(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.detail_loading)
    Column(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                contentDescription = loading
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            },
    ) {
        HejtoPostSkeleton()
    }
}

@Composable
private fun NotFoundState(onBack: () -> Unit, modifier: Modifier = Modifier) {
    HejtoState(
        kind = HejtoStateKind.Empty,
        title = stringResource(R.string.detail_not_found),
        modifier = modifier.fillMaxSize(),
        action = { HejtoStateAction(text = stringResource(R.string.detail_back), onClick = onBack) },
    )
}

@Composable
private fun ScrollWhenAsked(listState: LazyListState, request: ScrollRequest?, commentRows: Int, onHandled: (Int) -> Unit) {
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(request?.id) {
        val asked = request ?: return@LaunchedEffect

        withFrameNanos { }
        val total = listState.layoutInfo.totalItemsCount
        val target = when (asked.target) {
            ScrollTarget.CommentsEnd -> total - 1

            ScrollTarget.CommentsStart -> total - 1 - commentRows
        }.coerceIn(0, (total - 1).coerceAtLeast(0))
        if (reducedMotion) listState.scrollToItem(target) else listState.animateScrollToItem(target)
        onHandled(asked.id)
    }
}

@Composable
private fun rememberCommentHighlight(
    listState: LazyListState,
    anchor: CommentAnchor?,
    rows: List<CommentRowUi>,
    showsComments: Boolean,
    onHandled: (Int) -> Unit,
): String? {
    val reducedMotion = LocalReducedMotion.current
    var highlighted by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(highlighted) {
        if (highlighted != null) {
            delay(HighlightMillis)
            highlighted = null
        }
    }
    LaunchedEffect(anchor?.id) {
        val asked = anchor ?: return@LaunchedEffect
        val rowIndex = rows.indexOfFirst { it.comment.id == asked.commentId }
        if (showsComments && rowIndex >= 0) {

            withFrameNanos { }
            val total = listState.layoutInfo.totalItemsCount

            val target = (total - 1 - rows.size + rowIndex).coerceIn(0, (total - 1).coerceAtLeast(0))
            try {
                if (reducedMotion) listState.scrollToItem(target) else listState.animateScrollToItem(target)
            } catch (e: CancellationException) {

                currentCoroutineContext().ensureActive()
            }
            highlighted = asked.commentId
        }
        onHandled(asked.id)
    }
    return highlighted
}

@Composable
private fun LoadNextNearTheEnd(listState: LazyListState, state: PostDetailUiState, onLoadMore: () -> Unit) {
    val nearEnd by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 1 - PrefetchDistance
        }
    }
    LaunchedEffect(nearEnd, state.comments.items.size, state.comments.appending, state.comments.appendError, state.comments.fetch) {
        if (nearEnd) onLoadMore()
    }
}

internal fun openPostEditor(loggedIn: Boolean, slug: String, navigation: ContentNavigation, onRequireLogin: () -> Unit) {
    if (loggedIn) navigation.openEditPost(slug) else onRequireLogin()
}
