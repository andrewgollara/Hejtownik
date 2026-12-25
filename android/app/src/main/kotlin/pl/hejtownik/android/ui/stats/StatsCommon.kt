package pl.hejtownik.android.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.stats.PauseReason
import pl.hejtownik.android.stats.StatsProblem
import pl.hejtownik.core.stats.StatCell
import pl.hejtownik.core.stats.StatTrend
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val ClockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun statsClock(millis: Long, zone: ZoneId): String = ClockFormat.format(Instant.ofEpochMilli(millis).atZone(zone))

@Composable
internal fun RowScope.OpenSiteAction(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(MinTouchTarget)) {
        Icon(HejtoIcons.OpenInNew, contentDescription = stringResource(R.string.stats_open_site_description))
    }
}

@Composable
internal fun OpenSiteButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = MinTouchTarget)) {
        Icon(HejtoIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.stats_open_site), modifier = Modifier.padding(start = HejtoSpacing.s))
    }
}

@Composable
internal fun AddEntryButton(tag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.stats_add_entry_description, tag)
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = description },
    ) {
        Icon(HejtoIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.stats_add_entry), modifier = Modifier.padding(start = HejtoSpacing.xs))
    }
}

@Composable
internal fun FetchedFooter(fetchedAtMillis: Long, stale: Boolean, zone: ZoneId, modifier: Modifier = Modifier) {
    val clock = statsClock(fetchedAtMillis, zone)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Text(
            stringResource(R.string.stats_fetched_at, clock),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (stale) {
            Text(
                stringResource(R.string.stats_stale, clock),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
internal fun problemSummary(problem: StatsProblem, zone: ZoneId): String = stringResource(problemTitle(problem)) + ". " + problemBody(problem, zone)

private fun problemTitle(problem: StatsProblem): Int = when (problem) {
    StatsProblem.Offline -> R.string.stats_problem_offline_title
    StatsProblem.RouteDown -> R.string.stats_problem_route_title
    StatsProblem.FormatChanged -> R.string.stats_problem_format_title
    StatsProblem.NotFound -> R.string.stats_problem_notfound_title
    is StatsProblem.Paused -> when (problem.reason) {
        PauseReason.SiteAskedForBreak -> R.string.stats_problem_site_pause_title
        PauseReason.OtherCooldown -> R.string.stats_problem_other_pause_title
    }
    StatsProblem.Unexpected -> R.string.stats_problem_unexpected_title
}

@Composable
private fun problemBody(problem: StatsProblem, zone: ZoneId): String = when (problem) {
    StatsProblem.Offline -> stringResource(R.string.stats_problem_offline_body)
    StatsProblem.RouteDown -> stringResource(R.string.stats_problem_route_body)
    StatsProblem.FormatChanged -> stringResource(R.string.stats_problem_format_body)
    StatsProblem.NotFound -> stringResource(R.string.stats_problem_notfound_body)
    is StatsProblem.Paused -> {
        val why = stringResource(
            when (problem.reason) {
                PauseReason.SiteAskedForBreak -> R.string.stats_problem_site_pause_body
                PauseReason.OtherCooldown -> R.string.stats_problem_other_pause_body
            },
        )
        val until = problem.untilMillis
        why + " " + if (until != null) stringResource(R.string.stats_problem_until, statsClock(until, zone)) else stringResource(R.string.stats_problem_later)
    }
    StatsProblem.Unexpected -> stringResource(R.string.stats_problem_unexpected_body)
}

@Composable
internal fun StatsProblemPanel(
    problem: StatsProblem,
    zone: ZoneId,
    onRetry: () -> Unit,
    onOpenSite: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    HejtoState(
        kind = when (problem) {
            StatsProblem.Offline, StatsProblem.RouteDown -> HejtoStateKind.Offline
            is StatsProblem.Paused -> HejtoStateKind.Waiting
            StatsProblem.NotFound -> HejtoStateKind.Empty
            else -> HejtoStateKind.Waiting
        },
        title = stringResource(problemTitle(problem)),
        body = problemBody(problem, zone),
        modifier = modifier,
        action = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                if (problem != StatsProblem.NotFound) HejtoStateAction(text = stringResource(R.string.stats_retry), onClick = onRetry)
                if (problem == StatsProblem.FormatChanged && onOpenSite != null) OpenSiteButton(onClick = onOpenSite)
            }
        },
    )
}

@Composable
internal fun trendWords(cell: StatCell): String? {
    val word = when (cell.trend) {
        StatTrend.Up -> stringResource(R.string.stats_trend_up)
        StatTrend.Down -> stringResource(R.string.stats_trend_down)
        StatTrend.Flat -> stringResource(R.string.stats_trend_flat)
        StatTrend.Unknown -> return null
    }
    val previous = cell.previousText
    return if (previous.isNullOrBlank()) word else stringResource(R.string.stats_trend_with_previous, word, previous)
}

internal fun hashtag(tag: String): String = "#$tag"

internal fun mention(name: String): String = "@$name"

internal fun trendMark(trend: StatTrend): String? = when (trend) {
    StatTrend.Up -> "\u25B2"
    StatTrend.Down -> "\u25BC"
    StatTrend.Flat -> "\u25CF"
    StatTrend.Unknown -> null
}
