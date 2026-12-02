package pl.hejtownik.android.ui.taglists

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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.taglists.TagListKind
import pl.hejtownik.android.taglists.TagListState
import pl.hejtownik.android.taglists.TagListsUiState
import pl.hejtownik.android.taglists.TagListsViewModel
import pl.hejtownik.android.taglists.TagRowUi
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun TagListsScreen(
    onBack: () -> Unit,
    onRequireLogin: () -> Unit,
    onOpenTag: (name: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TagListsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.taglists_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        TagListsContent(
            state = state,
            onSelect = viewModel::select,
            onRetry = viewModel::retry,
            onLoadMore = viewModel::loadMore,
            onRemove = { name -> viewModel.remove(name, onRequireLogin) },
            onOpenTag = onOpenTag,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
fun TagListsContent(
    state: TagListsUiState,
    onSelect: (TagListKind) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onRemove: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = state.kind == TagListKind.Followed, onClick = { onSelect(TagListKind.Followed) }, label = { Text(stringResource(R.string.taglists_followed)) })
            FilterChip(selected = state.kind == TagListKind.Blocked, onClick = { onSelect(TagListKind.Blocked) }, label = { Text(stringResource(R.string.taglists_blocked)) })
        }
        val list = state.current
        val blocked = state.kind == TagListKind.Blocked
        when (list) {
            TagListState.Loading -> LoadingPanel(stringResource(R.string.taglists_loading))
            TagListState.LoggedOut -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
                Text(stringResource(R.string.taglists_logged_out), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
            is TagListState.Failed -> Box(Modifier.fillMaxSize()) { FeedErrorState(kind = list.kind, onRetry = onRetry, modifier = Modifier.align(Alignment.TopCenter)) }
            is TagListState.Content -> LazyColumn(Modifier.fillMaxSize()) {
                if (list.rows.isEmpty()) {
                    item(key = "#empty") {
                        Text(
                            text = stringResource(if (blocked) R.string.taglists_blocked_empty else R.string.taglists_followed_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                items(items = list.rows, key = { it.name }) { row -> TagRow(row, blocked, onRemove = { onRemove(row.name) }, onOpen = { onOpenTag(row.name) }) }
                if (list.hasMore) {
                    item(key = "#more") {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (list.moreFailed) Text(stringResource(R.string.blocked_more_failed), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = onLoadMore, enabled = !list.loadingMore, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                                Text(stringResource(R.string.blocked_more))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TagRow(row: TagRowUi, blocked: Boolean, onRemove: () -> Unit, onOpen: () -> Unit) {
    val open = stringResource(R.string.taglists_open, row.name)
    val removeFor = stringResource(if (blocked) R.string.taglists_unblock_for else R.string.taglists_unfollow_for, row.name)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.taglists_tag_name, row.name),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = MinTouchTarget)
                .clickable(onClickLabel = open, role = Role.Button, onClick = onOpen)
                .padding(vertical = 12.dp),
        )
        OutlinedButton(onClick = onRemove, enabled = !row.busy, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = removeFor }) {
            Text(stringResource(if (blocked) R.string.taglists_unblock else R.string.taglists_unfollow))
        }
    }
}
