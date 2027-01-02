package pl.hejtownik.android.ui.watch

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.ui.SecureWindowWhile
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.route.LeaveKind
import pl.hejtownik.android.ui.route.LocalExternalLeave
import pl.hejtownik.android.watch.WatchEditorUi
import pl.hejtownik.android.watch.WatchEditorViewModel
import pl.hejtownik.android.watch.WatchPhase
import pl.hejtownik.android.watch.WatchScreen
import pl.hejtownik.android.watch.readWatchFile
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.markdown.shareText
import kotlin.time.Duration

@Composable
fun WatchEditorScreen(onBack: () -> Unit, modifier: Modifier = Modifier, onRoleLost: () -> Unit = onBack, viewModel: WatchEditorViewModel = koinViewModel()) {
    SecureWindowWhile(secure = true)
    val ui by viewModel.state.collectAsStateWithLifecycle()
    if (ui.phase == WatchPhase.Unavailable) LaunchedEffect(Unit) { onRoleLost() }
    val context = LocalContext.current
    val leave = LocalExternalLeave.current
    val scope = rememberCoroutineScope()
    val chooserTitle = stringResource(R.string.watch_share_title)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch { viewModel.importFile(readWatchFile { context.contentResolver.openInputStream(uri) }) }
        }
    }
    val leaveEditor = { if (!viewModel.back()) onBack() }
    BackHandler(enabled = ui.screen != WatchScreen.List) { viewModel.back() }
    val actions = remember(viewModel, picker, leave, chooserTitle) {
        WatchEditorActions(
            onBack = leaveEditor,
            list = WatchListActions(
                onAdd = viewModel::openNew,
                onOpenEntry = viewModel::openEntry,
                onToggle = viewModel::toggleEnabled,
                onFilter = viewModel::setFilter,
                onTester = viewModel::openTester,
                onIgnored = viewModel::openIgnored,
                onStarter = viewModel::openStarter,
                onDismissNotice = viewModel::dismissNotice,
            ),
            entry = WatchEntryActions(
                onEdit = viewModel::edit,
                onSample = viewModel::setSample,
                onSampleKind = viewModel::setSampleKind,
                onSave = viewModel::save,
                onSnooze = viewModel::snooze,
            ),
            onDeleteEntry = viewModel::delete,
            onTesterText = viewModel::setTesterText,
            onTesterKind = viewModel::setTesterKind,
            onIgnoreAuthor = viewModel::ignoreAuthor,
            onRemoveAuthor = viewModel::removeIgnoredAuthor,
            onRemovePost = viewModel::removeIgnoredPost,
            onStarterConfirm = viewModel::confirmStarter,
            onImportOpen = viewModel::openImport,
            onImportText = viewModel::setImportText,
            onImportPick = { picker.launch(arrayOf("*/*")) },
            onImportConfirm = viewModel::confirmImport,
            onExportAsk = viewModel::beginExport,
            onExport = {
                leave.request(LeaveKind.Share) {
                    val text = viewModel.exportText()
                    val shared = text != null && try { context.shareText(text, chooserTitle) } catch (_: RuntimeException) { false }
                    if (text != null && !shared) viewModel.exportFailed()
                }
            },
            onClearAll = viewModel::clearAll,
        )
    }
    WatchEditorContent(ui = ui, actions = actions, modifier = modifier)
}

class WatchEditorActions(
    val onBack: () -> Unit = {},
    val list: WatchListActions = WatchListActions(),
    val entry: WatchEntryActions = WatchEntryActions(),
    val onDeleteEntry: (String) -> Unit = {},
    val onTesterText: (String) -> Unit = {},
    val onTesterKind: (ContentKind) -> Unit = {},
    val onIgnoreAuthor: (String, Duration?) -> Boolean = { _, _ -> true },
    val onRemoveAuthor: (String) -> Unit = {},
    val onRemovePost: (String) -> Unit = {},
    val onStarterConfirm: () -> Unit = {},
    val onImportOpen: () -> Unit = {},
    val onImportText: (String) -> Unit = {},
    val onImportPick: () -> Unit = {},
    val onImportConfirm: (replace: Boolean) -> Unit = {},
    val onExportAsk: () -> Boolean = { true },
    val onExport: () -> Unit = {},
    val onClearAll: () -> Unit = {},
)

private enum class Asking { Nothing, DeleteEntry, ClearAll, Replace, Export, StartOver }

@Composable
internal fun WatchEditorContent(ui: WatchEditorUi, actions: WatchEditorActions, modifier: Modifier = Modifier) {
    var asking by remember { mutableStateOf(Asking.Nothing) }
    val page = ui.screen
    WithoutPersonalizedLearning {
        Scaffold(
            modifier = modifier,
            snackbarHost = { ShellSnackbarHost() },
            topBar = {
                HejtoDetailTopBar(
                    title = stringResource(titleOf(page)),
                    onBack = actions.onBack,
                    actions = { if (page == WatchScreen.List && ui.phase == WatchPhase.Ready) MoreMenu(ui, actions, ask = { asking = it }) },
                )
            },
        ) { innerPadding ->
            Box(Modifier.fillMaxSize().padding(innerPadding)) {
                when (ui.phase) {
                    WatchPhase.Unavailable -> HejtoState(
                        kind = HejtoStateKind.Locked,
                        title = stringResource(R.string.watch_unavailable_title),
                        body = stringResource(R.string.command_center_unavailable_body),
                    )
                    WatchPhase.Loading -> LoadingPanel(stringResource(R.string.watch_loading))
                    WatchPhase.Unreadable -> HejtoState(
                        kind = HejtoStateKind.Offline,
                        title = stringResource(R.string.watch_unreadable_title),
                        body = stringResource(R.string.watch_unreadable_body),
                        action = { HejtoStateAction(stringResource(R.string.watch_unreadable_start_over), onClick = { asking = Asking.StartOver }) },
                    )
                    WatchPhase.Ready -> ReadyContent(ui, actions, ask = { asking = it })
                }
            }
        }
    }
    Questions(ui, actions, asking, dismiss = { asking = Asking.Nothing })
}

private fun titleOf(page: WatchScreen): Int = when (page) {
    WatchScreen.List -> R.string.watch_title
    is WatchScreen.Entry -> if (page.draft.id == null) R.string.watch_title_new else R.string.watch_title_edit
    is WatchScreen.Tester -> R.string.watch_title_tester
    WatchScreen.Ignored -> R.string.watch_title_ignored
    WatchScreen.Starter -> R.string.watch_title_starter
    is WatchScreen.Import -> R.string.watch_title_import
}

@Composable
private fun ReadyContent(ui: WatchEditorUi, actions: WatchEditorActions, ask: (Asking) -> Unit) {
    val fill = Modifier.fillMaxSize()
    when (val page = ui.screen) {
        WatchScreen.List -> WatchListContent(ui, actions.list, fill)
        is WatchScreen.Entry -> WatchEntryForm(
            page = page,
            check = checkNotNull(ui.check),
            sampleResult = ui.sampleResult,
            now = ui.now,
            actions = WatchEntryActions(
                onEdit = actions.entry.onEdit,
                onSample = actions.entry.onSample,
                onSampleKind = actions.entry.onSampleKind,
                onSave = actions.entry.onSave,
                onDelete = { ask(Asking.DeleteEntry) },
                onSnooze = actions.entry.onSnooze,
            ),
            modifier = fill,
        )
        is WatchScreen.Tester -> WatchTesterContent(page, ui.testerResult, listEmpty = ui.total == 0, onText = actions.onTesterText, onKind = actions.onTesterKind, modifier = fill)
        WatchScreen.Ignored -> WatchIgnoredContent(
            authors = ui.ignoredAuthors,
            posts = ui.ignoredPosts,
            notice = ui.notice,
            onIgnoreAuthor = actions.onIgnoreAuthor,
            onRemoveAuthor = actions.onRemoveAuthor,
            onRemovePost = actions.onRemovePost,
            onDismissNotice = actions.list.onDismissNotice,
            modifier = fill,
        )
        WatchScreen.Starter -> ui.starter?.let { WatchStarterContent(it, onConfirm = actions.onStarterConfirm, onCancel = actions.onBack, modifier = fill) }
        is WatchScreen.Import -> WatchImportContent(
            page = page,
            outcome = ui.import,
            onText = actions.onImportText,
            onPickFile = actions.onImportPick,
            onAdd = { actions.onImportConfirm(false) },
            onReplace = { ask(Asking.Replace) },
            modifier = fill,
        )
    }
}

@Composable
private fun RowScope.MoreMenu(ui: WatchEditorUi, actions: WatchEditorActions, ask: (Asking) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(HejtoIcons.More, contentDescription = stringResource(R.string.watch_more)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.watch_menu_starter)) }, onClick = { open = false; actions.list.onStarter() })
            DropdownMenuItem(text = { Text(stringResource(R.string.watch_menu_import)) }, onClick = { open = false; actions.onImportOpen() })
            DropdownMenuItem(text = { Text(stringResource(R.string.watch_menu_export)) }, enabled = ui.canExport, onClick = { open = false; if (actions.onExportAsk()) ask(Asking.Export) })
            DropdownMenuItem(text = { Text(stringResource(R.string.watch_menu_ignored)) }, onClick = { open = false; actions.list.onIgnored() })
            DropdownMenuItem(text = { Text(stringResource(R.string.watch_menu_clear)) }, onClick = { open = false; ask(Asking.ClearAll) })
        }
    }
}

@Composable
private fun Questions(ui: WatchEditorUi, actions: WatchEditorActions, asking: Asking, dismiss: () -> Unit) {
    val entryId = (ui.screen as? WatchScreen.Entry)?.draft?.id
    when (asking) {
        Asking.Nothing -> Unit
        Asking.DeleteEntry -> if (entryId != null) {
            Question(R.string.watch_delete_title, R.string.watch_delete_body, R.string.watch_delete_confirm, dismiss) { actions.onDeleteEntry(entryId) }
        }
        Asking.ClearAll -> Question(R.string.watch_clear_title, R.string.watch_clear_body, R.string.watch_clear_confirm, dismiss, actions.onClearAll)
        Asking.StartOver -> Question(R.string.watch_start_over_title, R.string.watch_start_over_body, R.string.watch_clear_confirm, dismiss, actions.onClearAll)
        Asking.Replace -> Question(R.string.watch_replace_title, R.string.watch_replace_body, R.string.watch_replace_confirm, dismiss) { actions.onImportConfirm(true) }
        Asking.Export -> Question(R.string.watch_export_title, R.string.watch_export_body, R.string.watch_export_confirm, dismiss, actions.onExport)
    }
}

@Composable
private fun Question(title: Int, body: Int, confirm: Int, dismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(body)) },
        confirmButton = { TextButton(onClick = { dismiss(); onConfirm() }) { Text(stringResource(confirm)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.watch_cancel)) } },
    )
}
