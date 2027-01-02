package pl.hejtownik.core.livewatch

import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.testing.TestClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class LiveHistoryTest {
    private val clock = TestClock(TestEpoch + 10.days)
    private val history = LiveHistory(clock)

    private fun values(metric: HistoryMetric, window: kotlin.time.Duration, label: String? = null) =
        history.series(metric, label, window, clock.now()).map { it.value }

    @Test
    fun countsInOneFiveMinuteBucketAddUp() {
        history.record(HistoryMetric.Posts, 2)
        clock.current += 1.minutes
        history.record(HistoryMetric.Posts, 3)

        assertEquals(listOf(null, null, 5), values(HistoryMetric.Posts, 15.minutes))
    }

    @Test
    fun aGaugeKeepsTheLastSampleOfTheBucket() {
        history.record(HistoryMetric.PendingReports, 7)
        clock.current += 2.minutes
        history.record(HistoryMetric.PendingReports, 4)

        assertEquals(4, history.series(HistoryMetric.PendingReports, window = 10.minutes).last().value)
    }

    @Test
    fun bucketsWithoutASampleAreGapsNotInterpolations() {
        history.record(HistoryMetric.Posts, 1)
        clock.current += 30.minutes
        history.record(HistoryMetric.Posts, 4)

        val series = history.series(HistoryMetric.Posts, window = 35.minutes)
        assertEquals(7, series.size)
        assertEquals(4, series.last().value)
        assertEquals(1, series.first().value)
        assertTrue(series.subList(1, 6).all { it.value == null })
    }

    @Test
    fun theFineRingKeepsFortyEightHoursAndTheHourlyRingFourteenDays() {
        history.record(HistoryMetric.Comments, 9)
        clock.current += 47.hours
        history.record(HistoryMetric.Comments, 1)
        assertEquals(9, history.series(HistoryMetric.Comments, window = 48.hours).first { it.value != null }.value)

        clock.current += 2.hours
        history.record(HistoryMetric.Comments, 1)
        assertNull(history.series(HistoryMetric.Comments, window = 48.hours).first().value)
        assertEquals(9, history.series(HistoryMetric.Comments, window = 14.days).first { it.value != null }.value)

        clock.current += 13.days
        history.record(HistoryMetric.Comments, 1)
        assertTrue(history.series(HistoryMetric.Comments, window = 14.days).none { it.value == 9 })
    }

    @Test
    fun theHourlyRingSumsCountsAndKeepsTheLastGauge() {
        repeat(6) {
            history.record(HistoryMetric.Decisions, 2)
            history.record(HistoryMetric.BotPending, 10 + it)
            clock.current += 10.minutes
        }

        val hourly = history.snapshot().hourly
        assertEquals(12, hourly.filter { it.metric == HistoryMetric.Decisions.id }.sumOf { it.value })
        assertTrue(hourly.filter { it.metric == HistoryMetric.BotPending.id }.all { it.value in 10..15 })
    }

    @Test
    fun aLabelledMetricKeepsOnlyTheLargestLabelsPerBucketAndOnlyInTheFineRing() {
        val top = LiveHistory.TOP_LABELS
        for (i in 1..top + 5) history.record(HistoryMetric.TagPosts, i, label = "tag$i")

        val present = history.snapshot().fine.filter { it.metric == HistoryMetric.TagPosts.id }
        assertEquals(top, present.size)
        assertEquals((6..top + 5).map { "tag$it" }.toSet(), present.map { it.label }.toSet())
        assertEquals(0, history.snapshot().hourly.count { it.metric == HistoryMetric.TagPosts.id })
    }

    @Test
    fun labelsAreGivenExactlyForLabelledMetrics() {
        assertFailsWith<IllegalArgumentException> { history.record(HistoryMetric.Posts, 1, label = "x") }
        assertFailsWith<IllegalArgumentException> { history.record(HistoryMetric.CommunityPosts, 1) }
    }

    @Test
    fun aFullRingOfOneSeriesStaysUnderAThousandNumbersPlusTheCoarseRing() {
        var now = clock.now()
        repeat(15 * 24 * 12) {
            history.record(HistoryMetric.Posts, 1, at = now)
            now += 5.minutes
            clock.current = now
        }

        val cells = history.cellCount()
        assertTrue(cells in 950..990, "cells $cells")
    }

    @Test
    fun aSampleOlderThanTheRetentionIsDroppedAndAClockGoingBackDoesNotCorrupt() {
        history.record(HistoryMetric.Posts, 3)
        history.record(HistoryMetric.Posts, 5, at = clock.now() - 20.days)
        clock.current -= 3.hours
        history.record(HistoryMetric.Posts, 2)

        val total = history.snapshot().hourly.sumOf { it.value }
        assertEquals(5, total)
    }

    @Test
    fun negativeValuesCountAsZero() {
        history.record(HistoryMetric.Posts, -4)
        assertEquals(0, history.series(HistoryMetric.Posts, window = 10.minutes).last().value)
    }

    @Test
    fun snapshotsRoundTripThroughJsonAndRestoreDropsStaleCells() {
        history.record(HistoryMetric.Posts, 4)
        history.record(HistoryMetric.CommunityPosts, 2, label = "c")
        history.record(HistoryMetric.PendingReports, 9)
        val json = LiveHistoryCodec.encode(history.snapshot())

        val other = LiveHistory(clock)
        other.restore(LiveHistoryCodec.decode(json)!!)
        assertEquals(history.snapshot(), other.snapshot())
        assertEquals(history.firstSampleAt, other.firstSampleAt)

        clock.current += 61.days
        val late = LiveHistory(clock)
        late.restore(history.snapshot())
        assertTrue(late.isEmpty())
    }

    @Test
    fun aHostileSnapshotIsIgnoredCellByCell() {
        history.restore(
            HistorySnapshot(
                fine = listOf(
                    HistoryCell(HistoryMetric.Posts.id, label = "no", bucket = clock.now().toEpochMilliseconds() / LiveHistory.FINE_MS, value = 1),
                    HistoryCell(HistoryMetric.Posts.id, bucket = clock.now().toEpochMilliseconds() / LiveHistory.FINE_MS, value = -3),
                    HistoryCell(HistoryMetric.Posts.id, bucket = clock.now().toEpochMilliseconds() / LiveHistory.FINE_MS, value = 3),
                ),
            ),
        )

        assertEquals(1, history.cellCount())
    }

    @Test
    fun theStoreRoundTripAndTheWipe() = runTest {
        val store = MemoryHistoryStore()
        history.record(HistoryMetric.Posts, 6)
        history.save(store)

        val other = LiveHistory(clock)
        other.load(store)
        assertEquals(history.snapshot(), other.snapshot())

        other.wipe(store)
        assertTrue(other.isEmpty())
        assertNull(store.saved)
        assertEquals(1, store.clears)
        assertNull(other.firstSampleAt)
    }

    @Test
    fun theFirstSampleDateIsKept() {
        assertNull(history.firstSampleAt)
        history.record(HistoryMetric.Posts, 1)
        clock.current += 1.days
        history.record(HistoryMetric.Posts, 1)
        assertEquals(TestEpoch + 10.days, history.firstSampleAt)
    }

    @Test
    fun anEmptySeriesIsAllGapsNotAnError() {
        assertTrue(history.series(HistoryMetric.Posts, window = 1.hours).all { it.value == null })
        assertEquals(12, history.series(HistoryMetric.Posts, window = 1.hours).size)
    }

    @Test
    fun aFutureDatedSampleCannotWipeTheRing() {
        history.record(HistoryMetric.Posts, 3)
        history.record(HistoryMetric.Posts, 1, at = clock.now() + 100.days)

        assertEquals(3, history.series(HistoryMetric.Posts, window = 10.minutes).last().value)
        assertEquals(4, history.snapshot().hourly.sumOf { it.value })
        assertEquals(2, history.snapshot().fine.size)
    }

    @Test
    fun restoreKeepsOnlyTheLargestLabelsPerBucket() {
        val bucket = clock.now().toEpochMilliseconds() / LiveHistory.FINE_MS
        val top = LiveHistory.TOP_LABELS
        history.restore(
            HistorySnapshot(fine = (1..top + 5).map { HistoryCell(HistoryMetric.TagPosts.id, label = "t$it", bucket = bucket, value = it) }),
        )

        val kept = history.snapshot().fine
        assertEquals(top, kept.size)
        assertEquals((6..top + 5).map { "t$it" }.toSet(), kept.map { it.label }.toSet())
    }

    @Test
    fun anUnknownMetricOrABadCellNeverCostsTheRestOfTheHistory() {
        val bucket = clock.now().toEpochMilliseconds() / LiveHistory.FINE_MS
        val text = """{"version":7,"since":5,"extra":1,"fine":[
            {"metric":"posts","bucket":$bucket,"value":4},
            {"metric":"removed_metric","bucket":$bucket,"value":9},
            {"metric":"posts","bucket":"x","value":1},
            7,
            {"metric":"comments","bucket":$bucket,"value":2}],"hourly":"nope"}"""

        val decoded = LiveHistoryCodec.decode(text)!!
        assertEquals(7, decoded.version)
        history.restore(decoded)

        assertEquals(4, history.series(HistoryMetric.Posts, window = 10.minutes).last().value)
        assertEquals(2, history.series(HistoryMetric.Comments, window = 10.minutes).last().value)
        assertEquals(2, history.cellCount())
        assertNull(LiveHistoryCodec.decode("not json"))
        assertEquals(HistorySnapshot.VERSION, history.snapshot().version)
    }

    @Test
    fun theCoarseRingKeepsSixtyDaysInSixHourBuckets() {
        history.record(HistoryMetric.Posts, 9)
        clock.current += 50.days
        history.record(HistoryMetric.Posts, 1)

        val coarse = history.snapshot().coarse
        assertEquals(listOf(9, 1), coarse.sortedBy { it.bucket }.map { it.value })
        assertTrue(history.snapshot().hourly.none { it.value == 9 })

        clock.current += 11.days
        history.record(HistoryMetric.Posts, 1)
        assertTrue(history.snapshot().coarse.none { it.value == 9 })
    }

    @Test
    fun anHourCountsOnlyTheSlotsTheAppWasOpenFor() {
        history.record(HistoryMetric.Posts, 2)
        clock.current += 1.minutes
        history.record(HistoryMetric.Posts, 3)
        clock.current += 10.minutes
        history.record(HistoryMetric.Posts, 1)

        val hour = history.spans(HistoryMetric.Posts, HistoryResolution.Hourly, clock.now() - 1.hours, clock.now()).first { it.value != null }
        assertEquals(6, hour.value)
        assertEquals(10.minutes, hour.observed)
        val slot = history.spans(HistoryMetric.Posts, HistoryResolution.Fine, clock.now() - 15.minutes, clock.now()).filter { it.value != null }
        assertEquals(listOf(5, 1), slot.map { it.value })
        assertTrue(slot.all { it.observed == 5.minutes })
    }

    @Test
    fun aGapIsNoSpanOfData() {
        val spans = history.spans(HistoryMetric.Posts, HistoryResolution.Fine, clock.now() - 20.minutes, clock.now())
        assertEquals(4, spans.size)
        assertTrue(spans.all { it.value == null && it.observed == kotlin.time.Duration.ZERO })
    }

    @Test
    fun raiseNeverCountsTheSameItemsTwice() {
        val at = clock.now() - 20.minutes
        history.raise(HistoryMetric.Posts, 3, at)
        history.raise(HistoryMetric.Posts, 3, at)
        history.raise(HistoryMetric.Posts, 5, at)
        history.raise(HistoryMetric.Posts, 2, at)

        assertEquals(5, history.snapshot().fine.single().value)
        assertEquals(5, history.snapshot().hourly.sumOf { it.value })
        assertEquals(5, history.snapshot().coarse.sumOf { it.value })
        assertFailsWith<IllegalArgumentException> { history.raise(HistoryMetric.PendingReports, 1, at) }
    }

    @Test
    fun raiseOfALabelledCountKeepsEachLabelApart() {
        val at = clock.now() - 20.minutes
        history.raise(HistoryMetric.CommunityPosts, 3, at, label = "Rowery")
        history.raise(HistoryMetric.CommunityPosts, 3, at, label = "Rowery")
        history.raise(HistoryMetric.CommunityPosts, 1, at, label = "Kuchnia")
        history.raise(HistoryMetric.CommunityPosts, 4, at, label = "Rowery")

        val cells = history.snapshot().fine.associate { it.label to it.value }
        assertEquals(mapOf<String?, Int>("Rowery" to 4, "Kuchnia" to 1), cells)
        assertFailsWith<IllegalArgumentException> { history.raise(HistoryMetric.CommunityPosts, 1, at) }
        assertFailsWith<IllegalArgumentException> { history.raise(HistoryMetric.Posts, 1, at, label = "x") }
    }

    @Test
    fun raiseWritesAZeroForAnEmptyBucket() {
        history.raise(HistoryMetric.Comments, 0, clock.now() - 10.minutes)

        assertEquals(0, history.series(HistoryMetric.Comments, window = 15.minutes).first { it.value != null }.value)
    }

    @Test
    fun theRevisionChangesWithEveryWriteAndClear() {
        val start = history.revision
        history.record(HistoryMetric.Posts, 1)
        assertTrue(history.revision > start)
        val written = history.revision
        history.clear()
        assertTrue(history.revision > written)
    }

    @Test
    fun aSnapshotOfTheFirstVersionStillLoads() {
        val bucket = clock.now().toEpochMilliseconds() / LiveHistory.FINE_MS
        val decoded = LiveHistoryCodec.decode("""{"version":1,"since":5,"fine":[{"metric":"posts","bucket":$bucket,"value":4}],"hourly":[]}""")!!
        history.restore(decoded)

        assertEquals(4, history.series(HistoryMetric.Posts, window = 10.minutes).last().value)
        assertTrue(decoded.coarse.isEmpty())
    }

    @Test
    fun observedSlotsSurviveTheJsonRoundTrip() {
        history.record(HistoryMetric.Posts, 2)
        clock.current += 10.minutes
        history.record(HistoryMetric.Posts, 1)
        val other = LiveHistory(clock)
        other.restore(LiveHistoryCodec.decode(LiveHistoryCodec.encode(history.snapshot()))!!)

        assertEquals(history.snapshot(), other.snapshot())
        assertEquals(listOf(2), other.snapshot().hourly.map { it.observed })
    }



    private fun place(name: String, count: Int = 1, ago: kotlin.time.Duration = 10.minutes, metric: HistoryMetric = HistoryMetric.TagPosts) =
        history.record(metric, count, label = name, at = clock.now() - ago)

    private fun tagsOfBucket(): Map<String, Int> =
        history.snapshot().fine.filter { it.metric == HistoryMetric.TagPosts.id }.associate { it.label!! to it.value }

    @Test
    fun namesAreKeptInTheFiveMinuteRingOnlyAndOnlyForTwelveHours() {
        place("rower")
        place("stary", ago = 11.hours)
        place("starszy", ago = 13.hours)
        history.record(HistoryMetric.Posts, 1)

        val snapshot = history.snapshot()

        assertEquals(setOf("rower", "stary"), snapshot.fine.mapNotNull { it.label }.toSet())
        assertTrue(snapshot.hourly.none { it.label != null } && snapshot.coarse.none { it.label != null }, "no name in the hourly and the 6-hour ring")
        assertTrue(snapshot.hourly.any { it.metric == "posts" } && snapshot.coarse.any { it.metric == "posts" }, "the plain numbers are in all three")
        assertEquals(setOf("rower"), history.labels(HistoryMetric.TagPosts, clock.now() - 1.hours, clock.now()))
    }

    @Test
    fun withoutLabelsKeepsEveryNumberAndNoName() {
        place("rower")
        history.record(HistoryMetric.Posts, 4)
        history.record(HistoryMetric.PendingReports, 9)

        val plain = history.snapshot().withoutLabels()

        assertTrue(plain.fine.none { it.label != null })
        assertEquals(history.snapshot().fine.count { it.label == null }, plain.fine.size)
        assertEquals(history.snapshot().coarse, plain.coarse)
    }

    @Test
    fun aBucketKeepsThirtyNamesAndOfEqualCountsTheOnesThatCameFirst() {
        val legit = (1..LiveHistory.TOP_LABELS).map { "z-legit-$it" }
        legit.forEach { place(it) }

        (1..10).forEach { place("a-spam-$it") }

        assertEquals(legit.toSet(), tagsOfBucket().keys)
    }

    @Test
    fun aLargerCountStillWinsItsPlaceInAFullBucket() {
        (1..LiveHistory.TOP_LABELS).forEach { place("t-$it") }
        place("busy", count = 3)
        place("busy", count = 2)

        val kept = tagsOfBucket().keys

        assertEquals(LiveHistory.TOP_LABELS, kept.size)
        assertTrue("busy" in kept)
        assertTrue("t-1" in kept && "t-${LiveHistory.TOP_LABELS}" !in kept, "the newest of the equal ones made room: $kept")
    }

    @Test
    fun trimmingATableOfAThousandNamesLeavesTheTopOfEachBucketAndAFewCells() {
        for (n in 1..1_000) place("name-$n", count = 1 + n % 7)

        val inBucket = history.snapshot().fine.filter { it.label != null }

        assertEquals(LiveHistory.TOP_LABELS, inBucket.size)
        assertTrue(inBucket.all { it.value >= 6 }, "the heaviest names stayed: ${inBucket.map { it.value }}")
    }

    @Test
    fun aFloodOfOneOffNamesNeitherGrowsTheTableNorPushesOutAFrequentName() {
        repeat(100) { place("rower") }
        for (n in 1..5_000) place("jednorazowy-$n")

        assertTrue(history.cellCount() <= LiveHistory.CANDIDATES, "memory per bucket is bounded: ${history.cellCount()}")
        val kept = tagsOfBucket()
        assertTrue((kept["rower"] ?: 0) >= 100, "the frequent name is still there with its count: $kept")
        assertEquals(LiveHistory.TOP_LABELS, kept.size)
    }

    @Test
    fun aLateNameThatKeepsComingIsCountedEvenInABucketAlreadyFullOfOthers() {
        for (n in 1..LiveHistory.CANDIDATES + 50) place("wczesny-$n")

        repeat(15) { place("rower") }
        for (n in 1..400) place("potem-$n")

        val kept = tagsOfBucket()
        assertTrue((kept["rower"] ?: 0) >= 15, "it was not evicted again and again: $kept")
    }

    @Test
    fun aNameSeenOnceInAFullTableDoesNotOutweighOneSeenOften() {
        for (n in 1..LiveHistory.CANDIDATES) place("t-$n")
        repeat(5) { place("czesty") }
        place("jednorazowy")

        val kept = tagsOfBucket()
        assertTrue((kept["czesty"] ?: 0) > (kept["jednorazowy"] ?: 0) || "jednorazowy" !in kept, kept.toString())
        assertTrue("czesty" in kept)
    }

    private fun stored(fine: List<HistoryCell> = emptyList(), hourly: List<HistoryCell> = emptyList(), coarse: List<HistoryCell> = emptyList()) =
        HistorySnapshot(fine = fine, hourly = hourly, since = 1L, coarse = coarse)

    private fun fineBucket(ago: kotlin.time.Duration = 10.minutes) = (clock.now() - ago).toEpochMilliseconds() / LiveHistory.FINE_MS

    @Test
    fun aStoredFileCannotBringBadNamesNamesInTheWrongRingOrTooManyOfThem() {
        val bucket = fineBucket()
        val good = HistoryCell("tag_posts", "rower", bucket, 2)
        val cells = listOf(
            good,
            HistoryCell("tag_posts", "x".repeat(LiveHistory.MAX_LABEL + 1), bucket, 2),
            HistoryCell("tag_posts", "zly\u0000znak", bucket, 2),
            HistoryCell("tag_posts", "\u202Eodwrocony", bucket, 2),
            HistoryCell("tag_posts", "   ", bucket, 2),
            HistoryCell("tag_posts", null, bucket, 2),
            HistoryCell("posts", "nie-etykietowany", bucket, 2),
        ) + (1..500).map { HistoryCell("community_posts", "c-$it", bucket, 1 + it % 3) }
        history.restore(stored(fine = cells, hourly = listOf(HistoryCell("tag_posts", "w-zlym-pierscieniu", bucket / 12, 5, 12)), coarse = listOf(HistoryCell("tag_posts", "tez", bucket / 72, 5, 72))))

        val snapshot = history.snapshot()

        assertEquals(listOf("rower"), snapshot.fine.filter { it.metric == "tag_posts" }.map { it.label })
        assertEquals(LiveHistory.TOP_LABELS, snapshot.fine.count { it.metric == "community_posts" })
        assertTrue(snapshot.fine.filter { it.metric == "community_posts" }.all { it.value >= 3 }, "the heaviest of 500 stayed")
        assertTrue(snapshot.hourly.none { it.label != null } && snapshot.coarse.none { it.label != null })
        assertTrue(snapshot.fine.none { it.metric == "posts" })
    }

    @Test
    fun aStoredValueIsClampedSoASumCannotOverflow() {
        val bucket = fineBucket()
        history.restore(
            stored(
                fine = listOf(
                    HistoryCell("posts", null, bucket, Int.MAX_VALUE),
                    HistoryCell("posts", null, bucket, Int.MAX_VALUE),
                    HistoryCell("pending_reports", null, bucket, Int.MAX_VALUE),
                    HistoryCell("tag_posts", "rower", bucket, Int.MAX_VALUE),
                    HistoryCell("tag_posts", "rower", bucket, Int.MAX_VALUE),
                    HistoryCell("comments", null, bucket, -4),
                ),
            ),
        )
        history.record(HistoryMetric.Posts, Int.MAX_VALUE)

        val cells = history.snapshot().fine
        assertTrue(cells.all { it.value in 0..LiveHistory.MAX_CELL }, cells.map { it.value }.toString())
        assertTrue(cells.filter { it.metric == "posts" }.all { it.value == LiveHistory.MAX_CELL }, "both the stored sum and the later write sit at the ceiling")
        assertTrue(cells.none { it.metric == "comments" })
    }

    @Test
    fun aStoredBucketFromTheFutureIsDropped() {
        val now = fineBucket(ago = kotlin.time.Duration.ZERO)
        history.restore(
            stored(
                fine = listOf(HistoryCell("posts", null, now, 1), HistoryCell("posts", null, now + 100, 1), HistoryCell("tag_posts", "rower", now + 100, 1)),
                hourly = listOf(HistoryCell("posts", null, now / 12 + 5, 1, 1)),
                coarse = listOf(HistoryCell("posts", null, now / 72 + 5, 1, 1)),
            ),
        )

        val snapshot = history.snapshot()

        assertEquals(listOf(now), snapshot.fine.map { it.bucket })
        assertTrue(snapshot.hourly.isEmpty() && snapshot.coarse.isEmpty())
    }
}
