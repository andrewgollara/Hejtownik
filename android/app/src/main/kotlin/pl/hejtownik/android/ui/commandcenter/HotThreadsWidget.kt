package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.NeedsYou
import pl.hejtownik.android.commandcenter.TileMode
import pl.hejtownik.android.commandcenter.TileView
import pl.hejtownik.android.commandcenter.widgetView
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.hot.Heat
import pl.hejtownik.core.livewatch.hot.HotThread
import pl.hejtownik.core.livewatch.hot.HotThreadRules
import pl.hejtownik.core.livewatch.hot.HotThreadsSnapshot
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.time.Instant

private const val STALE_ALPHA = 0.6f

@Composable
internal fun HotThreadsWidget(
    threads: HotThreadsSnapshot,
    source: SourceStatus?,
    answered: Boolean,
    phase: LivePhase,
    now: Instant,
    links: CommandCenterLinks,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = source?.let { widgetView(answered, it, now, phase) } ?: TileView(if (answered) TileMode.Normal else TileMode.Loading, null, null)
    if (view.mode == TileMode.Hidden) return
    val title = stringResource(R.string.command_center_threads_title)
    WidgetCard(modifier) {
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                stringResource(R.string.command_center_threads_subtitle),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (view.mode) {
            TileMode.Loading -> WidgetSkeleton(rows = 2, description = stringResource(R.string.command_center_threads_loading))
            TileMode.Error -> WidgetError(title, view, onRetry)
            TileMode.Hidden -> Unit
            TileMode.Normal, TileMode.Stale -> {
                val stale = view.mode == TileMode.Stale
                if (threads.threads.isEmpty()) {
                    Text(
                        stringResource(R.string.command_center_threads_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = HejtoSpacing.s),
                    )
                } else {
                    Column(Modifier.alpha(if (stale) STALE_ALPHA else 1f)) {
                        threads.threads.forEachIndexed { index, thread ->
                            if (index > 0) HorizontalDivider()
                            HotThreadRow(thread, onOpen = { links.openPost(thread.slug) })
                        }
                    }
                    if (threads.atLeast) HotNote(stringResource(R.string.command_center_threads_floor))
                }
                HotNote(stringResource(R.string.command_center_threads_rule, HotThreadRules.MIN_COMMENTS, HotThreadRules.MIN_AUTHORS))
                if (stale) StaleNote(view.age)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HotThreadRow(thread: HotThread, onOpen: () -> Unit) {

    val title = isolated(thread.title ?: thread.slug).let { shown -> if (thread.title != null) shown else stringResource(R.string.command_center_threads_untitled, shown) }
    val comments = polishPluralString(thread.comments, R.string.command_center_threads_comments_one, R.string.command_center_threads_comments_few, R.string.command_center_threads_comments_many)
    val authors = polishPluralString(thread.authors, R.string.command_center_threads_authors_one, R.string.command_center_threads_authors_few, R.string.command_center_threads_authors_many)
    val heat = stringResource(thread.heat.labelRes())
    val accent = NeedsYou.thread(thread.slug) in LocalNeedsYou.current
    val showExplicit = thread.explicit > 0 && thread.explicitPercent >= HotThreadRules.EXPLICIT_NOTICE_PERCENT
    val sentence = buildString {
        append(stringResource(R.string.command_center_threads_row_sentence, title, heat, comments, authors))
        thread.previous?.let { append(" ").append(stringResource(R.string.command_center_threads_row_previous, it)) }
        if (showExplicit) append(" ").append(stringResource(R.string.command_center_threads_row_explicit, thread.explicitPercent))
        if (thread.reports > 0) append(" ").append(stringResource(R.string.command_center_threads_row_reports, thread.reports))
    }
    Column(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.command_center_threads_row_open), role = Role.Button, onClick = onOpen)
            .heightIn(min = MinTouchTarget)
            .clearAndSetSemantics { contentDescription = sentence }
            .padding(vertical = HejtoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            LabelChip(heat, thread.heat.chipTone(accent))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            HeatBar(thread.heat, accent)
            Text(stringResource(R.string.command_center_threads_counts, comments, authors), style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            thread.previous?.let { LabelChip(stringResource(R.string.command_center_threads_previous, it)) }
            if (showExplicit) LabelChip(stringResource(R.string.command_center_threads_explicit, thread.explicitPercent), ChipTone.Notice)
            if (thread.reports > 0) LabelChip(stringResource(R.string.command_center_threads_reports, thread.reports), if (accent) ChipTone.Bad else ChipTone.Neutral)
        }
    }
}

@Composable
private fun HeatBar(heat: Heat, accent: Boolean) {
    val filled = heat.ordinal + 1
    val on = if (heat == Heat.Burning && accent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
    val off = MaterialTheme.colorScheme.outlineVariant
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.clearAndSetSemantics { }) {
        repeat(3) { index ->
            Box(Modifier.width(14.dp).height(6.dp).clip(RoundedCornerShape(percent = 50)).background(if (index < filled) on else off))
        }
    }
}

private fun Heat.labelRes(): Int = when (this) {
    Heat.Warming -> R.string.command_center_threads_heat_warming
    Heat.Hot -> R.string.command_center_threads_heat_hot
    Heat.Burning -> R.string.command_center_threads_heat_burning
}

private fun Heat.chipTone(accent: Boolean): ChipTone = when (this) {
    Heat.Warming -> ChipTone.Neutral
    Heat.Hot -> ChipTone.Notice
    Heat.Burning -> if (accent) ChipTone.Bad else ChipTone.Notice
}

@Composable
internal fun HotNote(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}
