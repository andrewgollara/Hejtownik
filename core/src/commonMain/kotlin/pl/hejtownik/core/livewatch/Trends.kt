package pl.hejtownik.core.livewatch

import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.DurationUnit
import kotlin.time.Instant

enum class TrendPeriod(val window: Duration, val bin: Duration, val resolution: HistoryResolution) {
    Day(24.hours, 30.minutes, HistoryResolution.Fine),
    Week(7.days, 3.hours, HistoryResolution.Hourly),
    Month(30.days, 12.hours, HistoryResolution.Coarse);

    val bins: Int get() = (window / bin).toInt()
}

enum class TrendMetric(val history: HistoryMetric, val isRate: Boolean) {
    PendingReports(HistoryMetric.PendingReports, isRate = false),
    Posts(HistoryMetric.Posts, isRate = true),
    Comments(HistoryMetric.Comments, isRate = true),
}

data class TrendSeries(
    val metric: TrendMetric,
    val period: TrendPeriod,
    val values: List<Float?>,
    val now: Float?,
    val min: Float?,
    val max: Float?,
    val average: Float?,
    val delta: Int?,
    val coverage: Float,
) {
    val realPoints: Int get() = values.count { it != null }

    val enough: Boolean get() = realPoints >= MIN_POINTS

    companion object {
        const val MIN_POINTS = 2
    }
}

data class TrendsSnapshot(val series: Map<TrendPeriod, Map<TrendMetric, TrendSeries>>, val since: Instant?) {
    fun of(period: TrendPeriod, metric: TrendMetric): TrendSeries? = series[period]?.get(metric)

    companion object {
        val Empty = TrendsSnapshot(emptyMap(), null)
    }
}

object Trends {
    const val MIN_PAIRS = 2

    fun compute(history: LiveHistory, now: Instant): TrendsSnapshot = TrendsSnapshot(
        series = TrendPeriod.entries.associateWith { period -> TrendMetric.entries.associateWith { metric -> series(history, metric, period, now) } },
        since = history.firstSampleAt,
    )

    fun series(history: LiveHistory, metric: TrendMetric, period: TrendPeriod, now: Instant): TrendSeries {
        val current = points(history, metric, period, now, Duration.ZERO)
        val previous = points(history, metric, period, now, period.window)
        val real = current.mapNotNull { it.value }
        val observed = current.fold(Duration.ZERO) { sum, point -> sum + point.observed }
        val rateTotal = current.sumOf { it.count }
        return TrendSeries(
            metric = metric,
            period = period,
            values = current.map { it.value },
            now = real.lastOrNull(),
            min = real.minOrNull(),
            max = real.maxOrNull(),
            average = if (metric.isRate && observed > Duration.ZERO) (rateTotal / observed.toDouble(DurationUnit.HOURS)).toFloat() else null,
            delta = if (metric.isRate) rateDelta(current, previous) else levelDelta(current, previous),
            coverage = (observed / period.window).toFloat().coerceIn(0f, 1f),
        )
    }

    private class Point(val value: Float?, val count: Long, val observed: Duration)

    private fun points(history: LiveHistory, metric: TrendMetric, period: TrendPeriod, now: Instant, shift: Duration): List<Point> {
        val binMs = period.bin.inWholeMilliseconds
        val lastStart = now.toEpochMilliseconds().floorDiv(binMs) * binMs - shift.inWholeMilliseconds
        val firstStart = lastStart - (period.bins - 1) * binMs
        val from = Instant.fromEpochMilliseconds(firstStart)
        val to = Instant.fromEpochMilliseconds(lastStart + binMs)
        val spans = history.spans(metric.history, period.resolution, from, to)
        val inProgress = now - shift
        return List(period.bins) { index ->
            val start = firstStart + index * binMs
            val inBin = spans.filter { it.start.toEpochMilliseconds() >= start && it.start.toEpochMilliseconds() < start + binMs && it.value != null }
            if (metric.isRate) {
                val usable = inBin.filter { period.resolution != HistoryResolution.Fine || it.start + it.length <= inProgress }
                val observed = usable.fold(Duration.ZERO) { sum, span -> sum + span.observed }
                val count = usable.sumOf { it.value!!.toLong() }
                val rate = if (observed > Duration.ZERO) (count / observed.toDouble(DurationUnit.HOURS)).toFloat() else null
                Point(rate, if (rate == null) 0 else count, if (rate == null) Duration.ZERO else observed)
            } else {
                val last = inBin.lastOrNull()
                Point(last?.value?.toFloat(), 0, if (last == null) Duration.ZERO else last.observed)
            }
        }
    }

    private fun rateDelta(current: List<Point>, previous: List<Point>): Int? {
        val pairs = current.indices.filter { current[it].value != null && previous[it].value != null }
        if (pairs.size < MIN_PAIRS) return null
        val now = pairs.map { current[it].value!! }.average()
        val before = pairs.map { previous[it].value!! }.average()
        return (now - before).roundToInt()
    }

    private fun levelDelta(current: List<Point>, previous: List<Point>): Int? {
        val last = current.indexOfLast { it.value != null }
        if (last < 0) return null
        val before = previous[last].value ?: return null
        return (current[last].value!! - before).roundToInt()
    }
}
