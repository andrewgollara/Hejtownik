package pl.hejtownik.android.ui.useractions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.useractions.BlockedListState
import pl.hejtownik.android.useractions.BlockedUserUi
import pl.hejtownik.android.useractions.BlockedUsersViewModel
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun BlockedUsersScreen(
    onBack: () -> Unit,
    onRequireLogin: () -> Unit,
    onOpenProfile: (username: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BlockedUsersViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.blocked_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        BlockedUsersContent(
            state = state,
            onRetry = viewModel::retry,
            onLoadMore = viewModel::loadMore,
            onUnblock = { name -> viewModel.unblock(name, onRequireLogin) },
            onOpenProfile = onOpenProfile,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
fun BlockedUsersContent(
    state: BlockedListState,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onUnblock: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        BlockedListState.Loading -> LoadingPanel(stringResource(R.string.blocked_loading), modifier)
        BlockedListState.LoggedOut -> Message(stringResource(R.string.blocked_logged_out), modifier)
        BlockedListState.Unreadable -> Box(modifier.fillMaxSize()) {
            FeedErrorState(
                kind = FeedError.Decoding,
                onRetry = onRetry,
                modifier = Modifier.align(Alignment.TopCenter),
                message = stringResource(R.string.blocked_unreadable),
            )
        }
        is BlockedListState.Failed -> Box(modifier.fillMaxSize()) {
            FeedErrorState(kind = state.kind, onRetry = onRetry, modifier = Modifier.align(Alignment.TopCenter))
        }
        is BlockedListState.Content -> LazyColumn(modifier.fillMaxSize()) {
            item(key = "#intro") {
                Text(
                    text = stringResource(R.string.blocked_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            if (state.users.isEmpty()) {
                item(key = "#empty") {
                    Text(
                        text = stringResource(R.string.blocked_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            items(items = state.users, key = { it.username }) { user ->
                BlockedUserRow(user = user, onUnblock = { onUnblock(user.username) }, onOpenProfile = { onOpenProfile(user.username) })
            }
            if (state.hasMore) {
                item(key = "#more") {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (state.moreFailed) {
                            Text(text = stringResource(R.string.blocked_more_failed), style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = onLoadMore, enabled = !state.loadingMore, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                            Text(stringResource(R.string.blocked_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockedUserRow(user: BlockedUserUi, onUnblock: () -> Unit, onOpenProfile: () -> Unit) {
    val open = stringResource(R.string.blocked_open_profile, user.username)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = MinTouchTarget)
                .clickable(onClickLabel = open, role = Role.Button, onClick = onOpenProfile),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Avatar(imageUrl = user.avatarUrl, name = user.username, size = 40.dp, decorative = true)
            Text(text = user.username, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val unblockFor = stringResource(R.string.blocked_unblock_for, user.username)
        OutlinedButton(
            onClick = onUnblock,
            enabled = !user.busy,
            modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = unblockFor },
        ) {
            Text(stringResource(R.string.blocked_unblock))
        }
    }
}

@Composable
private fun Message(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
        Text(text = text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun BlockedUsersPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            BlockedUsersContent(
                state = BlockedListState.Content(
                    users = listOf(BlockedUserUi("troll_roku", null), BlockedUserUi("spamer_z_dlugim_pseudonimem_ktory_sie_nie_miesci", null, busy = true)),
                    hasMore = true,
                ),
                onRetry = {}, onLoadMore = {}, onUnblock = {}, onOpenProfile = {},
            )
        }
    }
}
