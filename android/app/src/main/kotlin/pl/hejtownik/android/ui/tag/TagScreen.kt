@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.tag

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.mute.MuteNotice
import pl.hejtownik.android.tag.TagHeaderState
import pl.hejtownik.android.tag.TagHeaderUi
import pl.hejtownik.android.tag.TagUiState
import pl.hejtownik.android.tag.TagViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.BadgeLabel
import pl.hejtownik.android.ui.common.LabeledCount
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.common.NotFoundPanel
import pl.hejtownik.android.ui.common.RelationButtons
import pl.hejtownik.android.ui.mute.messageRes
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.PostListActions
import pl.hejtownik.android.ui.feed.PostListSection
import pl.hejtownik.android.ui.feed.SortAndPeriodControls
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoNavBarDefaults
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val SideMargin = 16.dp

@Composable
fun TagPageScreen(
    name: String,
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TagViewModel = koinViewModel(parameters = { parametersOf(name) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()


    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = { HejtoDetailTopBar(title = "", onBack = onBack, scrollBehavior = scrollBehavior) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            TagContent(
                state = state,
                navigation = navigation,
                actions = remember(viewModel, onRequireLogin) {
                    PostListActions(
                        onLikeToggle = { slug, wants -> viewModel.toggleLike(slug, wants, onRequireLogin) },
                        onFavoriteToggle = { slug, wants -> viewModel.toggleFavorite(slug, wants, onRequireLogin) },
                        onFollowToggle = { slug, wants -> viewModel.toggleFollowPost(slug, wants, onRequireLogin) },
                        onReveal = viewModel::reveal,
                        onRefresh = viewModel::refresh,
                        onRetry = viewModel::retry,
                        onLoadNext = viewModel::loadNext,
                        onResume = viewModel::relabel,
                        onContinueAfterMute = viewModel::continueAfterMute,
                        onHide = viewModel::hidePost,
                    )
                },
                onFollowToggle = { wants -> viewModel.toggleFollow(wants, onRequireLogin) },
                onBlockToggle = { wants -> viewModel.toggleBlock(wants, onRequireLogin) },
                onMuteToggle = viewModel::toggleMute,
                onSortChange = viewModel::setSort,
                onPeriodChange = viewModel::setPeriod,
                onBack = onBack,
                bottomPadding = SideMargin,
            )
        }
    }
}

@Composable
fun TagContent(
    state: TagUiState,
    navigation: ContentNavigation,
    actions: PostListActions,
    onFollowToggle: (wantsFollowed: Boolean) -> Unit,
    onBlockToggle: (wantsBlocked: Boolean) -> Unit,
    onSortChange: (FeedSort) -> Unit,
    onPeriodChange: (Period) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = HejtoNavBarDefaults.ContentBottomPadding,
    onMuteToggle: (() -> Unit)? = null,
) {
    when (val header = state.header) {
        TagHeaderState.Loading -> LoadingPanel(stringResource(R.string.tag_loading), modifier)
        TagHeaderState.NotFound -> NotFoundPanel(
            message = stringResource(R.string.tag_not_found),
            backLabel = stringResource(R.string.profile_back),
            onBack = onBack,
            modifier = modifier,
        )
        is TagHeaderState.Error -> Box(modifier.fillMaxSize()) {
            FeedErrorState(kind = header.kind, onRetry = actions.onRetry, modifier = Modifier.align(Alignment.TopCenter))
        }
        is TagHeaderState.Content -> {
            val listState = rememberLazyListState()

            val ordering = state.sort to (if (state.showsPeriod) state.period else null)
            val shown = remember { mutableStateOf(ordering) }
            LaunchedEffect(ordering) {
                if (shown.value != ordering) {
                    shown.value = ordering
                    listState.scrollToItem(0)
                }
            }
            PostListSection(
                list = state.list,
                navigation = navigation,
                actions = actions,
                modifier = modifier,
                listState = listState,
                bottomPadding = bottomPadding,
                header = {
                    item(key = "#tag", contentType = "tag") {
                        TagHeader(
                            tag = header.tag,
                            followers = state.followers ?: header.tag.followers,
                            relation = state.relation,
                            onFollowToggle = onFollowToggle,
                            onBlockToggle = onBlockToggle,
                            muted = state.muted,
                            muteNotice = state.muteNotice,
                            onMuteToggle = onMuteToggle,
                        )
                    }
                    item(key = "#ordering", contentType = "ordering") {
                        SortAndPeriodControls(
                            sort = state.sort,
                            period = state.period,
                            showsPeriod = state.showsPeriod,
                            onSortChange = onSortChange,
                            onPeriodChange = onPeriodChange,
                        )
                    }
                },
                empty = {
                    Text(
                        text = stringResource(R.string.tag_posts_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
                    )
                },
            )
        }
    }
}

@Composable
fun TagHeader(
    tag: TagHeaderUi,
    followers: Int,
    relation: RelationState,
    onFollowToggle: (wantsFollowed: Boolean) -> Unit,
    onBlockToggle: (wantsBlocked: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    muteNotice: MuteNotice? = null,
    onMuteToggle: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = SideMargin),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.tag_title, tag.name),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        if (tag.nsfw || tag.controversial || tag.warContent) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tag.nsfw) BadgeLabel(stringResource(R.string.tag_badge_nsfw))
                if (tag.controversial) BadgeLabel(stringResource(R.string.tag_badge_controversial))
                if (tag.warContent) BadgeLabel(stringResource(R.string.tag_badge_war))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LabeledCount(count = followers, label = stringResource(R.string.tag_followers))
            LabeledCount(count = tag.posts, label = stringResource(R.string.tag_posts))
        }
        RelationButtons(
            followed = relation.followed,
            blocked = relation.blocked,
            followLabel = stringResource(R.string.tag_follow),
            followingLabel = stringResource(R.string.tag_following),
            blockLabel = stringResource(R.string.tag_block),
            unblockLabel = stringResource(R.string.tag_unblock),
            onFollowToggle = onFollowToggle,
            onBlockToggle = onBlockToggle,
        )
        if (onMuteToggle != null) {
            TextButton(onClick = onMuteToggle, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(if (muted) R.string.tag_unmute else R.string.tag_mute))
            }
            Text(
                text = stringResource(muteNotice?.messageRes() ?: R.string.tag_mute_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (relation.blocked) {
            Text(
                text = stringResource(R.string.tag_blocked_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun TagHeaderPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                TagHeader(
                    tag = TagHeaderUi(name = "programowanie", followers = 1234, posts = 5678, followedAtLoad = false, nsfw = false, controversial = true, warContent = false),
                    followers = 1234,
                    relation = RelationState(followed = true, blocked = false),
                    onFollowToggle = {},
                    onBlockToggle = {},
                )
            }
        }
    }
}
