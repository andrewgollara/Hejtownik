@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.search.RecentSearches
import pl.hejtownik.android.search.SearchTab
import pl.hejtownik.android.search.SearchUiState
import pl.hejtownik.android.search.SearchViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.feed.PostListActions
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.theme.HejtoSpacing

private val QueryLimit = InputTransformation {
    if (length > RecentSearches.MAX_LENGTH) replace(RecentSearches.MAX_LENGTH, length, "")
}

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val field = rememberTextFieldState(initialText = state.input)

    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect(viewModel::onInputChange)
    }

    val tracked = ContentNavigation(
        openPost = { slug -> viewModel.onResultOpened(); navigation.openPost(slug) },
        openPostFromNotification = navigation.openPostFromNotification,
        openProfile = { username -> viewModel.onResultOpened(); navigation.openProfile(username) },
        openTag = navigation.openTag,
        openCommunity = navigation.openCommunity,
        openReactions = navigation.openReactions,
    )
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.search_title), onBack = onBack, scrollBehavior = scrollBehavior) },
        bottomBar = {
            SearchDock(
                state = state,
                field = field,
                onSubmit = { viewModel.submit(field.text.toString()) },
                onPickRecent = { query ->
                    field.setTextAndPlaceCursorAtEnd(query)
                    viewModel.submit(query)
                },
                onForgetRecent = viewModel::forgetRecent,
                onClearRecent = viewModel::clearRecent,
            )
        },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        SearchContent(
            state = state,
            navigation = tracked,
            onSelectTab = viewModel::selectTab,
            postActions = PostListActions(
                onLikeToggle = { slug, wants -> viewModel.toggleLike(slug, wants, onRequireLogin) },
                onFavoriteToggle = { slug, wants -> viewModel.toggleFavorite(slug, wants, onRequireLogin) },
                onFollowToggle = { slug, wants -> viewModel.toggleFollow(slug, wants, onRequireLogin) },
                onReveal = viewModel::reveal,
                onRefresh = viewModel::refresh,
                onRetry = viewModel::retry,
                onLoadNext = viewModel::loadNext,
                onResume = viewModel::relabel,
            ),
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
fun SearchDock(
    state: SearchUiState,
    field: TextFieldState,
    onSubmit: () -> Unit,
    onPickRecent: (String) -> Unit,
    onForgetRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (field.text.isEmpty()) focus.requestFocus() }
    Surface(color = HejtoElevation.Sticky.container(), modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier.windowInsetsPadding(
                WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            ),
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (!state.hasQuery) {
                RecentSearchChips(recent = state.recent, onPick = onPickRecent, onForget = onForgetRecent, onClear = onClearRecent)
            }
            OutlinedTextField(
                state = field,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.s)
                    .focusRequester(focus),
                shape = CircleShape,
                label = { Text(stringResource(R.string.search_field_label)) },
                leadingIcon = { Icon(HejtoIcons.Search, contentDescription = null) },
                trailingIcon = {
                    if (field.text.isNotEmpty()) {

                        IconButton(onClick = {
                            field.setTextAndPlaceCursorAtEnd("")
                            focus.requestFocus()
                        }) {
                            Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.search_field_clear))
                        }
                    }
                },
                lineLimits = TextFieldLineLimits.SingleLine,
                inputTransformation = QueryLimit,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = KeyboardActionHandler {
                    onSubmit()
                    keyboard?.hide()
                    focusManager.clearFocus()
                },
            )
        }
    }
}

@Composable
fun SearchContent(
    state: SearchUiState,
    navigation: ContentNavigation,
    onSelectTab: (SearchTab) -> Unit,
    postActions: PostListActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        val tabLabels = listOf(
            stringResource(R.string.search_tab_posts),
            stringResource(R.string.search_tab_users),
            stringResource(R.string.search_tab_communities),
            stringResource(R.string.search_tab_tags),
        )
        PrimaryScrollableTabRow(selectedTabIndex = state.tab.ordinal, edgePadding = 0.dp, modifier = Modifier.semantics { selectableGroup() }) {
            SearchTab.entries.forEachIndexed { index, tab ->
                Tab(selected = state.tab == tab, onClick = { onSelectTab(tab) }, text = { Text(tabLabels[index]) })
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                !state.hasQuery -> SearchHintPanel(hasRecent = state.recent.isNotEmpty())
                state.queryTooShort -> SearchTooShortPanel(tab = state.tab)
                state.tab == SearchTab.Posts -> PostResultsList(
                    list = state.posts,
                    query = state.query,
                    onOpenPost = navigation.openPost,
                    onRefresh = postActions.onRefresh,
                    onRetry = postActions.onRetry,
                    onLoadNext = postActions.onLoadNext,
                    onResume = postActions.onResume,
                    modifier = Modifier.fillMaxSize(),
                )
                state.tab == SearchTab.Users -> UserResultsList(
                    list = state.users,
                    query = state.query,
                    onOpenProfile = navigation.openProfile,
                    onRefresh = postActions.onRefresh,
                    onRetry = postActions.onRetry,
                    onLoadNext = postActions.onLoadNext,
                )
                state.tab == SearchTab.Communities -> CommunityResultsList(
                    list = state.communities,
                    query = state.query,
                    onOpenCommunity = navigation.openCommunity,
                    onRefresh = postActions.onRefresh,
                    onRetry = postActions.onRetry,
                    onLoadNext = postActions.onLoadNext,
                )
                else -> TagResultsList(
                    list = state.tags,
                    query = state.query,
                    onOpenTag = navigation.openTag,
                    onRefresh = postActions.onRefresh,
                    onRetry = postActions.onRetry,
                    onLoadNext = postActions.onLoadNext,
                )
            }
        }
    }
}
