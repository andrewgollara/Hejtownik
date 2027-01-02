package pl.hejtownik.android.ui.commandcenter.demo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.PanelMarkActions
import pl.hejtownik.android.commandcenter.PanelMarks
import pl.hejtownik.android.commandcenter.StaffAccess
import pl.hejtownik.android.commandcenter.demo.CommandCenterDemoState
import pl.hejtownik.android.commandcenter.demo.CommandCenterDemoViewModel
import pl.hejtownik.android.ui.SecureWindowWhile
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.commandcenter.ActionLogRowUi
import pl.hejtownik.android.ui.commandcenter.ActionLogSheet
import pl.hejtownik.android.ui.commandcenter.CommandCenterActions
import pl.hejtownik.android.ui.commandcenter.CommandCenterContent
import pl.hejtownik.android.ui.commandcenter.CommandCenterLinks
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
fun CommandCenterDemoScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CommandCenterDemoViewModel = koinViewModel(),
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
    val state by viewModel.state.collectAsStateWithLifecycle()
    val now by rememberDemoSecondClock(viewModel.clock)
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var logOpen by rememberSaveable { mutableStateOf(false) }
    var logRows by remember { mutableStateOf(demoActionLogRows(viewModel.clock.now())) }

    var marks by remember { mutableStateOf(PanelMarks.None) }
    val actions = remember(viewModel) {
        CommandCenterActions(
            onRefresh = viewModel::refresh,
            onTogglePause = viewModel::togglePause,
            onProfile = viewModel::setProfile,
            onRetrySession = viewModel::retrySession,
            watch = viewModel.watchActions,
            marks = PanelMarkActions(onSeen = { keys -> marks = marks.withSeen(keys) }),
        )
    }
    CommandCenterDemoContent(
        state = state,
        now = now,
        nowMillis = { viewModel.clock.now().toEpochMilliseconds() },
        actions = actions,
        sheetOpen = sheetOpen,
        onSheetOpen = { sheetOpen = it },
        onFast = viewModel::setFast,
        onBack = onBack,
        logRows = logRows,
        logOpen = logOpen,
        onLogOpen = { logOpen = it },
        onLogClear = { logRows = emptyList() },
        panelMarks = marks,
        modifier = modifier.pointerInput(viewModel) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    viewModel.touch()
                }
            }
        },
    )
}

@Composable
internal fun CommandCenterDemoContent(
    state: CommandCenterDemoState,
    now: Instant,
    nowMillis: () -> Long,
    actions: CommandCenterActions,
    sheetOpen: Boolean,
    onSheetOpen: (Boolean) -> Unit,
    onFast: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    logRows: List<ActionLogRowUi> = emptyList(),
    logOpen: Boolean = false,
    onLogOpen: (Boolean) -> Unit = {},
    onLogClear: () -> Unit = {},
    panelMarks: PanelMarks = PanelMarks.Untracked,
) {
    val colors = MaterialTheme.colorScheme
    val openSheet by rememberUpdatedState(onSheetOpen)
    val links = remember { demoLinks { openSheet(true) } }
    Scaffold(
        modifier = modifier,
        snackbarHost = { ShellSnackbarHost() },
        topBar = {
            HejtoDetailTopBar(
                title = stringResource(R.string.command_center_demo_title),
                onBack = onBack,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.tertiaryContainer,
                    scrolledContainerColor = colors.tertiaryContainer,
                    navigationIconContentColor = colors.onTertiaryContainer,
                    titleContentColor = colors.onTertiaryContainer,
                    actionIconContentColor = colors.onTertiaryContainer,
                ),
            )
        },
    ) { innerPadding ->
        Column(Modifier.padding(innerPadding)) {
            DemoBanner()
            CommandCenterContent(
                screen = state.panel,
                now = now,
                nowMillis = nowMillis,
                actions = actions,
                modifier = Modifier.weight(1f),
                widgets = state.widgets,
                links = links,
                staffAccess = DemoStaffAccess,
                panelMarks = panelMarks,
                onOpenActionLog = { onLogOpen(true) },
                header = { DemoControls(phase = state.phase, fast = state.fast, onFast = onFast, onExampleAction = { onSheetOpen(true) }) },
            )
        }
    }
    if (sheetOpen) DemoActionSheet(onClose = { onSheetOpen(false) })
    if (logOpen) ActionLogSheet(rows = logRows, onClear = onLogClear, onClose = { onLogOpen(false) }, example = true)
}

internal val DemoStaffAccess = StaffAccess(ModeratorLevel.Admin, breakdownOptIn = true)

internal fun demoLinks(showExample: () -> Unit) = CommandCenterLinks(
    openReportGroup = { _, _ -> showExample() },
    openAllReports = showExample,
    openPost = { showExample() },
    openComment = { _, _ -> showExample() },
    openCommunity = { showExample() },
    openTag = { showExample() },
    openProfile = { showExample() },
    canModerate = { true },
    moderate = { showExample() },
)

@Composable
private fun rememberDemoSecondClock(clock: Clock): State<Instant> = produceState(clock.now(), clock) {
    while (true) {
        delay(1_000)
        value = clock.now()
    }
}
