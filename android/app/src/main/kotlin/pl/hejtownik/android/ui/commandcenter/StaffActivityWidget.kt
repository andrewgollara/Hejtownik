package pl.hejtownik.android.ui.commandcenter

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.StaffAccess
import pl.hejtownik.android.commandcenter.TileMode
import pl.hejtownik.android.commandcenter.TileView
import pl.hejtownik.android.commandcenter.widgetView
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.hot.ModeratorCount
import pl.hejtownik.core.livewatch.hot.StaffAction
import pl.hejtownik.core.livewatch.hot.StaffActivity
import pl.hejtownik.core.livewatch.hot.StaffActivityView
import pl.hejtownik.core.livewatch.hot.StaffSummary
import pl.hejtownik.core.livewatch.source.LiveDecision
import pl.hejtownik.core.livewatch.source.StreamState
import pl.hejtownik.designsystem.component.HejtoSparkline
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.time.Instant

private const val STALE_ALPHA = 0.6f

@Composable
internal fun StaffActivityWidget(
    decisions: StreamState<LiveDecision>,
    access: StaffAccess,
    source: SourceStatus?,
    phase: LivePhase,
    now: Instant,
    links: CommandCenterLinks,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val answered = decisions.updatedAt != null
    val view = source?.let { widgetView(answered, it, now, phase) } ?: TileView(if (answered) TileMode.Normal else TileMode.Loading, null, null)
    if (view.mode == TileMode.Hidden) return
    val staff = remember(decisions.revision, decisions.updatedAt, access, now.epochSeconds / VIEW_EVERY_SECONDS) {
        StaffActivity.view(decisions.items, now, access.level, access.breakdownOptIn)
    }
    StaffActivityCard(staff = staff, access = access, view = view, links = links, onRetry = onRetry, modifier = modifier)
}

private const val VIEW_EVERY_SECONDS = 15L

@Composable
internal fun StaffActivityCard(
    staff: StaffActivityView,
    access: StaffAccess,
    view: TileView,
    links: CommandCenterLinks,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.command_center_staff_title)
    val summary = staff.summary
    WidgetCard(modifier) {

        Column(Modifier.fillMaxWidth()) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                stringResource(R.string.command_center_staff_subtitle),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = links.openAllReports, modifier = Modifier.align(Alignment.End).heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_staff_open)) }
        }
        when (view.mode) {
            TileMode.Loading -> WidgetSkeleton(rows = 2, description = stringResource(R.string.command_center_staff_loading))
            TileMode.Error -> WidgetError(title, view, onRetry)
            TileMode.Hidden -> Unit
            TileMode.Normal, TileMode.Stale -> {
                val stale = view.mode == TileMode.Stale
                if (summary.count == 0 && !summary.atLeast) {
                    Text(
                        stringResource(R.string.command_center_staff_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = HejtoSpacing.s),
                    )
                } else {
                    Column(Modifier.alpha(if (stale) STALE_ALPHA else 1f), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                        Summary(summary)
                        val breakdown = staff.breakdown?.takeIf { access.breakdownAllowed }
                        if (breakdown != null) Breakdown(breakdown)
                    }
                }
                if (stale) StaleNote(view.age)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Summary(summary: StaffSummary) {
    val hero = if (summary.atLeast) stringResource(R.string.command_center_staff_floor, summary.count) else summary.count.toString()
    val wait = summary.medianWait?.let { stringResource(R.string.command_center_staff_wait, ageShort(it)) } ?: stringResource(R.string.command_center_staff_wait_none)
    val waitSpoken = summary.medianWait?.let { stringResource(R.string.command_center_staff_wait, spokenAge(it)) } ?: wait
    val split = stringResource(R.string.command_center_staff_split, summary.resolved, summary.rejected)
    val actionTexts = summary.actions.map { (action, count) -> stringResource(action.labelRes(), count) }
    val sentence = listOf(
        if (summary.atLeast) stringResource(R.string.command_center_staff_sentence_floor, summary.count) else stringResource(R.string.command_center_staff_sentence_count, summary.count),
        split,
        waitSpoken,
        if (actionTexts.isEmpty()) stringResource(R.string.command_center_staff_sentence_no_actions) else stringResource(R.string.command_center_staff_sentence_actions, actionTexts.joinToString(", ")),
    ).joinToString(". ", postfix = ".")
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = sentence }, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs), itemVerticalAlignment = Alignment.Bottom) {
            Text(hero, style = MaterialTheme.typography.headlineLarge, maxLines = 1)
            Text(
                stringResource(R.string.command_center_staff_hero_caption),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = HejtoSpacing.xs),
            )
        }
        if (summary.atLeast) HotNote(stringResource(R.string.command_center_staff_floor_note))
        HejtoSparkline(summary.series, Modifier.fillMaxWidth(), height = ChartHeightStaff)
        Text(split, style = MaterialTheme.typography.bodyMedium)
        Text(wait, style = MaterialTheme.typography.bodyMedium)
        if (actionTexts.isNotEmpty()) {
            Text(stringResource(R.string.command_center_staff_actions_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                actionTexts.forEach { LabelChip(it) }
            }
        }
    }
}

@Composable
private fun Breakdown(rows: List<ModeratorCount>) {
    HorizontalDivider()
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Text(stringResource(R.string.command_center_staff_breakdown_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        HotNote(stringResource(R.string.command_center_staff_breakdown_note))
        rows.forEach { row ->
            val text = stringResource(R.string.command_center_staff_breakdown_row, isolated(row.name), row.count)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clearAndSetSemantics { contentDescription = text })
        }
    }
}

private val ChartHeightStaff = 56.dp

private fun StaffAction.labelRes(): Int = when (this) {
    StaffAction.Delete -> R.string.command_center_staff_action_delete
    StaffAction.Ban -> R.string.command_center_staff_action_ban
    StaffAction.Warn -> R.string.command_center_staff_action_warn
    StaffAction.Note -> R.string.command_center_staff_action_note
    StaffAction.Other -> R.string.command_center_staff_action_other
}
