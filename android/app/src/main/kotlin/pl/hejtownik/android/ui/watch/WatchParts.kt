package pl.hejtownik.android.ui.watch

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.watch.DraftWarning
import pl.hejtownik.android.watch.ImportRefusal
import pl.hejtownik.android.watch.TesterResult
import pl.hejtownik.android.watch.WatchFilter
import pl.hejtownik.android.watch.WatchNotice
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Obfuscation
import pl.hejtownik.core.watch.Snippet
import pl.hejtownik.core.watch.WatchEntryProblem
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchScope
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.designsystem.component.HejtoSeverity
import pl.hejtownik.designsystem.component.HejtoSeverityChip
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Instant

@StringRes
internal fun WatchIntent.labelRes(): Int = if (this == WatchIntent.Act) R.string.watch_intent_act else R.string.watch_intent_watch

@StringRes
internal fun WatchIntent.hintRes(): Int = if (this == WatchIntent.Act) R.string.watch_intent_act_hint else R.string.watch_intent_watch_hint

@StringRes
internal fun WatchSeverity.labelRes(): Int = when (this) {
    WatchSeverity.Info -> R.string.watch_severity_info
    WatchSeverity.Warn -> R.string.watch_severity_warn
    WatchSeverity.Alert -> R.string.watch_severity_alert
}

internal fun WatchSeverity.toChip(): HejtoSeverity = when (this) {
    WatchSeverity.Info -> HejtoSeverity.Info
    WatchSeverity.Warn -> HejtoSeverity.Warn
    WatchSeverity.Alert -> HejtoSeverity.Alert
}

@StringRes
internal fun WatchScope.labelRes(): Int = when (this) {
    WatchScope.Posts -> R.string.watch_scope_posts
    WatchScope.Comments -> R.string.watch_scope_comments
    WatchScope.Both -> R.string.watch_scope_both
}

@StringRes
internal fun EntryKind.labelRes(): Int = when (this) {
    EntryKind.Word -> R.string.watch_kind_word
    EntryKind.Phrase -> R.string.watch_kind_phrase
    EntryKind.Domain -> R.string.watch_kind_domain
}

@StringRes
internal fun MatchMode.labelRes(): Int = when (this) {
    MatchMode.Exact -> R.string.watch_match_exact
    MatchMode.Inflected -> R.string.watch_match_inflected
    MatchMode.Prefix -> R.string.watch_match_prefix
    MatchMode.Contains -> R.string.watch_match_contains
}

@StringRes
internal fun MatchMode.hintRes(): Int = when (this) {
    MatchMode.Exact -> R.string.watch_match_exact_hint
    MatchMode.Inflected -> R.string.watch_match_inflected_hint
    MatchMode.Prefix -> R.string.watch_match_prefix_hint
    MatchMode.Contains -> R.string.watch_match_contains_hint
}

@StringRes
internal fun Obfuscation.labelRes(): Int = when (this) {
    Obfuscation.Off -> R.string.watch_obfuscation_off
    Obfuscation.Standard -> R.string.watch_obfuscation_standard
    Obfuscation.Strict -> R.string.watch_obfuscation_strict
}

@StringRes
internal fun Obfuscation.hintRes(): Int = when (this) {
    Obfuscation.Off -> R.string.watch_obfuscation_off_hint
    Obfuscation.Standard -> R.string.watch_obfuscation_standard_hint
    Obfuscation.Strict -> R.string.watch_obfuscation_strict_hint
}

@StringRes
internal fun WatchFilter.labelRes(): Int = when (this) {
    WatchFilter.All -> R.string.watch_filter_all
    WatchFilter.Act -> R.string.watch_filter_act
    WatchFilter.Watch -> R.string.watch_filter_watch
}

@StringRes
internal fun WatchEntryProblem.textRes(): Int = when (this) {
    WatchEntryProblem.BadId -> R.string.watch_problem_other
    WatchEntryProblem.BadTextLength -> R.string.watch_problem_length
    WatchEntryProblem.NotOneWord -> R.string.watch_problem_not_one_word
    WatchEntryProblem.PhraseWordCount -> R.string.watch_problem_phrase_words
    WatchEntryProblem.ContainsTooShort -> R.string.watch_problem_contains_short
    WatchEntryProblem.BadDomain -> R.string.watch_problem_domain
    WatchEntryProblem.TooManyExceptions -> R.string.watch_problem_exceptions_many
    WatchEntryProblem.BadException -> R.string.watch_problem_exception
    WatchEntryProblem.NoteTooLong -> R.string.watch_problem_note
}

@StringRes
internal fun DraftWarning.textRes(): Int = when (this) {
    DraftWarning.ContainsMode -> R.string.watch_warn_contains
    DraftWarning.PrefixMode -> R.string.watch_warn_prefix
    DraftWarning.StrictObfuscation -> R.string.watch_warn_strict
}

@StringRes
internal fun ImportRefusal.textRes(): Int = when (this) {
    ImportRefusal.Empty -> R.string.watch_import_empty
    ImportRefusal.TooLarge -> R.string.watch_import_too_large
    ImportRefusal.NotJson -> R.string.watch_import_not_json
    ImportRefusal.WrongFormat -> R.string.watch_import_wrong_format
    ImportRefusal.UnsupportedVersion -> R.string.watch_import_version
    ImportRefusal.TooManyEntries -> R.string.watch_import_too_many
    ImportRefusal.Unreadable -> R.string.watch_import_unreadable
}

@Composable
internal fun WatchNotice.text(): String = when (kind) {
    WatchNotice.Kind.Saved -> stringResource(R.string.watch_notice_saved)
    WatchNotice.Kind.Deleted -> stringResource(R.string.watch_notice_deleted)
    WatchNotice.Kind.StarterAdded -> stringResource(R.string.watch_notice_starter, a, b)
    WatchNotice.Kind.Imported -> stringResource(R.string.watch_notice_imported, a, b, c)
    WatchNotice.Kind.Replaced -> stringResource(R.string.watch_notice_replaced, a, b)
    WatchNotice.Kind.Cleared -> stringResource(R.string.watch_notice_cleared)
    WatchNotice.Kind.NotKept -> stringResource(R.string.watch_not_kept)
    WatchNotice.Kind.Full -> stringResource(R.string.watch_notice_full)
    WatchNotice.Kind.IgnoreAdded -> stringResource(R.string.watch_notice_ignore_added)
    WatchNotice.Kind.IgnoreRemoved -> stringResource(R.string.watch_notice_ignore_removed)
    WatchNotice.Kind.ExportFailed -> stringResource(R.string.watch_notice_export_failed)
    WatchNotice.Kind.ExportTooLarge -> stringResource(R.string.watch_notice_export_too_large, a)
}

internal fun formatUntil(at: Instant, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale)
        .format(java.time.Instant.ofEpochMilli(at.toEpochMilliseconds()).atZone(zone))

@Composable
internal fun IntentChip(intent: WatchIntent, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val act = intent == WatchIntent.Act
    Surface(
        modifier = modifier,
        color = if (act) scheme.primaryContainer else scheme.secondaryContainer,
        contentColor = if (act) scheme.onPrimaryContainer else scheme.onSecondaryContainer,
        shape = RoundedCornerShape(percent = 50),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = HejtoSpacing.s, vertical = HejtoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
        ) {
            Icon(if (act) HejtoIcons.Bolt else HejtoIcons.Visibility, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(stringResource(intent.labelRes()), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
internal fun SeverityChip(severity: WatchSeverity, modifier: Modifier = Modifier) = HejtoSeverityChip(severity.toChip(), modifier)

internal fun highlighted(snippet: Snippet, tint: androidx.compose.ui.graphics.Color) = buildAnnotatedString {
    val text = snippet.text
    var cursor = 0
    for (range in snippet.highlights.sortedBy { it.first }) {
        val from = range.first.coerceIn(0, text.length)
        val to = (range.last + 1).coerceIn(from, text.length)
        if (from < cursor) continue
        append(text.substring(cursor, from))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline, background = tint)) { append(text.substring(from, to)) }
        cursor = to
    }
    append(text.substring(cursor))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScanResult(result: TesterResult?, modifier: Modifier = Modifier, noHitText: String = stringResource(R.string.watch_sample_no_hit)) {
    Column(modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        if (result == null) return@Column
        if (result.hits.isEmpty()) {
            Text(noHitText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Text(stringResource(R.string.watch_sample_hits, result.hits.size), style = MaterialTheme.typography.titleSmall)
        for (hit in result.hits) {
            Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).padding(vertical = HejtoSpacing.xs)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                    IntentChip(hit.intent)
                    SeverityChip(hit.severity)
                }
                Text(stringResource(R.string.watch_sample_hit_line, hit.entryText, hit.matched), style = MaterialTheme.typography.bodyMedium)
            }
        }
        val snippet = result.snippet
        if (snippet != null) {
            Text(highlighted(snippet, MaterialTheme.colorScheme.tertiaryContainer), style = MaterialTheme.typography.bodyMedium)
        }
        if (result.clipped) {
            Text(stringResource(R.string.watch_sample_clipped), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun FormSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

internal val WordFieldKeyboard = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Text,
)
