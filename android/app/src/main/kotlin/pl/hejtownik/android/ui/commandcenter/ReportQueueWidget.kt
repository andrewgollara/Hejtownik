package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.NeedsYou
import pl.hejtownik.android.commandcenter.handledKeyOfReport
import pl.hejtownik.android.commandcenter.BotStance
import pl.hejtownik.android.commandcenter.BotSuggestion
import pl.hejtownik.android.commandcenter.ReportQueueModel
import pl.hejtownik.android.commandcenter.ReportQueueRow
import pl.hejtownik.android.commandcenter.TileMode
import pl.hejtownik.android.commandcenter.TileView
import pl.hejtownik.android.commandcenter.widgetView
import pl.hejtownik.android.ui.moderation.reasonLabelRes
import pl.hejtownik.android.ui.moderation.reportCountText
import pl.hejtownik.android.ui.moderation.typeLabelRes
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.source.ReportsState
import pl.hejtownik.designsystem.component.HejtoAgeBadge
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.time.Duration
import kotlin.time.Instant

private const val STALE_ALPHA = 0.6f
private const val HANDLED_ALPHA = 0.6f

@Composable
internal fun ReportQueueWidget(
    reports: ReportsState,
    source: SourceStatus?,
    phase: LivePhase,
    now: Instant,
    links: CommandCenterLinks,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val answered = reports.updatedAt != null
    val view = source?.let { widgetView(answered, it, now, phase) } ?: TileView(if (answered) TileMode.Normal else TileMode.Loading, null, null)
    if (view.mode == TileMode.Hidden) return
    val queue = ReportQueueModel.build(reports)
    val title = stringResource(R.string.command_center_queue_title)
    WidgetCard(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                val total = queue.total
                if (total != null && view.mode != TileMode.Error) {
                    Text(
                        polishPluralString(total, R.string.command_center_queue_total_one, R.string.command_center_queue_total_few, R.string.command_center_queue_total_many),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val allDescription = stringResource(R.string.command_center_queue_all_description)
            TextButton(onClick = links.openAllReports, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = allDescription }) {
                Text(stringResource(R.string.command_center_queue_all))
            }
        }
        when (view.mode) {
            TileMode.Loading -> WidgetSkeleton(rows = 3, description = stringResource(R.string.command_center_queue_loading))
            TileMode.Error -> WidgetError(title, view, onRetry)
            TileMode.Hidden -> Unit
            TileMode.Normal, TileMode.Stale -> {
                val stale = view.mode == TileMode.Stale
                if (queue.rows.isEmpty()) {
                    Text(
                        stringResource(R.string.command_center_pending_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = HejtoSpacing.s),
                    )
                } else {
                    Column(Modifier.alpha(if (stale) STALE_ALPHA else 1f)) {
                        queue.rows.forEachIndexed { index, row ->
                            if (index > 0) HorizontalDivider()
                            ReportQueueRowView(row, now, onOpen = { links.openReportGroup(row.type.orEmpty(), row.identifier.orEmpty()) })
                        }
                    }
                    if (queue.moreGroups > 0) {
                        Text(
                            stringResource(R.string.command_center_queue_more, queue.moreGroups),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (stale) StaleNote(view.age)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportQueueRowView(row: ReportQueueRow, now: Instant, onOpen: () -> Unit) {
    val kind = stringResource(typeLabelRes(row.type))
    val count = reportCountText(row.reportCount)
    val reasons = row.reasons.map { (reason, n) -> stringResource(R.string.reports_reason_count, stringResource(reasonLabelRes(reason)), n.toString()) }
    val bot = row.bot?.let { botText(it) }
    val age = row.oldestAt?.let { (now - it).coerceAtLeast(Duration.ZERO) }
    val handled = LocalPanelMarks.current.isHandled(handledKeyOfReport(row.type, row.identifier))
    val sentence = buildString {
        append(
            if (age != null) stringResource(R.string.command_center_queue_row_sentence, kind, count, reasons.joinToString(", "), spokenAge(age))
            else stringResource(R.string.command_center_queue_row_sentence_unknown_age, kind, count, reasons.joinToString(", ")),
        )
        if (bot != null) append(" ").append(stringResource(R.string.command_center_queue_row_bot_note, bot))
        if (row.automoderator) append(" ").append(stringResource(R.string.command_center_queue_row_automoderator))
        if (handled) append(" ").append(stringResource(R.string.command_center_handled_spoken))
    }
    Column(
        Modifier.fillMaxWidth().alpha(if (handled) HANDLED_ALPHA else 1f)
            .clickable(onClickLabel = stringResource(R.string.command_center_queue_row_open), role = Role.Button, onClick = onOpen)
            .heightIn(min = MinTouchTarget)
            .clearAndSetSemantics { contentDescription = sentence }
            .padding(vertical = HejtoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Text(stringResource(R.string.command_center_queue_row_kind_count, kind, count), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (age != null) HejtoAgeBadge(age.inWholeMilliseconds, calm = NeedsYou.report(row.key) !in LocalNeedsYou.current)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            if (handled) LabelChip(stringResource(R.string.command_center_handled))
            reasons.forEach { LabelChip(it) }
            if (row.automoderator) LabelChip(stringResource(R.string.moderation_automoderator), ChipTone.Notice)
        }
        if (bot != null) {
            Text(
                bot,
                style = MaterialTheme.typography.labelMedium,
                color = if (row.bot?.stance == BotStance.Disagrees) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun botText(bot: BotSuggestion): String {
    val percent = bot.confidencePercent
    return when (bot.stance) {
        BotStance.Agrees -> if (percent != null) stringResource(R.string.command_center_queue_bot_agrees_conf, percent) else stringResource(R.string.command_center_queue_bot_agrees)
        BotStance.Disagrees -> if (percent != null) stringResource(R.string.command_center_queue_bot_disagrees_conf, percent) else stringResource(R.string.command_center_queue_bot_disagrees)
        BotStance.Split -> stringResource(R.string.command_center_queue_bot_split)
    }
}
