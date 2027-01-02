package pl.hejtownik.core.livewatch.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class LiveFeedTest {

    private fun live(n: Int) = post(n).toLive(at(1000))

    private fun batch(vararg n: Int, baseline: Boolean = false, gap: Boolean = false, missed: Int = 0) =
        LiveBatch(n.map { live(it) }, at(100), baseline, gap, missed)

    @Test
    fun clearingStaffNamesKeepsTheDecisionsAndDropsOnlyWhoDecidedThem() {
        val feed = LiveFeed()
        feed.decisions(
            LiveBatch(
                listOf(
                    LiveDecision("d1", at(2), rejected = false, actions = listOf("deleted"), reason = null, moderator = "szef"),
                    LiveDecision("d2", at(1), rejected = true, actions = emptyList(), reason = null),
                ),
                at(100), baseline = false, gap = false, missedAtLeast = 0,
            ),
        )
        val revision = feed.decisions.value.revision
        feed.clearStaffNames()
        assertEquals(listOf("d1", "d2"), feed.decisions.value.items.map { it.uuid })
        assertEquals(listOf<String?>(null, null), feed.decisions.value.items.map { it.moderator })
        assertTrue(feed.decisions.value.revision > revision)
        val after = feed.decisions.value.revision
        feed.clearStaffNames()
        assertEquals(after, feed.decisions.value.revision)
    }

    @Test
    fun itemsAreNewestFirstAndBounded() {
        val feed = LiveFeed(postCapacity = 3)
        feed.posts(batch(2, 1, baseline = true))
        feed.posts(batch(4, 3))
        assertEquals(listOf("p4", "p3", "p2"), feed.posts.value.items.map { it.uuid })
    }

    @Test
    fun aKeyAlreadyHeldIsNotAddedTwice() {
        val feed = LiveFeed()
        feed.posts(batch(1, 2))
        val revision = feed.posts.value.revision
        feed.posts(batch(2))
        assertEquals(2, feed.posts.value.items.size)
        assertEquals(revision, feed.posts.value.revision)
    }

    @Test
    fun aGapIsCountedWithItsLowerBoundButNotOnTheBaseline() {
        val feed = LiveFeed()
        feed.posts(batch(1, baseline = true, gap = true, missed = 5))
        assertEquals(0, feed.posts.value.gaps)
        feed.posts(batch(2, gap = true, missed = 7))
        feed.posts(batch(3, gap = true, missed = 2))
        assertEquals(2, feed.posts.value.gaps)
        assertEquals(9, feed.posts.value.missedAtLeast)
    }

    @Test
    fun theReportsSnapshotAlsoSetsThePendingCounter() {
        val feed = LiveFeed()
        feed.reports(LiveReportsSnapshot(14, listOf(report(1).toLiveReport(at(1000))), at(9)))
        assertEquals(14, feed.reports.value.total)
        assertEquals(14, feed.counters.value.getValue(LiveCounter.PendingReports).value)
    }

    @Test
    fun clearDropsEverything() {
        val feed = LiveFeed()
        feed.posts(batch(1))
        feed.counter(LiveCounter.UsersTotal, CounterReading(5, at(1)))
        feed.clear()
        assertTrue(feed.posts.value.items.isEmpty())
        assertTrue(feed.counters.value.isEmpty())
    }

    @Test
    fun recordsPrintNoText() {
        val shown = post(1, title = "SECRET_MARKER title", body = "SECRET_MARKER body").toLive(at(1000)).toString() +
            comment(1, body = "SECRET_MARKER").toLive(at(1000)).toString() +
            ScanText("SECRET_MARKER", "SECRET_MARKER").toString()
        assertTrue("SECRET_MARKER" !in shown, shown)
    }

    @Test
    fun twoHundredFutureDatedPostsCannotKeepARealOneOutOfTheBuffer() {
        val now = at(1000)
        val far = Instant.parse("2099-01-01T00:00:00Z")
        val feed = LiveFeed(postCapacity = 200)
        feed.posts(LiveBatch((1..200).map { post(it, createdAt = far).toLive(now) }, now, baseline = true))
        assertTrue(feed.posts.value.items.all { it.at == now + 5.minutes })
        val later = now + 6.minutes
        feed.posts(LiveBatch(listOf(post(500, createdAt = later).toLive(later)), later))
        assertEquals("p500", feed.posts.value.items.first().uuid)
        assertEquals(200, feed.posts.value.items.size)
    }

    @Test
    fun aRefreshedItemReplacesTheHeldOneInPlaceAndOnlyAChangeBumpsTheRevision() {
        val feed = LiveFeed()
        feed.posts(batch(3, 2, 1, baseline = true))
        val revision = feed.posts.value.revision
        feed.posts(LiveBatch(emptyList(), at(101), refreshed = listOf(live(2))))
        assertEquals(revision, feed.posts.value.revision)
        val flagged = post(2).copy(explicitLanguage = true).toLive(at(1000))
        feed.posts(LiveBatch(emptyList(), at(102), refreshed = listOf(flagged)))
        assertEquals(listOf("p3", "p2", "p1"), feed.posts.value.items.map { it.uuid })
        assertTrue(feed.posts.value.items[1].flags.explicitLanguage)
        assertTrue(feed.posts.value.revision > revision)
    }
}
