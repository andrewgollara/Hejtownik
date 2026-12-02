package pl.hejtownik.android.ui.users

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedEmptyState
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.messageRes
import pl.hejtownik.android.ui.search.UserResultRow
import pl.hejtownik.android.users.UsersDirectoryState
import pl.hejtownik.android.users.UsersDirectoryViewModel
import pl.hejtownik.core.repo.UserSort
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoFilterGroup
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val SideMargin = 16.dp
private val SortOptions = listOf(UserSort.Followers, UserSort.Name)

@Composable
fun UsersDirectoryScreen(
    onBack: () -> Unit,
    navigation: ContentNavigation,
    modifier: Modifier = Modifier,
    viewModel: UsersDirectoryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val field = rememberTextFieldState(initialText = state.query)
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect(viewModel::setQuery)
    }
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.users_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            OutlinedTextField(
                state = field,
                modifier = Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = 8.dp),
                label = { Text(stringResource(R.string.users_filter_label)) },
                leadingIcon = { Icon(HejtoIcons.Search, contentDescription = null) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Search,
                ),
            )
            HejtoFilterGroup(
                options = SortOptions.map { stringResource(if (it == UserSort.Followers) R.string.users_sort_followers else R.string.users_sort_name) },
                selectedIndex = SortOptions.indexOf(state.sort),
                onSelect = { viewModel.setSort(SortOptions[it]) },
                groupLabel = stringResource(R.string.users_sort_label),
                contentPadding = PaddingValues(horizontal = SideMargin),
            )
            HejtoFilterGroup(
                options = listOf(stringResource(R.string.users_direction_desc), stringResource(R.string.users_direction_asc)),
                selectedIndex = if (state.ascending) 1 else 0,
                onSelect = { viewModel.setAscending(it == 1) },
                groupLabel = stringResource(R.string.users_direction_label),
                contentPadding = PaddingValues(horizontal = SideMargin),
                modifier = Modifier.padding(top = 4.dp),
            )
            Box(Modifier.weight(1f)) {
                UsersDirectoryBody(state = state, query = state.query, onOpenProfile = navigation.openProfile, onRetry = viewModel::retry)
            }
            HorizontalDivider()
            UsersPager(state = state, onPrevious = viewModel::previous, onNext = viewModel::next, onRetry = viewModel::retry)
        }
    }
}

@Composable
fun UsersDirectoryBody(
    state: UsersDirectoryState,
    query: String,
    onOpenProfile: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (val load = state.loadState) {
        FeedLoadState.Initial -> LoadingPanel(description = stringResource(R.string.search_loading_users), modifier = modifier)
        FeedLoadState.Empty -> FeedEmptyState(
            onRefresh = onRetry,
            modifier = modifier,
            title = stringResource(R.string.search_empty_users_title),
            body = if (query.isBlank()) stringResource(R.string.users_empty_body) else stringResource(R.string.search_empty_users_body, query.trim()),
        )
        is FeedLoadState.Error -> FeedErrorState(kind = load.kind, onRetry = onRetry, modifier = modifier)
        FeedLoadState.Content -> {
            val listState = rememberLazyListState()

            LaunchedEffect(state.page, state.sort, state.ascending, state.query) { listState.scrollToItem(0) }
            LazyColumn(
                state = listState,
                modifier = modifier.fillMaxSize().alpha(if (state.loadingPage) 0.5f else 1f),
                contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
            ) {
                items(items = state.users, key = { it.username.lowercase() }, contentType = { "user" }) { user ->
                    UserResultRow(user = user, onClick = { onOpenProfile(user.username) })
                }
            }
        }
    }
}

@Composable
fun UsersPager(state: UsersDirectoryState, onPrevious: () -> Unit, onNext: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    if (state.loadState == FeedLoadState.Initial || state.loadState is FeedLoadState.Error) return
    Column(modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        state.pageError?.let { kind ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = stringResource(kind.messageRes), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.feed_retry)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onPrevious, enabled = state.hasPrevious && !state.loadingPage, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.users_previous))
            }
            Text(
                text = stringResource(R.string.users_page, state.page),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,

                modifier = Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            OutlinedButton(onClick = onNext, enabled = state.hasNext && !state.loadingPage, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.users_next))
            }
        }
        Text(
            text = stringResource(R.string.users_cap_note),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
