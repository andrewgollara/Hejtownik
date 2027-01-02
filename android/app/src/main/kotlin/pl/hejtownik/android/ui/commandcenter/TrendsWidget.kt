package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.NeedsYou
import pl.hejtownik.core.livewatch.TrendMetric
import pl.hejtownik.core.livewatch.TrendPeriod
import pl.hejtownik.core.livewatch.TrendSeries
import pl.hejtownik.core.livewatch.TrendsSnapshot
import pl.hejtownik.designsystem.component.HejtoDeltaBaseline
import pl.hejtownik.designsystem.component.HejtoDeltaChip
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.component.HejtoSparkline
import pl.hejtownik.designsystem.component.HejtoTone
import pl.hejtownik.designsystem.component.formatSparklineValue
import pl.hejtownik.designsystem.component.hejtoDeltaSpoken
import pl.hejtownik.designsystem.component.hejtoSparklineDescription
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.time.Instant

private val ChartHeight = 72.dp

@Composable
internal fun TrendsWidget(trends: TrendsSnapshot, now: Instant, modifier: Modifier = Modifier, zone: ZoneId = ZoneId.systemDefault()) {
    var period by rememberSaveable { mutableStateOf(TrendPeriod.Day) }
    TrendsCard(trends = trends, period = period, onPeriod = { period = it }, now = now, modifier = modifier, zone = zone)
}

@Composable
internal fun TrendsCard(
    trends: TrendsSnapshot,
    period: TrendPeriod,
    onPeriod: (TrendPeriod) -> Unit,
    now: Instant,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val periods = TrendPeriod.entries
    val labels = periods.map { stringResource(it.labelRes()) }
    val all = TrendMetric.entries.map { trends.of(period, it) }
    WidgetCard(modifier) {
        Text(stringResource(R.string.command_center_trends_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        HejtoSegmentedControl(
            options = labels,
            selectedIndex = periods.indexOf(period),
            onSelect = { onPeriod(periods[it]) },
            groupLabel = stringResource(R.string.command_center_trends_period_group),
            minHeight = MinTouchTarget,
        )
        Text(
            text = trends.since?.let { stringResource(R.string.command_center_trends_source_since, sinceText(it, now, zone)) }
                ?: stringResource(R.string.command_center_trends_source_none),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TrendMetric.entries.forEachIndexed { index, metric ->
            TrendBlock(metric = metric, period = period, series = all[index], since = trends.since, now = now, zone = zone)
        }
        if (all.any { it != null && it.enough && it.values.hasGap() }) Note(stringResource(R.string.command_center_trends_gaps))
        if (all.any { it?.delta != null }) Note(stringResource(R.string.command_center_trends_delta_note))
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TrendBlock(metric: TrendMetric, period: TrendPeriod, series: TrendSeries?, since: Instant?, now: Instant, zone: ZoneId) {
    val label = stringResource(metric.labelRes())
    val periodSpoken = stringResource(period.spokenRes())
    if (series == null || !series.enough) {
        val empty = since?.let { stringResource(R.string.command_center_trends_empty_since, sinceText(it, now, zone)) }
            ?: stringResource(R.string.command_center_trends_empty_none)
        Column(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$label, $periodSpoken. $empty" },
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HejtoSparkline(emptyList(), Modifier.fillMaxWidth(), height = ChartHeight)
            Text(empty, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val rate = metric.isRate
    val hero = trendNumber(if (rate) series.average else series.now, rate)
    val lastText = trendNumber(series.now, rate)
    val minText = trendNumber(series.min, rate)
    val maxText = trendNumber(series.max, rate)
    val heroCaption = stringResource(if (rate) R.string.command_center_trends_hero_average else R.string.command_center_trends_hero_now)
    val lastWord = stringResource(if (rate) R.string.command_center_trends_last_rate else R.string.command_center_trends_last_level)
    val range = stringResource(R.string.command_center_trends_range, minText, maxText, lastWord, lastText)
    val coverage = (series.coverage * 100).roundToInt().coerceAtLeast(if (series.coverage > 0f) 1 else 0)
    val coverageText = stringResource(R.string.command_center_trends_coverage, coverage)
    val baseline = period.baseline()
    val accent = NeedsYou.TREND_PENDING in LocalNeedsYou.current
    val tone = if (metric == TrendMetric.PendingReports) pendingTone(series.delta).let { if (it == HejtoTone.Bad && !accent) HejtoTone.Neutral else it } else HejtoTone.Neutral
    val plain = { value: Float? -> value?.let { formatSparklineValue(it) }.orEmpty() }
    val summary = summarySentence(label, periodSpoken, series, plain(series.average), plain(series.now), plain(series.min), plain(series.max), baseline, coverage)
    Column(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary },
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalAlignment = Alignment.Bottom) {
            Text(hero, style = MaterialTheme.typography.headlineLarge, maxLines = 1)
            Text(heroCaption, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = HejtoSpacing.xs))
        }
        HejtoDeltaChip(series.delta, baseline, tone = tone)
        HejtoSparkline(series.values, Modifier.fillMaxWidth(), tone = tone, height = ChartHeight)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(period.axisRes()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.command_center_trends_axis_now), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(range, style = MaterialTheme.typography.bodyMedium)
        Text(coverageText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun trendNumber(value: Float?, rate: Boolean): String = when {
    value == null -> ""
    rate -> stringResource(R.string.command_center_trends_per_hour, formatSparklineValue(value))
    else -> formatSparklineValue(value)
}

@Composable
private fun summarySentence(
    label: String,
    periodSpoken: String,
    series: TrendSeries,
    hero: String,
    now: String,
    min: String,
    max: String,
    baseline: HejtoDeltaBaseline,
    coverage: Int,
): String {
    val head = if (series.metric.isRate) {
        stringResource(R.string.command_center_trends_spoken_rate, label, periodSpoken, hero, now, min, max)
    } else {
        stringResource(R.string.command_center_trends_spoken_level, label, periodSpoken, now, min, max)
    }
    val change = hejtoDeltaSpoken(series.delta, baseline)
    val chart = hejtoSparklineDescription(series.values)
    val tail = stringResource(R.string.command_center_trends_spoken_coverage, coverage)
    return listOf(head, change, chart, tail).joinToString(". ")
}

private fun List<Float?>.hasGap(): Boolean {
    val first = indexOfFirst { it != null }
    val last = indexOfLast { it != null }
    return first >= 0 && (first..last).any { this[it] == null }
}

private fun pendingTone(delta: Int?): HejtoTone = when {
    delta == null -> HejtoTone.Neutral
    delta > 0 -> HejtoTone.Bad
    delta < 0 -> HejtoTone.Good
    else -> HejtoTone.Neutral
}

private fun TrendPeriod.baseline(): HejtoDeltaBaseline = when (this) {
    TrendPeriod.Day -> HejtoDeltaBaseline.YesterdaySameTime
    TrendPeriod.Week -> HejtoDeltaBaseline.WeekAgo
    TrendPeriod.Month -> HejtoDeltaBaseline.MonthAgo
}

private fun TrendPeriod.labelRes(): Int = when (this) {
    TrendPeriod.Day -> R.string.command_center_trends_day
    TrendPeriod.Week -> R.string.command_center_trends_week
    TrendPeriod.Month -> R.string.command_center_trends_month
}

private fun TrendPeriod.spokenRes(): Int = when (this) {
    TrendPeriod.Day -> R.string.command_center_trends_spoken_day
    TrendPeriod.Week -> R.string.command_center_trends_spoken_week
    TrendPeriod.Month -> R.string.command_center_trends_spoken_month
}

private fun TrendPeriod.axisRes(): Int = when (this) {
    TrendPeriod.Day -> R.string.command_center_trends_axis_day
    TrendPeriod.Week -> R.string.command_center_trends_axis_week
    TrendPeriod.Month -> R.string.command_center_trends_axis_month
}

private fun TrendMetric.labelRes(): Int = when (this) {
    TrendMetric.PendingReports -> R.string.command_center_tile_pending
    TrendMetric.Posts -> R.string.command_center_tile_posts
    TrendMetric.Comments -> R.string.command_center_tile_comments
}

private val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d.MM.yyyy, HH:mm")

private fun sinceText(since: Instant, now: Instant, zone: ZoneId): String {
    val at = JavaInstant.ofEpochMilli(since.toEpochMilliseconds()).atZone(zone)
    val today = JavaInstant.ofEpochMilli(now.toEpochMilliseconds()).atZone(zone).toLocalDate()
    return (if (at.toLocalDate() == today) timeFormat else dateFormat).format(at)
}
