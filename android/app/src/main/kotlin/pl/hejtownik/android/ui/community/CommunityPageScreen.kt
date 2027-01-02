package pl.hejtownik.android.ui.community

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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.community.CommunityHeaderState
import pl.hejtownik.android.community.CommunityHeaderUi
import pl.hejtownik.android.community.CommunityPageUiState
import pl.hejtownik.android.community.CommunityPageViewModel
import pl.hejtownik.android.community.CommunityPostsState
import pl.hejtownik.android.community.CommunityPostsViewModel
import pl.hejtownik.android.community.MemberRole
import pl.hejtownik.android.community.MemberRowUi
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LabeledCount
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.common.NotFoundPanel
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.PostListActions
import pl.hejtownik.android.ui.feed.PostListSection
import pl.hejtownik.android.ui.feed.SortAndPeriodControls
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoFilterGroup
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun CommunityPageScreen(
    slug: String,
    onBack: () -> Unit,
    onRequireLogin: () -> Unit,
    onOpenProfile: (username: String) -> Unit,
    navigation: ContentNavigation,
    modifier: Modifier = Modifier,
    viewModel: CommunityPageViewModel = koinViewModel(parameters = { parametersOf(slug) }),
    postsViewModel: CommunityPostsViewModel = koinViewModel(parameters = { parametersOf(slug) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val posts by postsViewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(TabPosts) }
    val title = (state.header as? CommunityHeaderState.Content)?.community?.name ?: stringResource(R.string.community_page_title)
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = title, onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        val tabs: @Composable () -> Unit = { CommunityTabs(selected = tab, onSelect = { tab = it }) }
        if (tab == TabPosts && state.header is CommunityHeaderState.Content) {
            CommunityPostsContent(
                state = state,
                posts = posts,
                navigation = navigation,
                actions = remember(postsViewModel, onRequireLogin) {
                    PostListActions(
                        onLikeToggle = { postSlug, wants -> postsViewModel.toggleLike(postSlug, wants, onRequireLogin) },
                        onFavoriteToggle = { postSlug, wants -> postsViewModel.toggleFavorite(postSlug, wants, onRequireLogin) },
                        onFollowToggle = { postSlug, wants -> postsViewModel.toggleFollowPost(postSlug, wants, onRequireLogin) },
                        onReveal = postsViewModel::reveal,
                        onRefresh = postsViewModel::refresh,
                        onRetry = postsViewModel::retry,
                        onLoadNext = postsViewModel::loadNext,
                        onResume = postsViewModel::relabel,
                        onContinueAfterMute = postsViewModel::continueAfterMute,
                        onHide = postsViewModel::hidePost,
                    )
                },
                tabs = tabs,
                onJoin = { viewModel.join(onRequireLogin) },
                onLeave = { viewModel.askLeave(onRequireLogin) },
                onSortChange = postsViewModel::setSort,
                onPeriodChange = postsViewModel::setPeriod,
                modifier = Modifier.padding(innerPadding),
            )
        } else {
            CommunityPageContent(
                state = state,
                onBack = onBack,
                onRetry = viewModel::retry,
                onJoin = { viewModel.join(onRequireLogin) },
                onLeave = { viewModel.askLeave(onRequireLogin) },
                onLoadMore = viewModel::loadMore,
                onOpenProfile = onOpenProfile,
                tabs = tabs,
                modifier = Modifier.padding(innerPadding),
            )
        }
    }
    if (state.confirmingLeave) {
        AlertDialog(
            onDismissRequest = viewModel::cancelLeave,
            title = { Text(stringResource(R.string.community_leave_title)) },
            text = { Text(stringResource(R.string.community_leave_body)) },
            confirmButton = { TextButton(onClick = { viewModel.confirmLeave(onRequireLogin) }) { Text(stringResource(R.string.community_leave_confirm)) } },
            dismissButton = { TextButton(onClick = viewModel::cancelLeave) { Text(stringResource(R.string.own_cancel)) } },
        )
    }
}

@Composable
fun CommunityPageContent(
    state: CommunityPageUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onJoin: () -> Unit,
    onLeave: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
    tabs: (@Composable () -> Unit)? = null,
) {
    when (val header = state.header) {
        CommunityHeaderState.Loading -> LoadingPanel(stringResource(R.string.community_page_loading), modifier)
        CommunityHeaderState.NotFound -> NotFoundPanel(
            message = stringResource(R.string.community_page_not_found),
            backLabel = stringResource(R.string.profile_back),
            onBack = onBack,
            modifier = modifier,
        )
        is CommunityHeaderState.Error -> Box(modifier.fillMaxSize()) {
            FeedErrorState(kind = header.kind, onRetry = onRetry, modifier = Modifier.align(Alignment.TopCenter))
        }
        is CommunityHeaderState.Content -> LazyColumn(modifier.fillMaxSize()) {
            item(key = "#header") { Header(header.community, state, onJoin, onLeave) }
            item(key = "#members-title") {
                if (tabs != null) {
                    tabs()
                } else {
                    Text(
                        text = stringResource(R.string.community_members_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
                    )
                }
            }
            val members = state.members
            when {
                members.loading -> item(key = "#members-loading") {
                    Text(stringResource(R.string.community_members_loading), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                }
                members.error != null -> item(key = "#members-error") {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.community_members_failed), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.blocked_more)) }
                    }
                }
                members.rows.isEmpty() -> item(key = "#members-empty") {
                    Text(stringResource(R.string.community_members_empty), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                }
                else -> {
                    items(items = members.rows, key = { "member:${it.username}" }) { row -> MemberRow(row) { onOpenProfile(row.username) } }
                    if (members.hasMore) {
                        item(key = "#members-more") {
                            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (members.moreFailed) Text(stringResource(R.string.blocked_more_failed), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = onLoadMore, enabled = !members.loadingMore, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                                    Text(stringResource(R.string.blocked_more))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val TabPosts = 0
private const val TabMembers = 1

@Composable
private fun CommunityTabs(selected: Int, onSelect: (Int) -> Unit) {
    HejtoFilterGroup(
        options = listOf(stringResource(R.string.community_tab_posts), stringResource(R.string.community_members_title)),
        selectedIndex = selected,
        onSelect = onSelect,
        groupLabel = stringResource(R.string.community_tab_label),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
private fun CommunityPostsContent(
    state: CommunityPageUiState,
    posts: CommunityPostsState,
    navigation: ContentNavigation,
    actions: PostListActions,
    tabs: @Composable () -> Unit,
    onJoin: () -> Unit,
    onLeave: () -> Unit,
    onSortChange: (FeedSort) -> Unit,
    onPeriodChange: (Period) -> Unit,
    modifier: Modifier = Modifier,
) {
    val community = (state.header as CommunityHeaderState.Content).community
    val listState = rememberLazyListState()
    PostListSection(
        list = posts.list,
        navigation = navigation,
        actions = actions,
        modifier = modifier,
        listState = listState,
        bottomPadding = 16.dp,
        header = {
            item(key = "#header", contentType = "community") { Header(community, state, onJoin, onLeave) }
            item(key = "#tabs", contentType = "tabs") { tabs() }
            item(key = "#ordering", contentType = "ordering") {
                SortAndPeriodControls(
                    sort = posts.sort,
                    period = posts.period,
                    showsPeriod = posts.showsPeriod,
                    onSortChange = onSortChange,
                    onPeriodChange = onPeriodChange,
                )
            }
        },
        empty = {
            Text(
                text = stringResource(R.string.community_posts_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
            )
        },
    )
}

@Composable
private fun Header(community: CommunityHeaderUi, state: CommunityPageUiState, onJoin: () -> Unit, onLeave: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text = community.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        community.category?.let { Text(text = it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        community.description?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LabeledCount(count = state.memberCount ?: community.members, label = stringResource(R.string.community_members_label))
            LabeledCount(count = community.posts, label = stringResource(R.string.community_posts_label))
        }
        if (state.joined) {
            OutlinedButton(onClick = onLeave, enabled = !state.busy, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.community_leave))
            }
        } else {
            Button(onClick = onJoin, enabled = !state.busy, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.community_join))
            }
        }
    }
}

@Composable
private fun MemberRow(row: MemberRowUi, onOpen: () -> Unit) {
    val open = stringResource(R.string.blocked_open_profile, row.username)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = open, role = Role.Button, onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(imageUrl = row.avatarUrl, name = row.username, size = 40.dp, decorative = true)
        Text(text = row.username, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        val label = when (row.role) {
            MemberRole.Owner -> R.string.community_role_owner
            MemberRole.Admin -> R.string.community_role_admin
            MemberRole.Moderator -> R.string.community_role_moderator
            MemberRole.Member -> null
        }
        label?.let { Text(text = stringResource(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
    }
}
