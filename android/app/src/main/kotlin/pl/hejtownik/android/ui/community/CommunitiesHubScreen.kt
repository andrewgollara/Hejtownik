package pl.hejtownik.android.ui.community

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.community.CommunitiesHubState
import pl.hejtownik.android.community.CommunitiesHubViewModel
import pl.hejtownik.android.community.CommunitiesTab
import pl.hejtownik.android.community.CommunityListState
import pl.hejtownik.android.community.CommunityRowUi
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.BadgeLabel
import pl.hejtownik.android.ui.common.LoadNextNearTheEnd
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedEmptyState
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.LoginRequiredState
import pl.hejtownik.core.repo.CommunitySort
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoFilterGroup
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.PolishPlural
import pl.hejtownik.designsystem.text.PolishPluralForm
import pl.hejtownik.designsystem.text.compactCount
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val SideMargin = 16.dp
private val Tabs = listOf(CommunitiesTab.Mine, CommunitiesTab.All)
private val SortOptions = listOf(CommunitySort.MostPosts, CommunitySort.MostMembers, CommunitySort.Name)

private fun CommunitySort.label(): Int = when (this) {
    CommunitySort.MostPosts -> R.string.communities_sort_active
    CommunitySort.MostMembers -> R.string.communities_sort_members
    CommunitySort.Name -> R.string.communities_sort_name
}

@Composable
fun CommunitiesHubScreen(
    onBack: () -> Unit,
    onOpenCommunity: (slug: String) -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CommunitiesHubViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.communities_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        CommunitiesHubContent(
            state = state,
            onQuery = viewModel::setQuery,
            onTab = viewModel::selectTab,
            onSort = viewModel::setSort,
            onLoadMore = viewModel::loadMore,
            onRetry = viewModel::retry,
            onReload = viewModel::reload,
            onOpenCommunity = onOpenCommunity,
            onRequireLogin = onRequireLogin,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
fun CommunitiesHubContent(
    state: CommunitiesHubState,
    onQuery: (String) -> Unit,
    onTab: (CommunitiesTab) -> Unit,
    onSort: (CommunitySort) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onReload: () -> Unit,
    onOpenCommunity: (String) -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    val field = rememberTextFieldState(initialText = state.query)
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect(onQuery)
    }
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            state = field,
            modifier = Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = 8.dp),
            label = { Text(stringResource(R.string.communities_search_label)) },
            leadingIcon = { Icon(HejtoIcons.Search, contentDescription = null) },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),

            onKeyboardAction = KeyboardActionHandler {
                onReload()
                focus.clearFocus()
            },
        )
        HejtoFilterGroup(
            options = Tabs.map { stringResource(if (it == CommunitiesTab.Mine) R.string.communities_tab_mine else R.string.communities_tab_all) },
            selectedIndex = Tabs.indexOf(state.tab),
            onSelect = { onTab(Tabs[it]) },
            groupLabel = stringResource(R.string.communities_tabs_label),
            contentPadding = PaddingValues(horizontal = SideMargin),
        )
        HejtoFilterGroup(
            options = SortOptions.map { stringResource(it.label()) },
            selectedIndex = SortOptions.indexOf(state.sort),
            onSelect = { onSort(SortOptions[it]) },
            groupLabel = stringResource(R.string.communities_sort_label),
            contentPadding = PaddingValues(horizontal = SideMargin),
            modifier = Modifier.padding(top = 4.dp),
        )
        Box(Modifier.weight(1f)) {
            if (state.tab == CommunitiesTab.Mine && !state.loggedIn) {
                LoginRequiredState(message = stringResource(R.string.communities_login_required), onLogin = onRequireLogin)
            } else {
                CommunityList(state = state, list = state.current, onLoadMore = onLoadMore, onRetry = onRetry, onReload = onReload, onOpenCommunity = onOpenCommunity)
            }
        }
    }
}

@Composable
private fun CommunityList(
    state: CommunitiesHubState,
    list: CommunityListState,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onReload: () -> Unit,
    onOpenCommunity: (String) -> Unit,
) {
    val searching = state.query.isNotBlank()
    when {
        list.rows.isEmpty() && list.loading -> LoadingPanel(description = stringResource(R.string.communities_loading))
        list.rows.isEmpty() && list.error != null -> FeedErrorState(kind = list.error, onRetry = onRetry)
        list.rows.isEmpty() -> FeedEmptyState(
            onRefresh = onReload,
            title = stringResource(R.string.communities_empty_title),
            body = when {
                searching -> stringResource(R.string.communities_empty_search, state.query.trim())
                state.tab == CommunitiesTab.Mine -> stringResource(R.string.communities_empty_mine)
                else -> stringResource(R.string.communities_empty_all)
            },
        )
        else -> {
            val listState = rememberLazyListState()

            LaunchedEffect(list.loading, state.tab) { if (!list.loading) listState.scrollToItem(0) }
            LoadNextNearTheEnd(listState, keys = listOf(list.rows.size, list.appending, list.error), onLoadNext = onLoadMore)
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
                items(items = list.rows, key = { it.slug }, contentType = { "community" }) { row ->
                    CommunityRow(row = row, onClick = { onOpenCommunity(row.slug) })
                }
                if (list.appending) {
                    item(key = "#appending", contentType = "footer") {
                        Text(
                            text = stringResource(R.string.communities_loading_more),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = SideMargin, vertical = 12.dp),
                        )
                    }
                }
                if (list.error != null) {
                    item(key = "#error", contentType = "footer") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = SideMargin), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.communities_more_failed), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.feed_retry)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CommunityRow(row: CommunityRowUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val open = stringResource(R.string.communities_open, row.name)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = open, role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(imageUrl = row.avatarUrl, name = row.name, size = 48.dp, decorative = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (row.joined) BadgeLabel(stringResource(R.string.communities_joined))
            }
            row.description?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = communityCountsText(row.members, row.posts),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun communityCountForm(count: Int): PolishPluralForm = if (count >= 1000) PolishPluralForm.Many else PolishPlural.form(count)

internal fun communityMembersRes(count: Int): Int =
    if (communityCountForm(count) == PolishPluralForm.One) R.string.communities_members_one else R.string.communities_members_other

internal fun communityPostsRes(count: Int): Int = when (communityCountForm(count)) {
    PolishPluralForm.One -> R.string.communities_posts_one
    PolishPluralForm.Few -> R.string.communities_posts_few
    PolishPluralForm.Many -> R.string.communities_posts_many
}

@Composable
private fun communityCountsText(members: Int, posts: Int): String =
    stringResource(communityMembersRes(members), compactCount(members)) + " · " + stringResource(communityPostsRes(posts), compactCount(posts))
