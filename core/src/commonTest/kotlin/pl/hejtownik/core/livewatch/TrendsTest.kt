package pl.hejtownik.core.livewatch

import pl.hejtownik.core.testing.TestClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class TrendsTest {
    private val start: Instant = TestEpoch + 40.days
    private val clock = TestClock(start)
    private val history = LiveHistory(clock)

    private fun record(metric: HistoryMetric, from: Instant, length: kotlin.time.Duration, perStep: (Int) -> Int) {
        var t = from
        var i = 0
        while (t < from + length) {
            history.record(metric, perStep(i), at = t)
            t += 5.minutes
            i++
        }
    }

    private fun day(metric: TrendMetric, now: Instant = clock.now()) = Trends.series(history, metric, TrendPeriod.Day, now)

    @Test
    fun anEmptyHistoryIsAllGapsAndNothingElse() {
        val series = day(TrendMetric.Posts)

        assertEquals(48, series.values.size)
        assertTrue(series.values.all { it == null })
        assertFalse(series.enough)
        assertNull(series.now)
        assertNull(series.average)
        assertNull(series.delta)
        assertEquals(0f, series.coverage)
        assertNull(Trends.compute(history, clock.now()).since)
    }

    @Test
    fun aRateIsCountsPerObservedHourAndAClosedAppLeavesGaps() {
        record(HistoryMetric.Posts, start - 5.hours, 1.hours) { 2 }
        record(HistoryMetric.Posts, start - 2.hours, 1.hours) { 1 }

        val series = day(TrendMetric.Posts)
        val real = series.values.filterNotNull()
        assertEquals(setOf(24f, 12f), real.toSet())
        val firstReal = series.values.indexOfFirst { it != null }
        val lastReal = series.values.indexOfLast { it != null }
        assertTrue((firstReal..lastReal).any { series.values[it] == null }, "the closed hours between stay gaps")
        assertEquals(12f, series.now)
        assertEquals(24f, series.max)
        assertEquals(12f, series.min)
        assertEquals(18f, series.average)
        assertEquals(2f / 24f, series.coverage, 0.001f)
    }

    @Test
    fun aHalfObservedHourIsNotReadAsAWholeOne() {
        record(HistoryMetric.Comments, start - 3.hours, 10.minutes) { 4 }

        val week = Trends.series(history, TrendMetric.Comments, TrendPeriod.Week, clock.now())
        assertEquals(48f, week.values.filterNotNull().single(), "8 counts in 10 observed minutes are 48 per hour, not 8")
        assertEquals(48f, week.average)
    }

    @Test
    fun theCurrentUnfinishedSlotIsNotCountedAsAFullOne() {
        clock.current = start + 2.minutes
        history.record(HistoryMetric.Posts, 9, at = clock.now())
        record(HistoryMetric.Posts, start - 30.minutes, 30.minutes) { 1 }

        val series = day(TrendMetric.Posts)
        assertEquals(12f, series.now)
    }

    @Test
    fun aLevelKeepsTheLastValueOfThePointAndTheChangeIsAgainstTheSameSpotYesterday() {
        record(HistoryMetric.PendingReports, start - 25.hours, 2.hours) { 10 }
        record(HistoryMetric.PendingReports, start - 1.hours, 1.hours) { 16 }

        val series = day(TrendMetric.PendingReports)
        assertEquals(16f, series.now)
        assertEquals(16f, series.max)
        assertEquals(10f, series.min, "the last hour of the 10s still falls inside the day")
        assertNull(series.average)
        assertEquals(6, series.delta)
    }

    @Test
    fun aLevelWithoutYesterdayHasNoChange() {
        record(HistoryMetric.PendingReports, start - 1.hours, 1.hours) { 16 }

        assertNull(day(TrendMetric.PendingReports).delta)
    }

    @Test
    fun aRateChangeComparesOnlyPointsSeenInBothPeriods() {
        record(HistoryMetric.Posts, start - 30.hours, 2.hours) { 1 }
        record(HistoryMetric.Posts, start - 1.hours, 1.hours) { 2 }

        assertNull(day(TrendMetric.Posts).delta, "no point is seen in both periods, so a quiet night is never compared with an evening")

        record(HistoryMetric.Posts, start - 25.hours, 1.hours) { 1 }
        assertEquals(12, day(TrendMetric.Posts).delta, "24 per hour now against 12 per hour at the same time a day ago")
    }

    @Test
    fun aWeekReadsTheHourlyRingAndAMonthTheCoarseOne() {
        record(HistoryMetric.Posts, start - 20.days, 3.hours) { 1 }
        record(HistoryMetric.Posts, start - 2.days, 3.hours) { 2 }

        val week = Trends.series(history, TrendMetric.Posts, TrendPeriod.Week, clock.now())
        assertEquals(56, week.values.size)
        assertEquals(listOf(24f), week.values.filterNotNull().distinct())
        val month = Trends.series(history, TrendMetric.Posts, TrendPeriod.Month, clock.now())
        assertEquals(60, month.values.size)
        assertEquals(setOf(12f, 24f), month.values.filterNotNull().toSet())
        assertTrue(month.coverage > 0f && month.coverage < 0.05f)
    }

    @Test
    fun theSinceDateIsTheFirstSample() {
        record(HistoryMetric.Posts, start - 3.hours, 10.minutes) { 1 }

        assertEquals(start - 3.hours, Trends.compute(history, clock.now()).since)
        assertNotNull(Trends.compute(history, clock.now()).of(TrendPeriod.Month, TrendMetric.Comments))
    }

    @Test
    fun theDemoHistoryIsDeterministicBelievableAndFullOfHonestGaps() {
        val snapshot = pl.hejtownik.core.livewatch.demo.DemoHistory.snapshot(start)
        assertEquals(snapshot, pl.hejtownik.core.livewatch.demo.DemoHistory.snapshot(start))
        history.restore(snapshot)

        for (period in TrendPeriod.entries) {
            for (metric in TrendMetric.entries) {
                val series = Trends.series(history, metric, period, start)
                assertTrue(series.enough, "$period $metric")
                assertTrue(series.values.any { it == null }, "$period $metric has gaps")
            }
        }
        val posts = Trends.series(history, TrendMetric.Posts, TrendPeriod.Week, start)
        assertTrue(posts.average!! in 3f..20f, "posts ${posts.average}")
        assertNotNull(posts.delta)
        assertTrue(history.cellCount() < 4000)
        assertTrue(Trends.series(history, TrendMetric.Posts, TrendPeriod.Day, start).values.takeLast(6).all { it == null }, "the last session ended three hours ago")
    }
}
