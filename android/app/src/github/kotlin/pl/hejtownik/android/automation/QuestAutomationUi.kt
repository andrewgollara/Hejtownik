package pl.hejtownik.android.automation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.core.context.GlobalContext
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.core.automation.AutomationKind
import pl.hejtownik.core.automation.AutomationStatus
import pl.hejtownik.core.automation.DryRunEntry
import pl.hejtownik.core.automation.NoteCode
import pl.hejtownik.core.automation.QuestAutomationLimits
import pl.hejtownik.core.automation.QuestTask
import pl.hejtownik.core.automation.StatusLine
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoSettingsChevron
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.koin.core.qualifier.named
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Clock
import kotlin.time.Duration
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
            onDryRun = viewModel::setDryRun,
            onQuiet = viewModel::setQuiet,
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
    onDryRun: (Boolean) -> Unit,
    onQuiet: (Boolean) -> Unit,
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

        Heading(stringResource(R.string.qa_care_heading))
        HejtoSwitchRow(label = stringResource(R.string.qa_dry_run), checked = ui.prefs.dryRun, onCheckedChange = onDryRun, supportingText = stringResource(R.string.qa_dry_run_hint))
        HejtoSwitchRow(label = stringResource(R.string.qa_quiet), checked = ui.prefs.quiet, onCheckedChange = onQuiet, supportingText = stringResource(R.string.qa_quiet_hint))
        if (ui.dryLog.isNotEmpty()) {
            Heading(stringResource(R.string.qa_dry_heading))
            for (entry in ui.dryLog.takeLast(QuestAutomationLimits.DRY_RUN_LIMIT)) {
                Text(dryText(entry), style = MaterialTheme.typography.bodyMedium)
            }
        }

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
private fun dryText(entry: DryRunEntry): String = when (entry.kind) {
    AutomationKind.CommentLike -> stringResource(R.string.qa_dry_comment_like, entry.snippet, entry.author.orEmpty(), entry.postSlug)
    AutomationKind.Comment -> stringResource(R.string.qa_dry_comment, entry.postSlug)
    else -> stringResource(R.string.qa_dry_post_like, entry.postSlug)
}

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

private fun time(at: Instant, zone: ZoneId): String = timeFormat.format(java.time.Instant.ofEpochMilli(at.toEpochMilliseconds()).atZone(zone))

private fun countdown(span: Duration): String {
    val seconds = span.inWholeSeconds.coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

@Composable
fun QuestAutomationStatusLine(onOpen: () -> Unit) {

    val koin = remember { GlobalContext.getOrNull() }
    val prefs = remember { koin?.getOrNull<AutomationPrefsStore>() } ?: return
    val states = remember { koin?.getOrNull<SharedPrefsAutomationStateStore>() } ?: return
    val unlocked = remember { koin?.getOrNull<StateFlow<Boolean>>(named(ELITE_UNLOCKED)) }
    val p by prefs.state.collectAsStateWithLifecycle()
    val state by states.state.collectAsStateWithLifecycle()
    val elite = unlocked?.collectAsStateWithLifecycle()?.value ?: true
    val now by produceState(Clock.System.now()) {
        while (true) {
            value = Clock.System.now()
            delay(1_000)
        }
    }
    if (!elite) return
    val line = AutomationStatus.line(state, enabled = p.enabled && p.consented, now = now) ?: return
    QuestAutomationStatusLineContent(line, onOpen)
}

@Composable
internal fun QuestAutomationStatusLineContent(line: StatusLine, onOpen: () -> Unit, zone: ZoneId = ZoneId.systemDefault()) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (line.stop != null) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (line.stop != null) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
    ) {
        Text(
            text = statusText(line, zone),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.s).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun statusText(line: StatusLine, zone: ZoneId): String {
    line.stop?.let { return stringResource(R.string.qa_status_stopped, stringResource(it.phraseRes())) }
    val until = line.until?.let { time(it, zone) }.orEmpty()
    val base = when (line.note ?: NoteCode.Starting) {
        NoteCode.Starting -> stringResource(R.string.qa_status_starting)
        NoteCode.Working -> when (line.task) {
            QuestTask.GivePioruny -> stringResource(R.string.qa_status_giving_posts)
            QuestTask.GivePiorunyToComments -> stringResource(R.string.qa_status_giving_comments)
            QuestTask.WriteComments -> stringResource(R.string.qa_status_writing)
            else -> stringResource(R.string.qa_status_working)
        }
        NoteCode.Probing -> stringResource(R.string.qa_status_probing)
        NoteCode.DryRun -> stringResource(R.string.qa_status_dry_run)
        NoteCode.DryRunDone -> stringResource(R.string.qa_status_dry_run_done)
        NoteCode.BlocksUnknown -> stringResource(R.string.qa_status_blocks_unknown)
        NoteCode.QuietHours -> stringResource(R.string.qa_status_quiet, until)
        NoteCode.HourlyCap -> stringResource(R.string.qa_status_hourly_cap, until)
        NoteCode.DailyCap -> stringResource(R.string.qa_status_daily_cap, until)
        NoteCode.ReadCap -> stringResource(R.string.qa_status_read_cap, until)
        NoteCode.Transient -> stringResource(R.string.qa_status_transient)
        NoteCode.RouteBlocked -> stringResource(R.string.qa_status_route)
        NoteCode.NeedsOthers -> stringResource(R.string.qa_status_needs_others)
        NoteCode.NotAutomated -> stringResource(R.string.qa_status_not_automated)
        NoteCode.KindOff -> stringResource(R.string.qa_status_kind_off)
        NoteCode.NoCandidates -> stringResource(R.string.qa_status_no_candidates)
        NoteCode.NoCommentText -> stringResource(R.string.qa_status_no_text)
        NoteCode.NoThreshold -> stringResource(R.string.qa_status_no_threshold)
        NoteCode.QuestComplete -> stringResource(R.string.qa_status_complete)
        NoteCode.NoQuest -> stringResource(R.string.qa_status_no_quest)
        NoteCode.StartPending -> stringResource(R.string.qa_status_start_pending)
    }
    val next = line.nextIn?.let { stringResource(R.string.qa_status_next, countdown(it)) }.orEmpty()
    return base + next
}
