package pl.hejtownik.android.ui.commandcenter

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import pl.hejtownik.android.R
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Snippet
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.designsystem.component.HejtoSeverity

internal fun WatchSeverity.toChip(): HejtoSeverity = when (this) {
    WatchSeverity.Info -> HejtoSeverity.Info
    WatchSeverity.Warn -> HejtoSeverity.Warn
    WatchSeverity.Alert -> HejtoSeverity.Alert
}

@Composable
internal fun severityWord(severity: WatchSeverity): String = stringResource(
    when (severity) {
        WatchSeverity.Info -> R.string.watch_severity_info
        WatchSeverity.Warn -> R.string.watch_severity_warn
        WatchSeverity.Alert -> R.string.watch_severity_alert
    },
)

@Composable
internal fun intentWord(intent: WatchIntent): String = stringResource(
    if (intent == WatchIntent.Act) R.string.command_center_watch_intent_act else R.string.command_center_watch_intent_watch,
)

@Composable
internal fun modeWord(mode: MatchMode): String = stringResource(
    when (mode) {
        MatchMode.Exact -> R.string.command_center_watch_mode_exact
        MatchMode.Inflected -> R.string.command_center_watch_mode_inflected
        MatchMode.Prefix -> R.string.command_center_watch_mode_prefix
        MatchMode.Contains -> R.string.command_center_watch_mode_contains
    },
)

internal fun highlighted(snippet: Snippet): AnnotatedString = buildAnnotatedString {
    append(snippet.text)
    val marked = SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
    for (range in snippet.highlights) {
        val from = range.first.coerceIn(0, snippet.text.length)
        val to = (range.last + 1).coerceIn(from, snippet.text.length)
        if (to > from) addStyle(marked, from, to)
    }
}

@Composable
internal fun SnippetText(snippet: Snippet, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    val text = remember(snippet) { highlighted(snippet) }
    Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

private const val SPOKEN_SNIPPET_MAX = 90

internal fun String.spokenSnippet(): String {
    if (length <= SPOKEN_SNIPPET_MAX) return this
    var cut = SPOKEN_SNIPPET_MAX
    if (Character.isHighSurrogate(this[cut - 1])) cut--
    return substring(0, cut).trimEnd() + "…"
}

private fun isBidiControl(c: Char) = c.code in 0x202A..0x202E || c.code in 0x2066..0x2069 || c.code == 0x200E || c.code == 0x200F || c.code == 0x061C

internal fun isolated(text: String): String = "\u2068" + text.filterNot { isBidiControl(it) } + "\u2069"
