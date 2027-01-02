package pl.hejtownik.android.ui.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import pl.hejtownik.android.R
import pl.hejtownik.android.watch.ImportOutcome
import pl.hejtownik.android.watch.IgnoredRow
import pl.hejtownik.android.watch.MAX_SAMPLE_CHARS
import pl.hejtownik.android.watch.StarterPreview
import pl.hejtownik.android.watch.TesterResult
import pl.hejtownik.android.watch.WatchNotice
import pl.hejtownik.android.watch.WatchScreen
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.WatchLimits
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

@Composable
internal fun WatchTesterContent(
    page: WatchScreen.Tester,
    result: TesterResult?,
    listEmpty: Boolean,
    onText: (String) -> Unit,
    onKind: (ContentKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember(page.session) { mutableStateOf(page.text) }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
    ) {
        Text(stringResource(R.string.watch_tester_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it.take(MAX_SAMPLE_CHARS)
                onText(text)
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.watch_sample_label)) },
            supportingText = { Text(stringResource(R.string.watch_sample_support)) },
            minLines = 4,
            keyboardOptions = WordFieldKeyboard,
        )
        HejtoSegmentedControl(
            options = listOf(stringResource(R.string.watch_sample_comment), stringResource(R.string.watch_sample_post)),
            selectedIndex = if (page.kind == ContentKind.Comment) 0 else 1,
            onSelect = { onKind(if (it == 0) ContentKind.Comment else ContentKind.Post) },
            groupLabel = stringResource(R.string.watch_sample_kind),
        )
        when {
            listEmpty -> Text(stringResource(R.string.watch_tester_empty_list), style = MaterialTheme.typography.bodyMedium)
            text.isBlank() -> Unit
            else -> ScanResult(result, noHitText = stringResource(R.string.watch_tester_no_hit))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchIgnoredContent(
    authors: List<IgnoredRow>,
    posts: List<IgnoredRow>,
    notice: WatchNotice?,
    onIgnoreAuthor: (String, Duration?) -> Boolean,
    onRemoveAuthor: (String) -> Unit,
    onRemovePost: (String) -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var name by remember { mutableStateOf("") }
    var badName by remember { mutableStateOf(false) }
    var length by remember { mutableStateOf<Duration?>(7.days) }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
    ) {
        Text(
            stringResource(R.string.watch_ignored_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin),
        )
        notice?.let { NoticeLine(it, onDismissNotice) }
        FormSection(stringResource(R.string.watch_ignored_add_title), Modifier.padding(horizontal = HejtoSpacing.screenMargin)) {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(WatchLimits.MAX_ID + 1)
                    badName = false
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.watch_ignored_name)) },
                isError = badName,
                supportingText = { if (badName) Text(stringResource(R.string.watch_ignored_bad_name)) },
                singleLine = true,
                keyboardOptions = WordFieldKeyboard,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                val choices = listOf<Pair<Duration?, Int>>(
                    24.hours to R.string.watch_snooze_day,
                    7.days to R.string.watch_snooze_week,
                    null to R.string.watch_ignored_forever,
                )
                for ((value, label) in choices) {
                    FilterChip(selected = length == value, onClick = { length = value }, label = { Text(stringResource(label)) }, modifier = Modifier.heightIn(min = MinTouchTarget))
                }
            }
            Button(
                onClick = {
                    if (onIgnoreAuthor(name, length)) name = "" else badName = true
                },
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(stringResource(R.string.watch_ignored_add)) }
        }
        IgnoredSection(stringResource(R.string.watch_ignored_authors), authors, onRemoveAuthor)
        IgnoredSection(stringResource(R.string.watch_ignored_posts), posts, onRemovePost)
    }
}

@Composable
private fun IgnoredSection(title: String, rows: List<IgnoredRow>, onRemove: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.xs))
        if (rows.isEmpty()) {
            Text(
                stringResource(R.string.watch_ignored_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.xs),
            )
        }
        for (row in rows) {
            val until = row.until
            val ends = if (until == null) stringResource(R.string.watch_ignored_forever_ends) else stringResource(R.string.watch_ignored_until, formatUntil(until))
            val removeName = stringResource(R.string.watch_ignored_remove_for, row.name)
            Row(Modifier.fillMaxWidth().padding(start = HejtoSpacing.screenMargin), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = HejtoSpacing.xs)) {
                    Text(row.name, style = MaterialTheme.typography.titleMedium)
                    Text(ends, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { onRemove(row.name) }, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = removeName }) {
                    Text(stringResource(R.string.watch_ignored_remove))
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = HejtoSpacing.screenMargin))
        }
    }
}

@Composable
internal fun WatchStarterContent(preview: StarterPreview, onConfirm: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        Text(stringResource(R.string.watch_starter_intro), style = MaterialTheme.typography.bodyMedium)
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            Text(stringResource(R.string.watch_starter_counts, preview.act, preview.watch), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.watch_starter_effect, preview.added, preview.duplicates), style = MaterialTheme.typography.bodyMedium)
            if (preview.overLimit > 0) WarningLine(stringResource(R.string.watch_preview_over_limit, preview.overLimit))
        }
        Button(onClick = onConfirm, enabled = preview.added > 0, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.watch_starter_add))
        }
        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.watch_cancel)) }
        Text(stringResource(R.string.watch_starter_words), style = MaterialTheme.typography.titleSmall)
        for (entry in preview.entries) {
            Row(Modifier.fillMaxWidth().padding(vertical = HejtoSpacing.xs), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text(entry.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                IntentChip(entry.intent)
            }
        }
    }
}

@Composable
internal fun WatchImportContent(
    page: WatchScreen.Import,
    outcome: ImportOutcome?,
    onText: (String) -> Unit,
    onPickFile: () -> Unit,
    onAdd: () -> Unit,
    onReplace: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember(page.session, page.fromFile) { mutableStateOf(page.text.takeIf { !page.fromFile }.orEmpty()) }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        Text(stringResource(R.string.watch_import_intro), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = onPickFile, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.watch_import_pick)) }
        if (page.fromFile && page.fileRefusal == null) {
            Text(stringResource(R.string.watch_import_from_file), style = MaterialTheme.typography.bodyMedium)
        } else {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it.take(WatchLimits.MAX_IMPORT_BYTES + 1)
                    onText(text)
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.watch_import_pasted)) },
                minLines = 4,
                keyboardOptions = WordFieldKeyboard,
                maxLines = 8,
            )
        }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            when (outcome) {
                null -> Unit
                is ImportOutcome.Refused -> WarningLine(stringResource(outcome.reason.textRes()))
                is ImportOutcome.Ready -> {
                    val p = outcome.preview
                    Text(stringResource(R.string.watch_import_found, p.entries.size), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.watch_starter_effect, p.added, p.duplicates), style = MaterialTheme.typography.bodyMedium)
                    if (p.skipped > 0) Text(stringResource(R.string.watch_import_skipped, p.skipped), style = MaterialTheme.typography.bodyMedium)
                    if (p.overLimit > 0) WarningLine(stringResource(R.string.watch_preview_over_limit, p.overLimit))
                }
            }
        }
        val ready = outcome as? ImportOutcome.Ready
        if (ready != null) {
            Button(onClick = onAdd, enabled = ready.preview.added > 0, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.watch_import_add))
            }
            OutlinedButton(onClick = onReplace, enabled = ready.preview.entries.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.watch_import_replace))
            }
        }
    }
}
