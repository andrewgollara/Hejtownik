package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.commandcenter.CommandCenterScreenState
import pl.hejtownik.android.commandcenter.CommandCenterViewModel
import pl.hejtownik.android.commandcenter.CommandCenterWidget
import pl.hejtownik.android.commandcenter.LiveWidgets
import pl.hejtownik.android.commandcenter.NeedsYou
import pl.hejtownik.android.commandcenter.PanelMarkActions
import pl.hejtownik.android.commandcenter.PanelMarks
import pl.hejtownik.android.commandcenter.StaffAccess
import pl.hejtownik.android.commandcenter.StreamFilter
import pl.hejtownik.android.commandcenter.WatchActions
import pl.hejtownik.android.commandcenter.WidgetLayout
import pl.hejtownik.android.commandcenter.needsYouNow
import pl.hejtownik.android.ui.SecureWindowWhile
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.designsystem.component.HejtoAnnouncementGate
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.LocalHejtoAnnouncementGate
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.theme.HejtoSpacing
import kotlin.time.Clock
import kotlin.time.Instant

internal class CommandCenterActions(
    val onRefresh: () -> Unit = {},
    val onTogglePause: () -> Unit = {},
    val onProfile: (LiveProfile) -> Unit = {},
    val onRetrySession: () -> Unit = {},
    val watch: WatchActions = WatchActions.None,
    val marks: PanelMarkActions = PanelMarkActions(),
)

@Composable
fun CommandCenterScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRoleLost: () -> Unit = onBack,
    links: CommandCenterLinks = CommandCenterLinks.None,
    onOpenActionLog: (() -> Unit)? = null,
    onOpenWatchEditor: (() -> Unit)? = null,
    viewModel: CommandCenterViewModel = koinViewModel(),
) {
    SecureWindowWhile(secure = true)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.setScreenStarted(true)
                Lifecycle.Event.ON_STOP -> viewModel.setScreenStarted(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        viewModel.setScreenStarted(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.setScreenStarted(false)
        }
    }
    val allowed by viewModel.allowed.collectAsStateWithLifecycle()
    val screen by viewModel.state.collectAsStateWithLifecycle()
    val widgets by viewModel.widgets.collectAsStateWithLifecycle()
    val visible by viewModel.visibleWidgets.collectAsStateWithLifecycle()
    val staffAccess by viewModel.staffAccess.collectAsStateWithLifecycle()
    if (!allowed) LaunchedEffect(Unit) { onRoleLost() }
    val now by rememberSecondClock()
    val actions = CommandCenterActions(
        onRefresh = viewModel::refresh,
        onTogglePause = viewModel::togglePause,
        onProfile = viewModel::setProfile,
        onRetrySession = viewModel::retrySession,
        watch = viewModel.watchActions,
        marks = PanelMarkActions(onSeen = viewModel::markSeen),
    )
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    val panelMarks by viewModel.marks.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier.pointerInput(viewModel) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    viewModel.touch()
                }
            }
        },
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.command_center_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        val content = Modifier.padding(innerPadding).fillMaxSize()
        when {
            !allowed -> HejtoState(
                kind = HejtoStateKind.Locked,
                title = stringResource(R.string.command_center_unavailable_title),
                body = stringResource(R.string.command_center_unavailable_body),
                modifier = content,
            )
            screen is CommandCenterScreenState.Ready -> CommandCenterContent(
                screen = screen as CommandCenterScreenState.Ready,
                now = now,
                nowMillis = { System.currentTimeMillis() },
                actions = actions,
                modifier = content,
                widgets = widgets,
                links = links,
                visible = visible,
                staffAccess = staffAccess,
                onOpenActionLog = onOpenActionLog,
                onOpenWatchEditor = onOpenWatchEditor,
                layout = layout,
                panelMarks = panelMarks,
            )
            else -> LoadingPanel(description = stringResource(R.string.command_center_loading), modifier = content)
        }
    }
}

internal val TwoPaneFrom = 600.dp

internal val PinBarFromHeight = 440.dp

@Composable
internal fun CommandCenterContent(
    screen: CommandCenterScreenState.Ready,
    now: Instant,
    nowMillis: () -> Long,
    actions: CommandCenterActions,
    modifier: Modifier = Modifier,
    widgets: LiveWidgets = LiveWidgets.Empty,
    links: CommandCenterLinks = CommandCenterLinks.None,
    visible: Set<CommandCenterWidget> = CommandCenterWidget.entries.toSet(),
    staffAccess: StaffAccess = StaffAccess.Aggregates,
    onOpenActionLog: (() -> Unit)? = null,
    onOpenWatchEditor: (() -> Unit)? = null,
    layout: WidgetLayout = WidgetLayout(),
    panelMarks: PanelMarks = PanelMarks.Untracked,
    header: @Composable () -> Unit = {},
) {
    val state = screen.state
    val shown = remember(layout, visible) { layout.shown(visible) }
    val needs = remember(shown, state, widgets, now.toEpochMilliseconds() / NEEDS_REFRESH_MILLIS) { needsYouNow(shown, state, widgets, now) }
    var streamFilter by rememberSaveable(stateSaver = StreamFilterSaver) { mutableStateOf(StreamFilter()) }
    val showsStream = CommandCenterWidget.NewContent in shown
    val gate = remember { HejtoAnnouncementGate() }
    CompositionLocalProvider(
        LocalNeedsYou provides needs,
        LocalPanelMarks provides panelMarks,
        LocalPanelMarkActions provides actions.marks,
        LocalHejtoAnnouncementGate provides gate,
    ) {
        BoxWithConstraints(modifier) {
            val twoPane = maxWidth >= TwoPaneFrom

            val pinBar = maxHeight >= PinBarFromHeight
            val bar: @Composable () -> Unit = {
                CommandCenterBottomBar(
                    userPaused = state.userPaused,
                    refreshing = state.refreshing,
                    onRefresh = actions.onRefresh,
                    onTogglePause = actions.onTogglePause,
                    filter = if (showsStream) streamFilter else null,
                    onFilter = { streamFilter = it },
                )
            }
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                CommandCenterFreshnessBar(
                    status = state.status,
                    now = now,
                    nowMillis = nowMillis,
                    refreshing = state.refreshing,
                    profile = screen.profile,
                    notice = screen.notice,
                    onProfile = actions.onProfile,
                    onRetrySession = actions.onRetrySession,
                )
                val logShown = onOpenActionLog != null && CommandCenterWidget.ActionLog in visible
                val slot = PanelSlots(screen, now, widgets, links, actions, staffAccess, onOpenActionLog.takeIf { logShown }, onOpenWatchEditor, streamFilter) { streamFilter = it }
                val paneModifier = Modifier.padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.s)
                if (twoPane) {
                    val (left, right) = shown.partition { it in LeftPane }
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                        Pane(Modifier.weight(1f).fillMaxHeight().then(paneModifier).testTag("pane-left")) {
                            header()
                            left.forEach { slot.Draw(it) }
                            if (shown.isEmpty()) AllHidden()
                            slot.Footer()
                            if (!pinBar) bar()
                        }
                        Pane(Modifier.weight(1f).fillMaxHeight().then(paneModifier).testTag("pane-right")) {
                            right.forEach { slot.Draw(it) }
                        }
                    }
                } else {
                    Pane(Modifier.weight(1f).fillMaxWidth().then(paneModifier).testTag("pane-single")) {
                        header()
                        shown.forEach { slot.Draw(it) }
                        if (shown.isEmpty()) AllHidden()
                        slot.Footer()
                        if (!pinBar) bar()
                    }
                }
                if (pinBar) bar()
            }
        }
    }
}

private val LeftPane = setOf(CommandCenterWidget.Pulse, CommandCenterWidget.ReportQueue)

private const val NEEDS_REFRESH_MILLIS = 60_000L

@Composable
private fun Pane(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m), content = content)
}

@Composable
private fun AllHidden() {
    Text(
        stringResource(R.string.command_center_all_hidden),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = HejtoSpacing.m),
    )
}

private class PanelSlots(
    val screen: CommandCenterScreenState.Ready,
    val now: Instant,
    val widgets: LiveWidgets,
    val links: CommandCenterLinks,
    val actions: CommandCenterActions,
    val staffAccess: StaffAccess,
    val onOpenActionLog: (() -> Unit)?,
    val onOpenWatchEditor: (() -> Unit)?,
    val streamFilter: StreamFilter,
    val onStreamFilter: (StreamFilter) -> Unit,
) {
    @Composable
    fun Footer() {
        if (onOpenActionLog != null) ActionLogEntryRow(onOpen = onOpenActionLog)
    }

    @Composable
    fun Draw(widget: CommandCenterWidget) {
        val state = screen.state
        val tag = Modifier.testTag("widget-${widget.name}")
        when (widget) {
            CommandCenterWidget.Pulse -> PulseStrip(pulse = state.pulse, phase = state.status.phase, now = now, onRetry = actions.onRefresh, modifier = tag)
            CommandCenterWidget.ReportQueue -> ReportQueueWidget(
                reports = widgets.reports,
                source = state.status.sources[LiveSource.Reports],
                phase = state.status.phase,
                now = now,
                links = links,
                onRetry = actions.onRefresh,
                modifier = tag,
            )
            CommandCenterWidget.WatchFeed -> WatchFeedWidget(
                watch = state.watch,
                postsSource = state.status.sources[LiveSource.Posts],
                commentsSource = state.status.sources[LiveSource.Comments],
                postsLoaded = widgets.posts.updatedAt != null,
                commentsLoaded = widgets.comments.updatedAt != null,
                phase = state.status.phase,
                paused = state.userPaused,
                now = now,
                links = links,
                actions = actions.watch,
                onOpenEditor = onOpenWatchEditor,
                onRetry = actions.onRefresh,
                modifier = tag,
            )
            CommandCenterWidget.HotThreads -> HotThreadsWidget(
                threads = state.hotThreads,
                source = state.status.sources[LiveSource.Comments],
                answered = widgets.comments.updatedAt != null,
                phase = state.status.phase,
                now = now,
                links = links,
                onRetry = actions.onRefresh,
                modifier = tag,
            )
            CommandCenterWidget.NewContent -> NewContentStreamWidget(
                posts = widgets.posts,
                comments = widgets.comments,
                postsSource = state.status.sources[LiveSource.Posts],
                commentsSource = state.status.sources[LiveSource.Comments],
                phase = state.status.phase,
                now = now,
                links = links,
                onRetry = actions.onRefresh,
                modifier = tag,
                filter = streamFilter,
                onFilter = onStreamFilter,
            )
            CommandCenterWidget.StaffActivity -> StaffActivityWidget(
                decisions = widgets.decisions,
                access = staffAccess,
                source = state.status.sources[LiveSource.Decisions],
                phase = state.status.phase,
                now = now,
                links = links,
                onRetry = actions.onRefresh,
                modifier = tag,
            )
            CommandCenterWidget.HotSpots -> HotSpotsWidget(
                spots = state.hotSpots,
                source = state.status.sources[LiveSource.Posts],
                answered = widgets.posts.updatedAt != null,
                phase = state.status.phase,
                now = now,
                links = links,
                onRetry = actions.onRefresh,
                modifier = tag,
            )
            CommandCenterWidget.Trends -> TrendsWidget(trends = state.trends, now = now, modifier = tag)
            CommandCenterWidget.ActionLog -> Unit
        }
    }
}

@Composable
private fun rememberSecondClock(): State<Instant> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(Clock.System.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            value = Clock.System.now()
            while (true) {
                delay(1_000)
                value = Clock.System.now()
            }
        }
    }
}
