package pl.hejtownik.core.livewatch.demo

import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.HistoryResolution
import pl.hejtownik.core.livewatch.HistorySnapshot
import pl.hejtownik.core.livewatch.LiveHistory
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

object DemoHistory {
    private const val DAYS = 35
    private val STEP = 5.minutes
    private val LOCAL_OFFSET = 1.hours
    private val LAST_SESSION_ENDS_BEFORE_NOW = 3.hours

    fun snapshot(now: Instant, seed: Long = 20_261_228L): HistorySnapshot {
        val history = LiveHistory(FixedClock(now))
        val random = Random(seed)
        val end = now - LAST_SESSION_ENDS_BEFORE_NOW
        val dayMs = 24.hours.inWholeMilliseconds
        val firstDay = (now - DAYS.days).toEpochMilliseconds().floorDiv(dayMs)
        val lastDay = end.toEpochMilliseconds().floorDiv(dayMs)
        var pending = 9.0
        for (day in firstDay..lastDay) {
            val dayIndex = (day - firstDay).toInt()
            if (dayIndex % 11 == 6 && dayIndex < DAYS - 3) continue
            val weekday = ((day + 3) % 7).toInt()
            val weekend = weekday >= 5
            for (session in sessions(dayIndex, weekend, recent = dayIndex >= DAYS - 3)) {
                var t = Instant.fromEpochMilliseconds(day * dayMs) + session.start - LOCAL_OFFSET
                val stop = Instant.fromEpochMilliseconds(day * dayMs) + session.end - LOCAL_OFFSET
                while (t < stop && t < end) {
                    val hour = (((t + LOCAL_OFFSET).toEpochMilliseconds().floorDiv(3_600_000L)) % 24).toInt()
                    val rhythm = rhythm(hour) * if (weekend) 0.7 else 1.0
                    history.record(HistoryMetric.Posts, poisson(random, 14.0 * rhythm * perStep), at = t)
                    history.record(HistoryMetric.Comments, poisson(random, 52.0 * rhythm * perStep), at = t)
                    pending = (pending + (random.nextDouble() - 0.46) * 1.4 + if (hour in 22..23 || hour < 6) -0.05 else 0.0).coerceIn(1.0, 31.0)
                    history.record(HistoryMetric.PendingReports, pending.toInt(), at = t)
                    t += STEP
                }
            }
        }
        return history.snapshot()
    }

    fun fillRecent(history: LiveHistory, now: Instant, seed: Long = 20_261_228L) {
        val random = Random(seed xor 0x5EED)
        val bucket = LiveHistory.FINE_MS
        val from = now - BASELINE_FROM
        val to = now - BASELINE_TO
        val present = history.spans(HistoryMetric.Posts, HistoryResolution.Fine, from, to).associate { it.start to it.value }
        var t = Instant.fromEpochMilliseconds((from.toEpochMilliseconds() + bucket - 1).floorDiv(bucket) * bucket)
        while (t < to) {
            if (present[t] == null) {
                history.record(HistoryMetric.Posts, poisson(random, 1.3), at = t)
                history.record(HistoryMetric.Comments, poisson(random, 4.5), at = t)
            }

            repeat(poisson(random, PLACE_POSTS_PER_STEP)) {
                history.record(HistoryMetric.CommunityPosts, 1, label = weighted(random, DemoTexts.communities, DemoTexts.HOT_COMMUNITY, 0.08), at = t)
                val tags = 1 + random.nextInt(3)
                DemoTexts.tags.filter { random.nextDouble() < tags / DemoTexts.tags.size.toDouble() }.forEach { tag ->
                    if (tag != DemoTexts.HOT_TAG || random.nextDouble() < 0.25) history.record(HistoryMetric.TagPosts, 1, label = tag, at = t)
                }
            }
            t += STEP
        }
    }

    private fun weighted(random: Random, names: List<String>, rare: String, rareShare: Double): String {
        if (random.nextDouble() < rareShare) return rare
        return names.filter { it != rare }.random(random)
    }

    private const val PLACE_POSTS_PER_STEP = 2.0

    private val BASELINE_FROM = 6.hours
    private val BASELINE_TO = 3.hours

    private val perStep: Double = STEP.inWholeMinutes / 60.0

    private class Session(val start: Duration, val end: Duration)

    private fun sessions(dayIndex: Int, weekend: Boolean, recent: Boolean): List<Session> = buildList<Session> {
        if (!weekend && (recent || dayIndex % 3 != 1)) add(Session(7.hours + 20.minutes, 8.hours + 40.minutes + (dayIndex % 4 * 10).minutes))
        if (recent || dayIndex % 5 != 4) add(Session(16.hours + 30.minutes + (dayIndex % 3 * 20).minutes, 22.hours + (dayIndex % 4 * 15).minutes))
        if (weekend) add(Session(10.hours, 12.hours + 30.minutes))
    }.sortedBy { it.start }

    private fun rhythm(hour: Int): Double = max(0.12, 0.62 + 0.38 * sin((hour - 9) / 24.0 * 2 * PI) + if (hour in 19..22) 0.25 else 0.0)

    private fun poisson(random: Random, mean: Double): Int {
        val limit = kotlin.math.exp(-mean)
        var count = 0
        var product = random.nextDouble()
        while (product > limit && count < 200) {
            count++
            product *= random.nextDouble()
        }
        return count
    }

    private class FixedClock(private val at: Instant) : Clock {
        override fun now(): Instant = at
    }
}
