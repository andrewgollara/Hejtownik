package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.HistoryPoint
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.LiveStatus
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.source.LiveItem
import pl.hejtownik.core.livewatch.source.LiveFeed
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal object PulseLimits {
    const val POST_CAPACITY = 200
    const val COMMENT_CAPACITY = 400
}

internal object PulseMetrics {
    private val sparkWindow: Duration = 2.hours
    private val hourWindow: Duration = 60.minutes
    private val hourTolerance: Duration = 5.minutes

    fun compute(status: LiveStatus, feed: LiveFeed, history: LiveHistory, openingTotal: Int?, completeFrom: CompleteFrom, now: Instant): PulseState {
        val reports = feed.reports.value
        val total = reports.total
        val pendingSeries = history.series(HistoryMetric.PendingReports, window = sparkWindow, now = now)
        val pending = PulseTile(
            value = total,
            deltaSinceOpen = if (total != null && openingTotal != null) total - openingTotal else null,
            deltaHour = if (total != null) valueAbout(pendingSeries, now - hourWindow)?.let { total - it } else null,
            series = pendingSeries.map { it.value?.toFloat() },
            source = status.sources[LiveSource.Reports],
        )
        return PulseState(
            pending = pending,
            posts = ratePerHour(feed.posts.value.items, feed.posts.value.gaps > 0, PulseLimits.POST_CAPACITY, completeFrom.posts, wide(HistoryMetric.Posts, history, now), now, status.sources[LiveSource.Posts]),
            comments = ratePerHour(feed.comments.value.items, feed.comments.value.gaps > 0, PulseLimits.COMMENT_CAPACITY, completeFrom.comments, wide(HistoryMetric.Comments, history, now), now, status.sources[LiveSource.Comments]),
            watch = PulseTile(value = 0, series = emptyList()),
        )
    }

    class CompleteFrom(val posts: Instant?, val comments: Instant?)

    private fun wide(metric: HistoryMetric, history: LiveHistory, now: Instant): List<Float?> =
        history.series(metric, window = sparkWindow, now = now).map { it.value?.toFloat() }

    private fun ratePerHour(
        items: List<LiveItem>,
        overflowed: Boolean,
        capacity: Int,
        completeFrom: Instant?,
        series: List<Float?>,
        now: Instant,
        source: SourceStatus?,
    ): PulseTile {
        if (completeFrom == null) return PulseTile(value = null, series = series, source = source)
        val held = items.mapNotNull { it.at }
        val reach = if (items.size >= capacity) maxOf(completeFrom, held.min()) else completeFrom
        val hourStart = now - hourWindow
        val before = now - hourWindow * 2
        val count = held.count { it > hourStart }
        val previous = held.count { it > before && it <= hourStart }
        val coversHour = reach <= hourStart && !overflowed
        val coversPrevious = reach <= before && !overflowed
        return PulseTile(
            value = count,
            atLeast = !coversHour,
            deltaHour = if (coversHour && coversPrevious) count - previous else null,
            series = series,
            source = source,
        )
    }

    private fun valueAbout(points: List<HistoryPoint>, target: Instant): Int? =
        points.filter { it.value != null && abs((it.start - target).inWholeMilliseconds) <= hourTolerance.inWholeMilliseconds }
            .minByOrNull { abs((it.start - target).inWholeMilliseconds) }?.value
}
