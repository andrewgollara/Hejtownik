@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.feed

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.input.nestedscroll.nestedScroll
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoSpacing
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.feed.FeedTypeFilter
import pl.hejtownik.android.feed.FeedUiState
import pl.hejtownik.android.feed.FeedView
import pl.hejtownik.android.feed.FeedViewModel
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.core.repo.Period

@Composable
fun FeedScreen(
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    scrollToTopSignal: Int,
    modifier: Modifier = Modifier,
    viewModel: FeedViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FeedContent(
        state = state,
        navigation = navigation,
        actions = remember(viewModel, onRequireLogin) {
            PostListActions(
                onLikeToggle = { slug, wantsLiked -> viewModel.toggleLike(slug, wantsLiked, onRequireLogin) },
                onFavoriteToggle = { slug, wants -> viewModel.toggleFavorite(slug, wants, onRequireLogin) },
                onFollowToggle = { slug, wants -> viewModel.toggleFollow(slug, wants, onRequireLogin) },
                onReveal = viewModel::reveal,
                onRefresh = viewModel::refresh,
                onRetry = viewModel::retry,
                onLoadNext = viewModel::loadNext,
                onResume = viewModel::relabel,
                onContinueAfterMute = viewModel::continueAfterMute,
                onHide = viewModel::hidePost,
            )
        },
        onPeriodChange = viewModel::setPeriod,
        onFiltersChange = viewModel::setFilters,
        onTagsChange = viewModel::setTags,
        onCommunityChange = viewModel::setCommunity,
        onRequireLogin = onRequireLogin,
        scrollToTopSignal = scrollToTopSignal,
        modifier = modifier,
    )
}

@Composable
fun FeedContent(
    state: FeedUiState,
    navigation: ContentNavigation,
    actions: PostListActions,
    onPeriodChange: (Period) -> Unit,
    onFiltersChange: (tags: List<String>, type: FeedTypeFilter, community: CommunityPick?) -> Unit,
    onTagsChange: (List<String>) -> Unit,
    onCommunityChange: (CommunityPick?) -> Unit,
    onRequireLogin: () -> Unit,
    scrollToTopSignal: Int,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }


    val tags = state.tags


    val collapse = rememberControlsCollapse()
    ScrollToTopOnFilterChange(listState, state, collapse)
    ScrollToTopOnSignal(listState, scrollToTopSignal, collapse)

    Column(modifier.nestedScroll(collapse.nestedScrollConnection)) {
        FeedControlBar(
            view = state.view,
            period = state.shownPeriod,
            tags = state.tags,
            typeFilter = state.typeFilter,
            community = state.community,
            onPeriodChange = onPeriodChange,
            onOpenFilters = { showFilterSheet = true },
            onRemoveTag = { tag -> onTagsChange(tags - tag) },
            onRemoveCommunity = { onCommunityChange(null) },
            modifier = Modifier.collapsingControls(collapse),
        )
        PostListSection(
            list = state.shownList,
            navigation = navigation,
            actions = actions,
            modifier = Modifier.weight(1f),
            listState = listState,

            topPadding = HejtoSpacing.xs,
            empty = { FeedViewEmptyState(state = state, onRefresh = actions.onRefresh, onLogin = onRequireLogin) },
            hideOffered = state.view != FeedView.Saved,
        )
    }

    if (showFilterSheet) {
        FeedFilterSheet(
            appliedTags = state.tags,
            appliedType = state.typeFilter,
            appliedCommunity = state.community,
            onApply = onFiltersChange,
            onDismiss = { showFilterSheet = false },
        )
    }
}

@Composable
private fun FeedViewEmptyState(state: FeedUiState, onRefresh: () -> Unit, onLogin: () -> Unit) {
    when {
        state.loginRequired -> LoginRequiredState(
            message = stringResource(
                if (state.view == FeedView.Saved) R.string.feed_login_required_saved else R.string.feed_login_required_followed,
            ),
            onLogin = onLogin,
        )
        state.view == FeedView.Followed -> FeedEmptyState(
            onRefresh = onRefresh,
            title = stringResource(R.string.feed_empty_followed_title),
            body = stringResource(R.string.feed_empty_followed_body),
        )
        state.view == FeedView.Saved -> FeedEmptyState(
            onRefresh = onRefresh,
            title = stringResource(R.string.feed_empty_saved_title),
            body = stringResource(R.string.feed_empty_saved_body),
        )
        else -> FeedEmptyState(onRefresh = onRefresh)
    }
}

@Composable
private fun ScrollToTopOnFilterChange(listState: LazyListState, state: FeedUiState, collapse: TopAppBarScrollBehavior) {
    val key = listOf(state.view, state.shownPeriod, state.tags, state.typeChoice, state.community)
    val previous = remember { mutableStateOf(key) }
    val reduced = LocalReducedMotion.current
    LaunchedEffect(key) {
        if (previous.value != key) {
            previous.value = key
            collapse.show()
            if (reduced) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }
}

@Composable
private fun ScrollToTopOnSignal(listState: LazyListState, signal: Int, collapse: TopAppBarScrollBehavior) {
    var handled by rememberSaveable { mutableIntStateOf(signal) }
    LaunchedEffect(signal) {
        if (signal != handled) {
            handled = signal
            collapse.show()
            listState.animateScrollToItem(0)
        }
    }
}
