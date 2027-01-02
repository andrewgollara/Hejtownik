package pl.hejtownik.android.ui.route

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteSettingsUi
import pl.hejtownik.android.route.RouteSettingsViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import pl.hejtownik.android.route.TorModuleState
import pl.hejtownik.android.route.formatMegabytes
import pl.hejtownik.android.route.moduleLine
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.android.route.checkLines
import pl.hejtownik.android.route.wg.ConfigFile
import pl.hejtownik.android.route.wg.readConfigFile
import pl.hejtownik.android.route.routeModeNameRes
import pl.hejtownik.android.route.statusLine
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun RouteSettingsScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: RouteSettingsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                when (val file = withContext(Dispatchers.IO) { readConfigFile { context.contentResolver.openInputStream(uri) } }) {
                    is ConfigFile.Text -> viewModel.importText(file.text)
                    ConfigFile.TooBig -> viewModel.fileTooBig()
                    ConfigFile.Unreadable -> viewModel.fileUnreadable()
                }
            }
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.onConsentResult(granted = result.resultCode == Activity.RESULT_OK)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.notificationsChanged() }
    DisposableEffect(viewModel) { onDispose { viewModel.clearServerTest() } }
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.route_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        RouteSettingsContent(
            state = state,
            onSelect = { viewModel.select(it) },
            onDisable = viewModel::disable,
            onRetry = viewModel::retry,
            onCheck = viewModel::check,
            onDownloadModule = viewModel::downloadModule,
            onCancelDownload = viewModel::cancelDownload,
            onRemoveModule = viewModel::removeModule,
            onKeepModule = viewModel::keepModule,
            onImportText = viewModel::importText,
            onPickFile = { picker.launch(arrayOf("*/*")) },
            onConfirmImport = viewModel::confirmImport,
            onCancelImport = viewModel::cancelImport,
            onDeleteConfig = viewModel::deleteWireGuard,
            onConsent = { viewModel.consentIntent()?.let { consent.launch(it) } ?: viewModel.onConsentResult(granted = true) },
            onSaveProxy = viewModel::saveProxy,
            onConfirmProxy = viewModel::confirmProxy,
            onCancelProxyEdit = viewModel::cancelProxyEdit,
            onDeleteProxy = viewModel::deleteProxy,
            onDismissTorHeldNotice = viewModel::dismissTorHeldNotice,
            onTestServer = viewModel::testServer,
            onAskDirectTest = viewModel::askDirectTest,
            onConfirmDirectTest = viewModel::confirmDirectTest,
            onCancelDirectTest = viewModel::cancelDirectTest,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
fun RouteSettingsContent(
    state: RouteSettingsUi,
    onSelect: (RouteMode) -> Unit,
    onDisable: () -> Unit,
    onRetry: () -> Unit,
    onCheck: () -> Unit,
    modifier: Modifier = Modifier,
    onDownloadModule: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onRemoveModule: () -> Unit = {},
    onKeepModule: () -> Unit = {},
    onImportText: (String) -> Unit = {},
    onPickFile: () -> Unit = {},
    onConfirmImport: () -> Unit = {},
    onCancelImport: () -> Unit = {},
    onDeleteConfig: () -> Unit = {},
    onConsent: () -> Unit = {},
    onSaveProxy: (String) -> Unit = {},
    onConfirmProxy: () -> Unit = {},
    onCancelProxyEdit: () -> Unit = {},
    onDeleteProxy: () -> Unit = {},
    onDismissTorHeldNotice: () -> Unit = {},
    onTestServer: () -> Unit = {},
    onAskDirectTest: () -> Unit = {},
    onConfirmDirectTest: () -> Unit = {},
    onCancelDirectTest: () -> Unit = {},
) {
    val mode = state.view.mode

    var typedProxy by remember { mutableStateOf("") }
    ProxyDialogs(state = state, onConfirm = onConfirmProxy, onCancel = onCancelProxyEdit)
    ServerTestDialog(state = state, onConfirm = onConfirmDirectTest, onCancel = onCancelDirectTest)

    var consent by rememberSaveable { mutableStateOf(false) }
    if (consent) {
        ConsentDialog(
            sizeBytes = state.module.sizeBytes(),
            onConfirm = {
                consent = false
                onDownloadModule()
            },
            onDismiss = { consent = false },
        )
    }
    if (state.askRemoval && state.module.sizeBytes() != null) {
        RemovalDialog(sizeBytes = state.module.sizeBytes(), onRemove = onRemoveModule, onKeep = onKeepModule)
    }

    var pasting by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf("") }
    var confirmingDelete by remember { mutableStateOf(false) }
    WireGuardDialogs(
        state = state,
        pasting = pasting,
        pasted = pasted,
        onPastedChange = { pasted = it },
        onDismissPaste = {
            pasting = false
            pasted = ""
        },
        onNext = {
            val text = pasted
            pasting = false
            pasted = ""
            onImportText(text)
        },
        onConfirmImport = onConfirmImport,
        onCancelImport = onCancelImport,
        confirmingDelete = confirmingDelete,
        onConfirmDelete = {
            confirmingDelete = false
            onDeleteConfig()
        },
        onDismissDelete = { confirmingDelete = false },
    )
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.l),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        item(key = "#intro") { BodyText(stringResource(R.string.route_intro)) }

        if (state.torHeldNotice) {
            item(key = "#tor-held") {
                Row(
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = stringResource(R.string.route_tor_held_notice), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismissTorHeldNotice, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_tor_held_ok)) }
                }
            }
        }
        item(key = "#modes") {
            val group = stringResource(R.string.route_modes_group)
            Column(Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = group }) {

                for (each in listOf(RouteMode.Off, RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy).filter { state.offers(it) || it == mode }) {
                    ModeRow(
                        mode = each,
                        selected = each == mode,
                        availability = state.availability(each),
                        onSelect = { onSelect(each) },
                    )
                }
            }
        }
        if (state.module != TorModuleState.Hidden) {
            item(key = "#module") {
                TorModuleBlock(state = state, onAskDownload = { consent = true }, onCancel = onCancelDownload, onRemove = onRemoveModule)
            }
        }
        item(key = "#status") {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                Heading(stringResource(R.string.route_status_heading))

                Text(
                    text = statusLine(state.view).text(),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (state.torNotificationHidden) BodyText(stringResource(R.string.route_tor_notification_hidden))
                if (mode != RouteMode.Off) {
                    Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                        if (state.view.state is RouteState.Blocked) {
                            Button(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_retry)) }
                        }
                        OutlinedButton(onClick = onDisable, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_disable)) }
                    }
                }
            }
        }
        wireGuardItems(state = state, onPaste = { pasting = true }, onPickFile = onPickFile, onDeleteConfig = { confirmingDelete = true }, onConsent = onConsent)
        proxyItems(
            state = state,
            typed = typedProxy,
            onTypedChange = { typedProxy = it },
            onSave = {
                onSaveProxy(typedProxy)
                typedProxy = ""
            },
            onDelete = onDeleteProxy,
        )
        item(key = "#check") {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                OutlinedButton(onClick = onCheck, enabled = mode != RouteMode.Off, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.route_check))
                }

                when {
                    mode == RouteMode.Off -> BodyText(stringResource(R.string.route_check_needs_mode))
                    state.checkResult != null -> Column(
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
                    ) {
                        for (line in checkLines(state.checkResult)) Text(text = line.text(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        serverTestItems(state = state, onTest = onTestServer, onAskDirect = onAskDirectTest)
        item(key = "#notes") {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                Heading(stringResource(R.string.route_notes_heading))
                for (note in notes(state)) BodyText(stringResource(note))
            }
        }
    }
}

private fun notes(state: RouteSettingsUi): List<Int> = buildList {
    add(R.string.route_note_scope)
    if (state.offersTor) {
        add(R.string.route_note_cloudflare)
        add(R.string.route_note_exit)
    }
    if (state.offersWireGuard) {
        add(R.string.route_note_operator)
        add(R.string.route_note_one_vpn)
    }
    if (state.hasProxy()) add(R.string.route_note_proxy)
    add(R.string.route_note_outside)
}

@Composable
private fun BodyText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Heading(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

@Composable
private fun ModeRow(mode: RouteMode, selected: Boolean, availability: RouteAvailability, onSelect: () -> Unit) {
    val enabled = availability == RouteAvailability.Available
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = HejtoSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            Text(text = stringResource(routeModeNameRes(mode)), style = MaterialTheme.typography.bodyLarge)
            val description = when (mode) {
                RouteMode.Off -> R.string.route_mode_off_text
                RouteMode.Tor -> R.string.route_mode_tor_text
                RouteMode.WireGuard -> R.string.route_mode_wireguard_text
                RouteMode.Proxy -> R.string.route_mode_proxy_text
            }
            Text(text = stringResource(description), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (availability is RouteAvailability.Unavailable) {
                val why = when (availability.why) {
                    RouteUnavailable.NoConfig -> R.string.route_mode_needs_config
                    RouteUnavailable.NoProxy -> R.string.route_mode_needs_proxy
                    RouteUnavailable.NotInThisVersion -> R.string.route_mode_unavailable
                }
                Text(text = stringResource(why), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun TorModuleState.sizeBytes(): Long? = when (this) {
    is TorModuleState.NotInstalled -> sizeBytes
    is TorModuleState.Outdated -> sizeBytes
    is TorModuleState.Damaged -> sizeBytes
    is TorModuleState.Installed -> sizeBytes
    is TorModuleState.Failed -> sizeBytes
    is TorModuleState.Downloading -> total
    TorModuleState.Hidden, TorModuleState.Checking, TorModuleState.UnsupportedPhone -> null
}

@Composable
private fun TorModuleBlock(state: RouteSettingsUi, onAskDownload: () -> Unit, onCancel: () -> Unit, onRemove: () -> Unit) {
    val module = state.module
    val mode = state.view.mode
    val canDownload = mode != RouteMode.WireGuard
    val canRemove = mode != RouteMode.Tor
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Heading(stringResource(R.string.route_module_heading))
        moduleLine(module)?.let {
            Text(
                text = it.text(),
                style = MaterialTheme.typography.bodyLarge,
                color = if (module is TorModuleState.Failed || module is TorModuleState.Damaged) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (module is TorModuleState.Downloading) {
            val progressText = stringResource(R.string.route_module_progress)
            val fraction = if (module.total > 0) (module.read.toFloat() / module.total).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = progressText
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            when (module) {
                is TorModuleState.NotInstalled ->
                    Button(onClick = onAskDownload, enabled = canDownload, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_module_download)) }
                is TorModuleState.Outdated -> {
                    Button(onClick = onAskDownload, enabled = canDownload, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_module_update)) }
                    RemoveButton(enabled = canRemove, onRemove = onRemove)
                }
                is TorModuleState.Damaged -> {
                    Button(onClick = onAskDownload, enabled = canDownload, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_module_download_again)) }
                    RemoveButton(enabled = canRemove, onRemove = onRemove)
                }
                is TorModuleState.Failed ->
                    Button(onClick = onAskDownload, enabled = canDownload, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_retry)) }
                is TorModuleState.Installed -> RemoveButton(enabled = canRemove, onRemove = onRemove)
                is TorModuleState.Downloading ->
                    OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_module_cancel)) }
                TorModuleState.Hidden, TorModuleState.Checking, TorModuleState.UnsupportedPhone -> Unit
            }
        }
        if (!canDownload && module.canBeDownloaded()) BodyText(stringResource(R.string.route_module_wireguard_note))
        if (!canRemove && module.canBeRemoved()) BodyText(stringResource(R.string.route_module_in_use))
    }
}

private fun TorModuleState.canBeDownloaded(): Boolean =
    this is TorModuleState.NotInstalled || this is TorModuleState.Outdated || this is TorModuleState.Damaged || this is TorModuleState.Failed

private fun TorModuleState.canBeRemoved(): Boolean = this is TorModuleState.Installed || this is TorModuleState.Outdated || this is TorModuleState.Damaged

@Composable
private fun RemoveButton(enabled: Boolean, onRemove: () -> Unit) {
    OutlinedButton(onClick = onRemove, enabled = enabled, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_module_remove)) }
}

@Composable
private fun ConsentDialog(sizeBytes: Long?, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.route_module_consent_title)) },
        text = { Text(stringResource(R.string.route_module_consent_text, sizeBytes?.let { formatMegabytes(it) }.orEmpty())) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.route_module_consent_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.route_module_consent_cancel)) } },
    )
}

@Composable
private fun RemovalDialog(sizeBytes: Long?, onRemove: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(R.string.route_module_remove_title)) },
        text = { Text(stringResource(R.string.route_module_remove_text, sizeBytes?.let { formatMegabytes(it) }.orEmpty())) },
        confirmButton = { TextButton(onClick = onRemove) { Text(stringResource(R.string.route_module_remove_ok)) } },
        dismissButton = { TextButton(onClick = onKeep) { Text(stringResource(R.string.route_module_remove_keep)) } },
    )
}
