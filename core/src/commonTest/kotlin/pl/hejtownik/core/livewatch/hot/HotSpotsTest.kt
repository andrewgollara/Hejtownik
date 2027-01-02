package pl.hejtownik.core.livewatch.hot

import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.TestEpoch
import pl.hejtownik.core.livewatch.source.LiveFlags
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.testing.TestClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class HotSpotsTest {
    private val now: Instant = TestEpoch + 20.hours
    private val clock = TestClock(now)
    private val history = LiveHistory(clock)

    private fun open(from: Duration, to: Duration) {
        var t = now - from
        while (t < now - to) {
            history.record(HistoryMetric.Posts, 0, at = t)
            t += 5.minutes
        }
    }

    private fun community(name: String, count: Int, ago: Duration) {
        repeat(count) { history.record(HistoryMetric.CommunityPosts, 1, label = name, at = now - ago - (it * 7).minutes) }
    }

    private fun tag(name: String, count: Int, ago: Duration) {
        repeat(count) { history.record(HistoryMetric.TagPosts, 1, label = name, at = now - ago - (it * 7).minutes) }
    }

    private fun compute(posts: List<LivePost> = emptyList()) = HotSpots.compute(history, posts, now)

    @Test
    fun theConstantsAreTheSpecThresholds() {
        assertEquals(3.hours, HotSpotRules.WINDOW)
        assertEquals(2.hours, HotSpotRules.MIN_BASELINE)
        assertEquals(4, HotSpotRules.MIN_HOT)
        assertEquals(2.0, HotSpotRules.RISE_FACTOR)
        assertEquals(3, HotSpotRules.MIN_RISE)
    }

    @Test
    fun withoutAnEarlierWindowThereAreCountsOnlyAndNoArrow() {
        open(3.hours, Duration.ZERO)
        community("Rowery", 9, ago = 20.minutes)
        community("Kuchnia", 3, ago = 40.minutes)

        val snapshot = compute()

        assertFalse(snapshot.baselineKnown)
        assertEquals(listOf("Rowery", "Kuchnia"), snapshot.spots.map { it.name })
        assertTrue(snapshot.spots.all { it.expected == null && !it.hot && it.trend == SpotTrend.Unknown })
    }

    @Test
    fun twoHoursOfTheEarlierWindowAreEnoughForABaseline() {
        open(6.hours, Duration.ZERO)
        community("Kuchnia", 3, ago = 40.minutes)
        assertTrue(compute().baselineKnown)
        history.clear()
        open(3.hours + 59.minutes, Duration.ZERO)
        community("Kuchnia", 3, ago = 40.minutes)
        assertFalse(compute().baselineKnown, "an hour of the window before is not enough")
    }

    @Test
    fun aPlaceFarAboveItsUsualIsHot() {
        open(6.hours, Duration.ZERO)
        community("Rowery", 12, ago = 10.minutes)
        community("Rowery", 2, ago = 4.hours)
        community("Kuchnia", 5, ago = 10.minutes)
        community("Kuchnia", 5, ago = 4.hours)

        val spots = compute().spots.associateBy { it.name }

        val rowery = spots.getValue("Rowery")
        assertEquals(2, rowery.expected)
        assertTrue(rowery.hot)
        assertEquals(SpotTrend.Up, rowery.trend)
        val kuchnia = spots.getValue("Kuchnia")
        assertFalse(kuchnia.hot)
        assertEquals(SpotTrend.Same, kuchnia.trend)
    }

    @Test
    fun hotNeedsEnoughPostsTwiceTheUsualAndThreeAboveIt() {
        open(6.hours, Duration.ZERO)
        community("Mało", 3, ago = 10.minutes)
        community("Mało", 0, ago = 4.hours)
        community("Dwa razy", 5, ago = 10.minutes)
        community("Dwa razy", 3, ago = 4.hours)
        community("Dokładnie", 4, ago = 10.minutes)
        community("Dokładnie", 1, ago = 4.hours)
        community("Granica", 6, ago = 10.minutes)
        community("Granica", 3, ago = 4.hours)

        val spots = compute().spots.associateBy { it.name }

        assertFalse(spots.getValue("Mało").hot, "three posts is under the minimum of four")
        assertFalse(spots.getValue("Dwa razy").hot, "5 against 3 is not twice")
        assertTrue(spots.getValue("Dokładnie").hot, "4 against 1: four posts, 4x, 3 above")
        assertTrue(spots.getValue("Granica").hot, "6 against 3 is exactly twice and 3 above")
    }

    @Test
    fun theUsualIsScaledToTheTimeThePhoneWasOpenNow() {
        open(6.hours, 2.hours)
        open(2.hours, Duration.ZERO)
        community("Rowery", 9, ago = 30.minutes)
        community("Rowery", 6, ago = 4.hours)

        assertEquals(6, compute().spots.single().expected, "both windows were observed the whole time")
        history.clear()
        open(6.hours, 3.hours + 30.minutes)
        open(3.hours, 1.hours + 30.minutes)
        community("Rowery", 9, ago = 2.hours)
        community("Rowery", 5, ago = 4.hours)

        assertEquals(3, compute().spots.single().expected)
    }

    @Test
    fun aPlaceBelowTheMinimumShownIsLeftOut() {
        open(6.hours, Duration.ZERO)
        community("Cicho", 1, ago = 10.minutes)
        assertTrue(compute().spots.isEmpty())
    }

    @Test
    fun communitiesAndTagsAreListedTogetherHotFirstAndCapped() {
        open(6.hours, Duration.ZERO)
        community("A", 3, ago = 10.minutes)
        tag("rower", 8, ago = 10.minutes)
        tag("rower", 1, ago = 4.hours)
        community("B", 4, ago = 10.minutes)
        community("B", 4, ago = 4.hours)
        for (i in 1..6) community("C$i", 2, ago = 10.minutes)

        val snapshot = compute()

        assertEquals(HotSpotRules.TOP, snapshot.spots.size)
        assertEquals("rower", snapshot.spots.first().name)
        assertEquals(SpotKind.Tag, snapshot.spots.first().kind)
        assertTrue(snapshot.spots.first().hot)
    }

    @Test
    fun theOpenReportsOnThePostsOfAPlaceAreAdded() {
        open(3.hours, Duration.ZERO)
        community("Rowery", 5, ago = 10.minutes)
        tag("rower", 5, ago = 10.minutes)
        fun post(n: Int, community: String, tags: List<String>, reports: Int, ago: Duration = 20.minutes) =
            LivePost("u$n", "s$n", now - ago, "x", "t", "e", community, tags, LiveFlags(pendingReports = reports))

        val spots = compute(listOf(post(1, "Rowery", listOf("rower"), 2), post(2, "Rowery", listOf("inny"), 1), post(3, "Kuchnia", listOf("rower"), 4), post(4, "Rowery", listOf("rower"), 9, ago = 5.hours)))
            .spots.associateBy { it.name }

        assertEquals(3, spots.getValue("Rowery").reports)
        assertEquals(6, spots.getValue("rower").reports)
    }

    @Test
    fun onlyAShortWholeCleanNameIsAUsableLabel() {
        assertEquals("Rowery", HotSpots.usableLabel("  Rowery "))
        assertNull(HotSpots.usableLabel(null))
        assertNull(HotSpots.usableLabel(""))
        assertNull(HotSpots.usableLabel("   "))
        assertEquals("x".repeat(LiveHistory.MAX_LABEL), HotSpots.usableLabel("x".repeat(LiveHistory.MAX_LABEL)))
        assertNull(HotSpots.usableLabel("x".repeat(LiveHistory.MAX_LABEL + 1)))
        assertNull(HotSpots.usableLabel("ro\u0000wery"))
        assertNull(HotSpots.usableLabel("\u202Ebezpieczne"), "an unterminated right-to-left override")
        assertNull(HotSpots.usableLabel("a\u2066b"))
    }

    @Test
    fun labelsOfAMetricAreReadBackForAWindow() {
        community("Rowery", 1, ago = 10.minutes)
        community("Stare", 1, ago = 7.hours)

        assertEquals(setOf("Rowery"), history.labels(HistoryMetric.CommunityPosts, now - 3.hours, now))
        assertEquals(setOf("Stare"), history.labels(HistoryMetric.CommunityPosts, now - 8.hours, now - 6.hours))
    }
}
