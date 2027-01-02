package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.source.LiveBatch
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveFeed
import pl.hejtownik.core.livewatch.source.LiveFlags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class HotMetricsTest {
    private val now: Instant = TestEpoch + 1_000.minutes

    private fun comment(n: Int, slug: String, ago: kotlin.time.Duration) =
        LiveComment("c$n", slug, now - ago, "demo_$n", null, "tekst", LiveFlags())

    private fun feed(vararg comments: LiveComment, capacity: Int = 400): LiveFeed =
        LiveFeed(commentCapacity = capacity).also { it.comments(LiveBatch(comments.sortedByDescending { c -> c.at }, now, baseline = true)) }

    @Test
    fun threadsReadTheCommentStreamOfTheFeed() {
        val comments = (1..9).map { comment(it, "wpis-a", 2.minutes) }.toTypedArray()

        val snapshot = HotMetrics.threads(feed(*comments), commentsCompleteFrom = now - 60.minutes, now = now)

        assertEquals(listOf("wpis-a"), snapshot.threads.map { it.slug })
        assertFalse(snapshot.atLeast)
    }

    @Test
    fun beforeTheFirstReadTheCountsAreAFloor() {
        val snapshot = HotMetrics.threads(LiveFeed(), commentsCompleteFrom = null, now = now)

        assertTrue(snapshot.threads.isEmpty())
        assertTrue(snapshot.atLeast)
    }

    @Test
    fun aFullFeedReachesBackOnlyAsFarAsItsOldestComment() {
        val capacity = PulseLimits.COMMENT_CAPACITY
        val full = (1..capacity).map { comment(it, "wpis-${it % 3}", it.seconds) }.toTypedArray()
        val notFull = full.take(capacity - 1).toTypedArray()

        val cut = HotMetrics.threads(feed(*full, capacity = capacity), commentsCompleteFrom = now - 120.minutes, now = now)
        val whole = HotMetrics.threads(feed(*notFull, capacity = capacity), commentsCompleteFrom = now - 120.minutes, now = now)


        assertTrue(cut.atLeast)
        assertFalse(whole.atLeast)
    }
}
