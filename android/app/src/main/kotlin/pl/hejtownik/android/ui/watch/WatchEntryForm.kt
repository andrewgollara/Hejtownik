package pl.hejtownik.android.ui.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.watch.DraftCheck
import pl.hejtownik.android.watch.EntryDraft
import pl.hejtownik.android.watch.TesterResult
import pl.hejtownik.android.watch.WatchScreen
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Obfuscation
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchLimits
import pl.hejtownik.core.watch.WatchScope
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class WatchEntryActions(
    val onEdit: ((EntryDraft) -> EntryDraft) -> Unit = {},
    val onSample: (String) -> Unit = {},
    val onSampleKind: (ContentKind) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onSnooze: (Duration?) -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchEntryForm(
    page: WatchScreen.Entry,
    check: DraftCheck,
    sampleResult: TesterResult?,
    now: Instant,
    actions: WatchEntryActions,
    modifier: Modifier = Modifier,
) {
    val draft = page.draft
    var text by remember(page.session) { mutableStateOf(draft.text) }
    var exceptions by remember(page.session) { mutableStateOf(draft.exceptions) }
    var note by remember(page.session) { mutableStateOf(draft.note) }
    var sample by remember(page.session) { mutableStateOf(page.sample) }
    val domain = draft.kind == EntryKind.Domain
    val showProblem = text.isNotEmpty() || page.saveTried
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
    ) {
        val problem = check.problem?.takeIf { showProblem }
        val error = when {
            problem != null -> stringResource(problem.textRes())
            check.duplicate -> stringResource(R.string.watch_problem_duplicate)
            check.full -> stringResource(R.string.watch_problem_full, WatchLimits.MAX_ENTRIES)
            else -> null
        }
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it.take(WatchLimits.MAX_TEXT + 1)
                actions.onEdit { draft -> draft.withText(text) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.watch_field_text)) },
            isError = error != null,
            supportingText = { Text(error ?: stringResource(R.string.watch_field_text_hint, text.length, WatchLimits.MAX_TEXT)) },
            singleLine = true,
            keyboardOptions = WordFieldKeyboard,
        )

        FormSection(stringResource(R.string.watch_field_kind)) {
            HejtoSegmentedControl(
                options = EntryKind.entries.map { stringResource(it.labelRes()) },
                selectedIndex = draft.kind.ordinal,
                onSelect = { actions.onEdit { d -> d.withKind(EntryKind.entries[it]) } },
                groupLabel = stringResource(R.string.watch_field_kind),
            )
        }
        FormSection(stringResource(R.string.watch_field_intent)) {
            HejtoSegmentedControl(
                options = WatchIntent.entries.map { stringResource(it.labelRes()) },
                selectedIndex = draft.intent.ordinal,
                onSelect = { actions.onEdit { d -> d.copy(intent = WatchIntent.entries[it]) } },
                groupLabel = stringResource(R.string.watch_field_intent),
            )
            Text(stringResource(draft.intent.hintRes()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FormSection(stringResource(R.string.watch_field_severity)) {
            HejtoSegmentedControl(
                options = WatchSeverity.entries.map { stringResource(it.labelRes()) },
                selectedIndex = draft.severity.ordinal,
                onSelect = { actions.onEdit { d -> d.copy(severity = WatchSeverity.entries[it]) } },
                groupLabel = stringResource(R.string.watch_field_severity),
            )
            Text(stringResource(R.string.watch_severity_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FormSection(stringResource(R.string.watch_field_scope)) {
            HejtoSegmentedControl(
                options = WatchScope.entries.map { stringResource(it.labelRes()) },
                selectedIndex = draft.scope.ordinal,
                onSelect = { actions.onEdit { d -> d.copy(scope = WatchScope.entries[it]) } },
                groupLabel = stringResource(R.string.watch_field_scope),
            )
        }
        if (!domain) {
            FormSection(stringResource(R.string.watch_field_match)) {
                HejtoSegmentedControl(
                    options = MatchMode.entries.map { stringResource(it.labelRes()) },
                    selectedIndex = draft.match.ordinal,
                    onSelect = { actions.onEdit { d -> d.withMatch(MatchMode.entries[it]) } },
                    groupLabel = stringResource(R.string.watch_field_match),
                )
                Text(stringResource(draft.match.hintRes()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FormSection(stringResource(R.string.watch_field_obfuscation)) {
                HejtoSegmentedControl(
                    options = Obfuscation.entries.map { stringResource(it.labelRes()) },
                    selectedIndex = draft.obfuscation.ordinal,
                    onSelect = { actions.onEdit { d -> d.copy(obfuscation = Obfuscation.entries[it]) } },
                    groupLabel = stringResource(R.string.watch_field_obfuscation),
                )
                Text(stringResource(draft.obfuscation.hintRes()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            for (warning in check.warnings) WarningLine(stringResource(warning.textRes()))
        }
        OutlinedTextField(
            value = exceptions,
            onValueChange = {
                exceptions = it.take(EXCEPTIONS_FIELD_CHARS)
                actions.onEdit { d -> d.copy(exceptions = exceptions) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.watch_field_exceptions)) },
            supportingText = { Text(stringResource(R.string.watch_field_exceptions_hint)) },
            minLines = 2,
            keyboardOptions = WordFieldKeyboard,
        )
        OutlinedTextField(
            value = note,
            onValueChange = {
                note = it.take(WatchLimits.MAX_NOTE + 1)
                actions.onEdit { d -> d.copy(note = note) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.watch_field_note)) },
            supportingText = { Text(stringResource(R.string.watch_field_text_hint, note.length, WatchLimits.MAX_NOTE)) },
            minLines = 1,
            keyboardOptions = WordFieldKeyboard,
        )
        HejtoSwitchRow(
            label = stringResource(R.string.watch_field_enabled),
            checked = draft.enabled,
            onCheckedChange = { actions.onEdit { d -> d.copy(enabled = it) } },
            supportingText = stringResource(R.string.watch_field_enabled_hint),
        )
        SnoozeSection(draft.snoozeUntil, now, actions.onSnooze)

        FormSection(stringResource(R.string.watch_sample_title)) {
            OutlinedTextField(
                value = sample,
                onValueChange = {
                    sample = it.take(MAX_SAMPLE_FIELD)
                    actions.onSample(sample)
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.watch_sample_label)) },
                supportingText = { Text(stringResource(R.string.watch_sample_support)) },
                minLines = 2,
                keyboardOptions = WordFieldKeyboard,
            )
            HejtoSegmentedControl(
                options = listOf(stringResource(R.string.watch_sample_comment), stringResource(R.string.watch_sample_post)),
                selectedIndex = if (page.sampleKind == ContentKind.Comment) 0 else 1,
                onSelect = { actions.onSampleKind(if (it == 0) ContentKind.Comment else ContentKind.Post) },
                groupLabel = stringResource(R.string.watch_sample_kind),
            )
            when {
                sample.isBlank() -> Unit
                sampleResult == null -> Text(stringResource(R.string.watch_sample_invalid), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> ScanResult(sampleResult)
            }
        }

        Button(onClick = actions.onSave, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.watch_save)) }
        if (draft.id != null) {
            OutlinedButton(onClick = actions.onDelete, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.watch_delete)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SnoozeSection(until: Instant?, now: Instant, onSnooze: (Duration?) -> Unit) {
    FormSection(stringResource(R.string.watch_field_snooze)) {
        val active = until?.takeIf { it > now }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            FilterChip(selected = active == null, onClick = { onSnooze(null) }, label = { Text(stringResource(R.string.watch_snooze_none)) }, modifier = Modifier.heightIn(min = MinTouchTarget))
            FilterChip(selected = false, onClick = { onSnooze(1.hours) }, label = { Text(stringResource(R.string.watch_snooze_hour)) }, modifier = Modifier.heightIn(min = MinTouchTarget))
            FilterChip(selected = false, onClick = { onSnooze(24.hours) }, label = { Text(stringResource(R.string.watch_snooze_day)) }, modifier = Modifier.heightIn(min = MinTouchTarget))
            FilterChip(selected = false, onClick = { onSnooze(7.days) }, label = { Text(stringResource(R.string.watch_snooze_week)) }, modifier = Modifier.heightIn(min = MinTouchTarget))
        }
        if (active != null) Text(stringResource(R.string.watch_row_snoozed, formatUntil(active)), style = MaterialTheme.typography.bodyMedium)
    }
}

private const val EXCEPTIONS_FIELD_CHARS = 2000
private const val MAX_SAMPLE_FIELD = 1000
