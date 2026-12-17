package pl.hejtownik.android.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedItem
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.VideoFeedUiState
import pl.hejtownik.android.feed.VideoFeedViewModel
import pl.hejtownik.android.feed.headline
import pl.hejtownik.android.feed.uploadedVideoOf
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.nav.ReactionTarget
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.media.FilmPlayer
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.MinTouchTarget

class VideoFeedActions(
    val onPageSettled: (slug: String) -> Unit,
    val onToggleMuted: () -> Unit,
    val onLikeToggle: (slug: String, wantsLiked: Boolean) -> Unit,
    val onFavoriteToggle: (slug: String, wantsFavorited: Boolean) -> Unit,
    val onReveal: (slug: String) -> Unit,
    val onRetry: () -> Unit,
    val onRefresh: () -> Unit,
)

@Composable
fun VideoFeedScreen(
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: VideoFeedViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    VideoFeedContent(
        state = state,
        navigation = navigation,
        onBack = onBack,
        actions = VideoFeedActions(
            onPageSettled = viewModel::onPageSettled,
            onToggleMuted = viewModel::toggleMuted,
            onLikeToggle = { slug, wants -> viewModel.toggleLike(slug, wants, onRequireLogin) },
            onFavoriteToggle = { slug, wants -> viewModel.toggleFavorite(slug, wants, onRequireLogin) },
            onReveal = viewModel::reveal,
            onRetry = viewModel::retry,
            onRefresh = viewModel::refresh,
        ),
        modifier = modifier,
    )
}

@Composable
fun VideoFeedContent(
    state: VideoFeedUiState,
    navigation: ContentNavigation,
    onBack: () -> Unit,
    actions: VideoFeedActions,
    modifier: Modifier = Modifier,
) {
    val load = state.list.loadState
    val pages = state.pages

    val showPager = load == FeedLoadState.Content && pages.isNotEmpty()
    Box(modifier = modifier.fillMaxSize().background(if (showPager) Color.Black else MaterialTheme.colorScheme.background)) {
        when {
            showPager -> Pager(state, pages, navigation, actions)
            load == FeedLoadState.Initial || load == FeedLoadState.Content ->
                LoadingPanel(description = stringResource(R.string.videos_loading))
            load is FeedLoadState.Error -> FeedErrorState(kind = load.kind, onRetry = actions.onRetry)
            else -> FeedEmptyState(
                onRefresh = actions.onRefresh,
                title = stringResource(R.string.videos_empty_title),
                body = stringResource(R.string.videos_empty_body),
            )
        }
        BackButton(onBack, light = showPager)
    }
}

@Composable
private fun BackButton(onBack: () -> Unit, light: Boolean) {
    IconButton(
        onClick = onBack,
        modifier = Modifier.statusBarsPadding().padding(4.dp).heightIn(min = MinTouchTarget).widthIn(min = MinTouchTarget),
    ) {
        Icon(
            HejtoIcons.ArrowBack,
            contentDescription = stringResource(R.string.videos_back),
            tint = if (light) Color.White else MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun Pager(state: VideoFeedUiState, pages: List<FeedItem>, navigation: ContentNavigation, actions: VideoFeedActions) {
    val pagerState = rememberPagerState { pages.size }
    val currentPages by rememberUpdatedState(pages)
    val settled by rememberUpdatedState(actions.onPageSettled)

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage to currentPages.size }.collect { (index, _) ->
            currentPages.getOrNull(index)?.let { settled(it.slug) }
        }
    }

    val started = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.STARTED)
    VerticalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),

        beyondViewportPageCount = 0,
        key = { pages.getOrNull(it)?.slug ?: it },
    ) { index ->
        val item = pages[index]
        VideoPage(
            item = item,
            playing = started && index == pagerState.settledPage && item.slug == state.activeSlug,
            muted = state.muted,
            navigation = navigation,
            actions = actions,
        )
    }
}

@Composable
private fun VideoPage(item: FeedItem, playing: Boolean, muted: Boolean, navigation: ContentNavigation, actions: VideoFeedActions) {
    val card = item.card
    val maskReason = card.maskReason
    val video = uploadedVideoOf(item)
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (maskReason != null) {
            MaskedPage(reason = maskReason, onReveal = { actions.onReveal(item.slug) })
        } else if (video != null) {
            video.thumbnailUrl?.let { still ->
                AsyncImage(model = still, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            if (playing) FilmPlayer(videoUrl = video.videoUrl, muted = muted, modifier = Modifier.fillMaxSize())
        }

        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(min = 220.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))),
        )
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 8.dp, bottom = 16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .clickable(role = Role.Button) { navigation.openProfile(item.post.author.username) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Avatar(imageUrl = card.authorAvatarUrl, name = card.authorName, size = 40.dp, decorative = true)
                    Text(card.authorName, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val headline = card.headline()
                if (headline.isNotBlank()) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.heightIn(min = MinTouchTarget).clickable(role = Role.Button) { navigation.openPost(item.slug) },
                    )
                }
                Text(
                    text = listOfNotNull(card.communityName, card.timeLabel).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ActionButton(
                    icon = if (card.liked) HejtoIcons.Bolt else HejtoIcons.BoltOutline,
                    count = card.likeCount,
                    description = stringResource(if (card.liked) R.string.videos_unlike else R.string.videos_like, card.likeCount),
                    enabled = card.likesEnabled,
                    onClick = { actions.onLikeToggle(item.slug, !card.liked) },
                    onLongClick = { navigation.openReactions(ReactionTarget.Post(item.slug)) },
                    longClickLabel = stringResource(R.string.who_reacted),
                )
                ActionButton(
                    icon = HejtoIcons.Comment,
                    count = card.commentCount,
                    description = stringResource(R.string.videos_comments, card.commentCount),
                    onClick = { navigation.openPost(item.slug) },
                )
                if (card.favoritesEnabled) {
                    ActionButton(
                        icon = if (card.favorited) HejtoIcons.Bookmark else HejtoIcons.BookmarkOutline,
                        count = null,
                        description = stringResource(if (card.favorited) R.string.videos_unfavorite else R.string.videos_favorite),
                        onClick = { actions.onFavoriteToggle(item.slug, !card.favorited) },
                    )
                }
                if (video != null && maskReason == null) {
                    TextButton(onClick = actions.onToggleMuted, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                        Text(
                            stringResource(if (muted) R.string.videos_sound_on else R.string.videos_sound_off),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ActionButton(
    icon: ImageVector,
    count: Int?,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .heightIn(min = MinTouchTarget)
                .widthIn(min = MinTouchTarget)
                .clip(CircleShape)
                .semantics { contentDescription = description }
                .combinedClickable(
                    enabled = enabled,
                    role = Role.Button,
                    onLongClickLabel = longClickLabel,
                    onLongClick = onLongClick,
                    onClick = onClick,
                ),
        ) {
            Icon(icon, contentDescription = null, tint = if (enabled) Color.White else Color.White.copy(alpha = 0.38f))
        }

        if (count != null) {
            Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.semantics { contentDescription = "" })
        }
    }
}

@Composable
private fun MaskedPage(reason: String, onReveal: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(reason, style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
        Button(onClick = onReveal, modifier = Modifier.padding(top = 12.dp).heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.videos_reveal))
        }
    }
}
