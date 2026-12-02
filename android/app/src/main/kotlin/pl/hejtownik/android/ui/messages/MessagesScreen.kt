package pl.hejtownik.android.ui.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.messages.ConversationRowUi
import pl.hejtownik.android.messages.MessagesUiState
import pl.hejtownik.android.messages.MessagesViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadNextNearTheEnd
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.FeedFooter
import pl.hejtownik.android.ui.feed.FeedRefreshErrorBar
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.repo.ConversationListStatus
import pl.hejtownik.designsystem.component.HejtoConversationRow
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoNavBarDefaults
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.component.HejtoSkeletonBlock
import pl.hejtownik.designsystem.component.HejtoSkeletonLine
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.component.MessageAction
import pl.hejtownik.designsystem.component.rememberHejtoShimmer
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoStateMetrics
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun MessagesScreen(
    onBack: () -> Unit,
    onOpenConversation: (uuid: String) -> Unit,
    onNewConversation: () -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MessagesViewModel = koinViewModel(),
) {
    SecureMessagesWindow()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.pollWhileShown() }
    }
    MessagesContent(
        state = state,
        onBack = onBack,
        onOpen = { uuid ->
            viewModel.opened(uuid)
            onOpenConversation(uuid)
        },
        onNewConversation = onNewConversation,
        onRequireLogin = onRequireLogin,
        onTab = viewModel::setTab,
        onQuery = viewModel::setQuery,
        onRefresh = viewModel::refresh,
        onRetry = viewModel::retry,
        onLoadNext = viewModel::loadNext,
        onArchive = viewModel::archive,
        onUnarchive = viewModel::unarchive,
        onDelete = viewModel::delete,
        consentCard = { ConsentCardHost(access = state.access) },
        modifier = modifier,
    )
}

@Composable
fun MessagesContent(
    state: MessagesUiState,
    onBack: () -> Unit,
    onOpen: (uuid: String) -> Unit,
    onNewConversation: () -> Unit,
    onRequireLogin: () -> Unit,
    onTab: (ConversationListStatus) -> Unit,
    onQuery: (String) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    onArchive: (String) -> Unit,
    onUnarchive: (String) -> Unit,
    onDelete: (String) -> Unit,

    consentCard: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {

    var deleting by remember { mutableStateOf<String?>(null) }
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.title_messages), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
        floatingActionButton = {
            if (state.loggedIn && state.verified) {
                ExtendedFloatingActionButton(
                    onClick = onNewConversation,
                    icon = { Icon(HejtoIcons.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.messages_new)) },
                    containerColor = HejtoTheme.accent.accent,
                    contentColor = HejtoTheme.accent.onAccent,
                )
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                !state.loggedIn -> GuestMessagesPanel(onRequireLogin)
                state.verified -> ConversationList(
                    state = state,
                    onOpen = onOpen,
                    onNewConversation = onNewConversation,
                    onTab = onTab,
                    onQuery = onQuery,
                    onRefresh = onRefresh,
                    onRetry = onRetry,
                    onLoadNext = onLoadNext,
                    onArchive = onArchive,
                    onUnarchive = onUnarchive,
                    onAskDelete = { deleting = it },
                    consentCard = consentCard,
                )
                state.checking -> LoadingPanel(description = stringResource(R.string.messages_checking))
                state.probeError != null -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    FeedErrorState(kind = state.probeError, onRetry = onRetry)
                }
                state.access is MessagingAccess.NoAccess -> NoAccessPanel(canRecheck = state.canRecheck, onRecheck = onRefresh)
                else -> LoadingPanel(description = stringResource(R.string.messages_checking))
            }
        }
    }
    deleting?.let { uuid ->
        AlertDialogDelete(
            onConfirm = {
                deleting = null
                onDelete(uuid)
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ConversationList(
    state: MessagesUiState,
    onOpen: (String) -> Unit,
    onNewConversation: () -> Unit,
    onTab: (ConversationListStatus) -> Unit,
    onQuery: (String) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    onArchive: (String) -> Unit,
    onUnarchive: (String) -> Unit,
    onAskDelete: (String) -> Unit,
    consentCard: @Composable () -> Unit,
) {
    val listState = rememberLazyListState()
    LoadNextNearTheEnd(listState, listOf(state.rows.size, state.appending, state.appendError, state.loadState), onLoadNext)
    val archive = stringResource(R.string.messages_archive)
    val restore = stringResource(R.string.messages_restore)
    val delete = stringResource(R.string.messages_delete)
    HejtoPullToRefresh(isRefreshing = state.refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),

            contentPadding = PaddingValues(bottom = HejtoNavBarDefaults.ContentBottomPadding + HejtoSpacing.xxxl + HejtoSpacing.l),
        ) {
            item(key = "#consent", contentType = "consent") { consentCard() }
            item(key = "#controls", contentType = "controls") {
                ListControls(state = state, onTab = onTab, onQuery = onQuery, onCheckNow = onRefresh)
            }
            state.refreshError?.let { kind ->
                item(key = "#refresh-error", contentType = "refresh-error") {
                    FeedRefreshErrorBar(kind = kind, onRetry = onRetry, modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin))
                }
            }
            when (val load = state.loadState) {
                FeedLoadState.Initial -> items(count = SkeletonRows, key = { "#skeleton-$it" }, contentType = { "skeleton" }) { ConversationRowSkeleton() }
                FeedLoadState.Empty -> item(key = "#empty", contentType = "empty") {
                    EmptyConversations(state = state, onNewConversation = onNewConversation)
                }
                is FeedLoadState.Error -> item(key = "#error", contentType = "error") {
                    FeedErrorState(kind = load.kind, onRetry = onRetry)
                }
                FeedLoadState.Content -> {
                    items(items = state.rows, key = { "c:${it.uuid}" }, contentType = { "row" }) { row ->
                        val archived = state.tab == ConversationListStatus.Archived
                        HejtoConversationRow(
                            name = row.name,
                            preview = row.preview,
                            timeLabel = row.timeLabel,
                            unread = row.unread,
                            muted = row.muted,
                            avatarUrl = row.avatarUrl,
                            onClick = { onOpen(row.uuid) },
                            onClickLabel = stringResource(R.string.messages_open_conversation, row.name),
                            actions = listOf(
                                if (archived) MessageAction(restore) { onUnarchive(row.uuid) } else MessageAction(archive) { onArchive(row.uuid) },
                                MessageAction(delete) { onAskDelete(row.uuid) },
                            ),
                        )
                    }
                    item(key = "#footer", contentType = "footer") {
                        FeedFooter(appending = state.appending, appendError = state.appendError, endReached = state.endReached, onRetry = onRetry)
                    }
                }
            }
        }
    }
}

private const val SkeletonRows = 6

@Composable
private fun ListControls(state: MessagesUiState, onTab: (ConversationListStatus) -> Unit, onQuery: (String) -> Unit, onCheckNow: () -> Unit) {
    val tabs = listOf(ConversationListStatus.Active, ConversationListStatus.Archived)
    Column(
        modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin).padding(top = HejtoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        HejtoSegmentedControl(
            options = listOf(stringResource(R.string.messages_tab_active), stringResource(R.string.messages_tab_archived)),
            selectedIndex = tabs.indexOf(state.tab),
            onSelect = { onTab(tabs[it]) },
            groupLabel = stringResource(R.string.messages_tabs_label),
        )
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            singleLine = true,
            label = { Text(stringResource(R.string.messages_search_label)) },
            leadingIcon = { Icon(HejtoIcons.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.messages_search_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCheckNow, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.messages_check_now))
            }
        }
    }
}

@Composable
private fun EmptyConversations(state: MessagesUiState, onNewConversation: () -> Unit) {
    val searching = state.query.trim().length >= 2
    val archived = state.tab == ConversationListStatus.Archived
    val (title, body) = when {
        searching -> R.string.messages_empty_search_title to R.string.messages_empty_search_body
        archived -> R.string.messages_empty_archived_title to R.string.messages_empty_archived_body
        else -> R.string.messages_empty_title to R.string.messages_empty_body
    }
    HejtoState(
        kind = HejtoStateKind.Empty,
        title = stringResource(title),
        body = stringResource(body),
        action = if (!searching && !archived) ({ HejtoStateAction(text = stringResource(R.string.messages_new), onClick = onNewConversation) }) else null,
    )
}

@Composable
fun GuestMessagesPanel(onRequireLogin: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
        HejtoState(
            kind = HejtoStateKind.Locked,
            title = stringResource(R.string.messages_guest_title),
            body = stringResource(R.string.messages_guest_body),
            action = { HejtoStateAction(text = stringResource(R.string.messages_login), onClick = onRequireLogin) },
        )
    }
}

@Composable
fun NoAccessPanel(canRecheck: Boolean, onRecheck: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
        HejtoState(
            kind = HejtoStateKind.Locked,
            title = stringResource(R.string.messages_no_access_title),
            body = stringResource(R.string.messages_no_access_body),
            action = if (canRecheck) ({ HejtoStateAction(text = stringResource(R.string.messages_no_access_recheck), onClick = onRecheck) }) else null,
        )
        if (!canRecheck) {
            Text(
                text = stringResource(R.string.messages_no_access_wait),
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.xl),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ConversationRowSkeleton() {
    val shimmer = rememberHejtoShimmer()
    val line = androidx.compose.material3.MaterialTheme.shapes.extraSmall
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.m)
            .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        HejtoSkeletonBlock(Modifier.size(HejtoCardMetrics.avatar), CircleShape, shimmer)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            HejtoSkeletonLine(0.4f, HejtoCardMetrics.skeletonName, line, shimmer)
            HejtoSkeletonLine(0.85f, HejtoStateMetrics.skeletonLine, line, shimmer)
        }
    }
}

@Composable
private fun AlertDialogDelete(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.messages_delete_confirm_title)) },
        text = { Text(stringResource(R.string.messages_delete_confirm_text)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.messages_delete_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.messages_cancel)) }
        },
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun MessagesListPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            MessagesContent(
                state = MessagesUiState(
                    loggedIn = true,
                    access = MessagingAccess.Verified,
                    rows = listOf(
                        ConversationRowUi("1", "anna_test", "anna_test", null, "Hej! Widziałaś nowy wpis o Kotlinie?", "5 min temu", unread = true, muted = false),
                        ConversationRowUi("2", "bartek_test", "bartek_test", null, "Ty: Dzięki, odezwę się jutro", "wczoraj", unread = false, muted = false),
                    ),
                    loadState = FeedLoadState.Content,
                    endReached = true,
                ),
                onBack = {}, onOpen = {}, onNewConversation = {}, onRequireLogin = {}, onTab = {}, onQuery = {}, onRefresh = {},
                onRetry = {}, onLoadNext = {}, onArchive = {}, onUnarchive = {}, onDelete = {},
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun NoAccessPreview() {
    HejtownikTheme(dynamicColor = false) { Surface { NoAccessPanel(canRecheck = false, onRecheck = {}) } }
}
