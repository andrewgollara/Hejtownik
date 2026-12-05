package pl.hejtownik.android.ui.feed

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.SavedPostsUiState
import pl.hejtownik.android.feed.SavedPostsViewModel
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.designsystem.component.HejtoDetailTopBar

@Composable
fun SavedPostsScreen(
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SavedPostsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.saved_posts_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            SavedPostsContent(
                state = state,
                navigation = navigation,
                actions = remember(viewModel, onRequireLogin) {
                    PostListActions(
                        onLikeToggle = { slug, wants -> viewModel.toggleLike(slug, wants, onRequireLogin) },
                        onFavoriteToggle = { slug, wants -> viewModel.toggleFavorite(slug, wants, onRequireLogin) },
                        onFollowToggle = { slug, wants -> viewModel.toggleFollow(slug, wants, onRequireLogin) },
                        onReveal = viewModel::reveal,
                        onRefresh = viewModel::refresh,
                        onRetry = viewModel::retry,
                        onLoadNext = viewModel::loadNext,
                        onResume = viewModel::relabel,
                    )
                },
                onRequireLogin = onRequireLogin,
            )
        }
    }
}

@Composable
fun SavedPostsContent(
    state: SavedPostsUiState,
    navigation: ContentNavigation,
    actions: PostListActions,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PostListSection(
        list = state.shownList,
        navigation = navigation,
        actions = actions,
        modifier = modifier,

        bottomPadding = 16.dp,
        empty = {
            if (state.loginRequired) {
                LoginRequiredState(message = stringResource(R.string.feed_login_required_saved), onLogin = onRequireLogin)
            } else {
                FeedEmptyState(
                    onRefresh = actions.onRefresh,
                    title = stringResource(R.string.feed_empty_saved_title),
                    body = stringResource(R.string.feed_empty_saved_body),
                )
            }
        },
    )
}
