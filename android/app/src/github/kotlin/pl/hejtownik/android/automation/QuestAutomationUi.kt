package pl.hejtownik.android.automation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.core.automation.QuestAutomationLimits
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoSettingsChevron
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Instant

@Composable
fun QuestAutomationEliteRow(onOpen: () -> Unit) {

    val store = remember { GlobalContext.getOrNull()?.getOrNull<AutomationPrefsStore>() }
    val on = store?.state?.collectAsStateWithLifecycle()?.value?.enabled ?: false
    QuestAutomationEliteRowContent(on = on, onOpen = onOpen)
}

@Composable
internal fun QuestAutomationEliteRowContent(on: Boolean, onOpen: () -> Unit) {
    HejtoSettingsRow(
        title = stringResource(R.string.qa_row_title),
        value = stringResource(if (on) R.string.qa_row_on else R.string.qa_row_off),
        onClick = onOpen,
        trailing = { HejtoSettingsChevron() },
        icon = HejtoIcons.Flame,
    )
}

@Composable
fun QuestAutomationScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: QuestAutomationViewModel = koinViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.qa_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { padding ->
        QuestAutomationContent(
            ui = ui,
            onEnabled = viewModel::setEnabled,
            onPiorun = viewModel::setPiorun,
            onStart = viewModel::setStart,
            onComment = viewModel::setComment,
            onSaveComments = viewModel::saveComments,
            onStop = viewModel::stop,
            onConfirmConsent = viewModel::confirmConsent,
            onDismissConsent = viewModel::dismissConsent,
            modifier = Modifier.padding(padding),
        )
    }
}

@Composable
fun QuestAutomationContent(
    ui: QuestAutomationUi,
    onEnabled: (Boolean) -> Unit,
    onPiorun: (Boolean) -> Unit,
    onStart: (Boolean) -> Unit,
    onComment: (Boolean) -> Unit,
    onSaveComments: (String) -> Unit,
    onStop: () -> Unit,
    onConfirmConsent: () -> Unit,
    onDismissConsent: () -> Unit,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    if (ui.askingConsent) {
        AlertDialog(
            onDismissRequest = onDismissConsent,
            title = { Text(stringResource(R.string.qa_consent_title)) },
            text = { Text(stringResource(R.string.qa_consent_text)) },
            confirmButton = { TextButton(onClick = onConfirmConsent) { Text(stringResource(R.string.qa_consent_confirm)) } },
            dismissButton = { TextButton(onClick = onDismissConsent) { Text(stringResource(R.string.qa_consent_cancel)) } },
        )
    }
    var draft by rememberSaveable(ui.prefs.comments) { mutableStateOf(pl.hejtownik.core.automation.AutomationComments.toText(ui.prefs.comments)) }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.l),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        Text(stringResource(R.string.qa_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        val lockedUntil = ui.lockedUntil
        val stop = ui.lastStop
        HejtoSwitchRow(
            label = stringResource(R.string.qa_master),
            checked = ui.on,
            onCheckedChange = onEnabled,
            enabled = lockedUntil == null,
            supportingText = when {
                lockedUntil != null && stop != null -> stringResource(R.string.qa_master_locked, clock(lockedUntil, zone), stringResource(stop.reason.phraseRes()))
                ui.on -> stringResource(R.string.qa_master_hint_on)
                else -> stringResource(R.string.qa_master_hint_off)
            },
            icon = HejtoIcons.Flame,
        )
        if (ui.on) {
            OutlinedButton(onClick = onStop, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.qa_stop)) }
        }

        Heading(stringResource(R.string.qa_kinds_heading))
        HejtoSwitchRow(label = stringResource(R.string.qa_kind_piorun), checked = ui.prefs.piorun, onCheckedChange = onPiorun, supportingText = stringResource(R.string.qa_kind_piorun_hint))
        HejtoSwitchRow(label = stringResource(R.string.qa_kind_start), checked = ui.prefs.start, onCheckedChange = onStart, supportingText = stringResource(R.string.qa_kind_start_hint))
        HejtoSwitchRow(label = stringResource(R.string.qa_kind_comment), checked = ui.prefs.comment, onCheckedChange = onComment, supportingText = stringResource(R.string.qa_kind_comment_hint))

        Heading(stringResource(R.string.qa_comments_heading))
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text(stringResource(R.string.qa_comments_field)) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.qa_comments_hint, QuestAutomationLimits.MAX_COMMENTS, QuestAutomationLimits.MAX_COMMENT_LENGTH),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Button(onClick = { onSaveComments(draft) }, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.qa_comments_save)) }
            Text(stringResource(R.string.qa_comments_saved, ui.prefs.comments.size), style = MaterialTheme.typography.bodyMedium)
        }

        Heading(stringResource(R.string.qa_counters_heading))
        Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(stringResource(R.string.qa_counter_hour, ui.counters.lastHour, QuestAutomationLimits.MAX_PER_HOUR), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.qa_counter_day, ui.counters.lastDay, QuestAutomationLimits.MAX_PER_DAY), style = MaterialTheme.typography.bodyLarge)
        }
        Text(
            text = if (stop != null) stringResource(R.string.qa_last_stop, stringResource(stop.reason.phraseRes())) else stringResource(R.string.qa_no_stop),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Heading(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() }.padding(top = HejtoSpacing.s))
}

private val clockFormat = DateTimeFormatter.ofPattern("d.MM, HH:mm")

private fun clock(at: Instant, zone: ZoneId): String =
    clockFormat.format(java.time.Instant.ofEpochMilli(at.toEpochMilliseconds()).atZone(zone))

@Composable
fun QuestAutomationBannerHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {

    val koin = remember { GlobalContext.getOrNull() }
    if (koin == null) {
        content()
        return
    }
    val prefs = remember { koin.get<AutomationPrefsStore>() }
    val controller = remember { koin.get<QuestAutomationController>() }
    val elite = remember { koin.get<kotlinx.coroutines.flow.StateFlow<Boolean>>(org.koin.core.qualifier.named("questAutomationEliteUnlocked")) }
    val p by prefs.state.collectAsStateWithLifecycle()
    val unlocked by elite.collectAsStateWithLifecycle()
    val on = p.settings(unlocked).enabled
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxSize()) {
        QuestAutomationBanner(visible = on, onStop = { scope.launch { controller.stopNow() } })
        Box(
            Modifier.weight(1f).fillMaxWidth().then(if (on) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
            propagateMinConstraints = true,
        ) { content() }
    }
}

@Composable
fun QuestAutomationBanner(visible: Boolean, onStop: () -> Unit, modifier: Modifier = Modifier) {
    if (!visible) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Row(
            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.xs),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.qa_banner),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            val description = stringResource(R.string.qa_stop_description)
            TextButton(onClick = onStop, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = description }) { Text(stringResource(R.string.qa_stop)) }
        }
    }
}
