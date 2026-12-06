package pl.hejtownik.android.ui.notifications

import android.content.ClipData
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import org.koin.compose.koinInject
import kotlinx.coroutines.launch
import pl.hejtownik.designsystem.markdown.openExternalUrl
import pl.hejtownik.android.notifications.communityUrl
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.standing.WarningSheetViewModel
import pl.hejtownik.android.ui.standing.WarningSheet
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.notifications.NotificationDay
import pl.hejtownik.android.notifications.NotificationItem
import pl.hejtownik.android.notifications.NotificationKind
import pl.hejtownik.android.notifications.NotificationTarget
import pl.hejtownik.android.notifications.NotificationsUiState
import pl.hejtownik.android.notifications.NotificationsViewModel
import pl.hejtownik.android.notifications.groupByDay
import pl.hejtownik.android.ui.common.LoadNextNearTheEnd
import pl.hejtownik.android.ui.feed.FeedEmptyState
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.FeedFooter
import pl.hejtownik.android.ui.feed.FeedRefreshErrorBar
import pl.hejtownik.android.ui.feed.messageRes
import pl.hejtownik.core.repo.NotificationScope
import pl.hejtownik.designsystem.component.HejtoFilterGroup
import pl.hejtownik.designsystem.component.HejtoNavBarDefaults
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun NotificationsScreen(
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotificationsViewModel = koinViewModel(),
    onOpenWarnings: () -> Unit = {},
    warnings: WarningSheetViewModel = koinViewModel(),
    viewer: ViewerStore = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sheet by warnings.state.collectAsStateWithLifecycle()
    var warningUuid by rememberSaveable { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copiedText = stringResource(R.string.notifications_shape_copied)
    WarningSheet(state = sheet, onDismiss = warnings::dismiss, onRetry = { warningUuid?.let(warnings::retry) })
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.relabel()
            viewModel.pollWhileShown()
        }
    }
    NotificationsContent(
        state = state,
        onScopeChange = viewModel::setScope,
        onOpen = { item ->

            viewModel.markRead(item.id)
            when (val target = item.target) {
                is NotificationTarget.Post -> navigation.openPostFromNotification(target.slug)
                is NotificationTarget.Profile -> navigation.openProfile(target.username)
                is NotificationTarget.Warning -> {
                    if (target.uuid != null) {
                        warningUuid = target.uuid
                        warnings.open(target.uuid)
                    } else {
                        onOpenWarnings()
                    }
                }
                is NotificationTarget.Community -> uriHandler.openExternalUrl(communityUrl(target.slug))
                NotificationTarget.OwnProfile -> viewer.username.value?.let(navigation.openProfile)
                NotificationTarget.NotificationsList -> Unit
                null -> Unit
            }
        },
        onSwipeRead = { item -> viewModel.markReadWithUndo(item.id) },
        onCopyShape = {
            viewModel.shapeReport()?.let { report ->
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, report))) }
                Toast.makeText(context, copiedText, Toast.LENGTH_SHORT).show()
            }
        },
        onRefresh = viewModel::refresh,
        onRetry = viewModel::retry,
        onLoadNext = viewModel::loadNext,
        onShowLogin = onRequireLogin,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NotificationsContent(
    state: NotificationsUiState,
    onScopeChange: (NotificationScope) -> Unit,
    onOpen: (NotificationItem) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    onShowLogin: () -> Unit,
    modifier: Modifier = Modifier,
    onSwipeRead: (NotificationItem) -> Unit = {},
    onCopyShape: () -> Unit = {},
) {
    if (!state.loggedIn) {
        GuestNotificationsPanel(onShowLogin = onShowLogin, modifier = modifier)
        return
    }
    val listState = rememberLazyListState()
    LoadNextNearTheEnd(listState, listOf(state.items.size, state.appending, state.appendError, state.loadState), onLoadNext)
    val loading = stringResource(R.string.notifications_loading)
    val groups = remember(state.items) { groupByDay(state.items) }
    HejtoPullToRefresh(isRefreshing = state.refreshing, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = HejtoSpacing.s, bottom = HejtoNavBarDefaults.ContentBottomPadding),
        ) {
            item(key = "#controls", contentType = "controls") {
                NotificationScopeControls(scope = state.scope, onScopeChange = onScopeChange)
            }
            state.refreshError?.let { kind ->
                item(key = "#refresh-error", contentType = "refresh-error") {
                    FeedRefreshErrorBar(kind = kind, onRetry = onRetry, modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin))
                }
            }
            when (val load = state.loadState) {
                FeedLoadState.Initial -> item(key = "#loading", contentType = "loading") {
                    Box(
                        Modifier.fillMaxWidth().semantics {
                            contentDescription = loading
                            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                        },
                    ) {
                        NotificationListSkeleton()
                    }
                }
                FeedLoadState.Empty -> item(key = "#empty", contentType = "empty") {

                    val mine = state.scope == NotificationScope.My
                    FeedEmptyState(
                        onRefresh = onRefresh,
                        title = stringResource(if (mine) R.string.notifications_empty_title else R.string.notifications_empty_followed_title),
                        body = stringResource(if (mine) R.string.notifications_empty_my else R.string.notifications_empty_followed),
                        kind = if (mine) HejtoStateKind.Celebrating else HejtoStateKind.Empty,
                    )
                }
                is FeedLoadState.Error -> item(key = "#error", contentType = "error") {
                    FeedErrorState(kind = load.kind, onRetry = onRetry, message = errorText(load.kind))
                }
                FeedLoadState.Content -> {
                    for (group in groups) {
                        stickyHeader(key = "#day:${group.day.name}", contentType = "day") { NotificationDayHeader(group.day, onCopyShape) }

                        items(items = group.items, key = { "n:${it.id}" }, contentType = { "notification" }) { item ->
                            SwipeableNotificationRow(item = item, onOpen = onOpen, onSwipeRead = onSwipeRead)
                        }
                    }
                    item(key = "#footer", contentType = "footer") {
                        FeedFooter(
                            appending = state.appending,
                            appendError = state.appendError,
                            endReached = state.endReached,
                            onRetry = onRetry,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun errorText(kind: FeedError): String =
    stringResource(if (kind == FeedError.Decoding) R.string.notifications_error_decoding else kind.messageRes)

@Composable
private fun NotificationScopeControls(scope: NotificationScope, onScopeChange: (NotificationScope) -> Unit) {
    val scopes = listOf(NotificationScope.My, NotificationScope.Followed)
    HejtoFilterGroup(
        options = listOf(stringResource(R.string.notifications_scope_my), stringResource(R.string.notifications_scope_followed)),
        selectedIndex = scopes.indexOf(scope),
        onSelect = { onScopeChange(scopes[it]) },
        groupLabel = stringResource(R.string.notifications_scope_label),
        contentPadding = PaddingValues(horizontal = HejtoSpacing.screenMargin),
    )
}

@StringRes
internal fun NotificationDay.labelRes(): Int = when (this) {
    NotificationDay.Today -> R.string.notifications_day_today
    NotificationDay.Yesterday -> R.string.notifications_day_yesterday
    NotificationDay.Earlier -> R.string.notifications_day_earlier
}

@Composable
private fun NotificationDayHeader(day: NotificationDay, onCopyShape: () -> Unit) {
    val copyLabel = stringResource(R.string.notifications_shape_copy)
    Text(
        text = stringResource(day.labelRes()),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(onCopyShape) { detectTapGestures(onLongPress = { onCopyShape() }) }
            .padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.s)
            .semantics {
                heading()
                customActions = listOf(CustomAccessibilityAction(copyLabel) { onCopyShape(); true })
            },
    )
}

@Composable
fun MarkAllReadAction(enabled: Boolean, marking: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.notifications_mark_all_read)
    val busy = stringResource(R.string.notifications_marking_read)
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { if (marking) stateDescription = busy },
    ) {
        Icon(HejtoIcons.DoneAll, contentDescription = label)
    }
}

@Composable
fun GuestNotificationsPanel(onShowLogin: () -> Unit, modifier: Modifier = Modifier) {
    val sample = NotificationItem(
        id = "sample",
        kind = NotificationKind.Comment,
        title = stringResource(R.string.notifications_guest_sample_title),
        excerpt = stringResource(R.string.notifications_guest_sample_excerpt),
        unread = false,
        timeLabel = stringResource(R.string.notifications_guest_sample_time),
        createdAt = kotlin.time.Instant.fromEpochMilliseconds(0),
        target = null,
    )
    Box(
        modifier = modifier.fillMaxSize().padding(bottom = HejtoNavBarDefaults.ContentBottomPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            HejtoState(
                kind = HejtoStateKind.Locked,
                title = stringResource(R.string.notifications_guest_title),
                body = stringResource(R.string.notifications_guest_body),
                preview = {

                    Box(Modifier.clip(MaterialTheme.shapes.medium).clearAndSetSemantics { }) {
                        NotificationRow(item = sample, onOpen = {})
                    }
                },
                action = { HejtoStateAction(text = stringResource(R.string.notifications_login), onClick = onShowLogin) },
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun NotificationListPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            NotificationsContent(
                state = NotificationSampleData.state,
                onScopeChange = {},
                onOpen = {},
                onSwipeRead = {},
                onRefresh = {},
                onRetry = {},
                onLoadNext = {},
                onShowLogin = {},
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun NotificationListLoadingPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            NotificationsContent(
                state = NotificationSampleData.state.copy(items = emptyList(), loadState = FeedLoadState.Initial),
                onScopeChange = {},
                onOpen = {},
                onSwipeRead = {},
                onRefresh = {},
                onRetry = {},
                onLoadNext = {},
                onShowLogin = {},
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun GuestNotificationsPreview() {
    HejtownikTheme(dynamicColor = false) { Surface { GuestNotificationsPanel(onShowLogin = {}) } }
}

@PreviewLightDark
@Composable
private fun MarkAllReadActionPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Row(Modifier.padding(HejtoSpacing.s), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                MarkAllReadAction(enabled = true, marking = false, onClick = {})
                MarkAllReadAction(enabled = false, marking = false, onClick = {})
            }
        }
    }
}
