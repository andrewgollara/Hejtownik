package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.source.LiveFlags
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.StreamState
import kotlin.time.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class HotRecorderTest {
    private val now: Instant = TestEpoch + 1_000.minutes
    private val clock = object : Clock {
        override fun now(): Instant = this@HotRecorderTest.now
    }
    private val history = LiveHistory(clock)

    private fun post(n: Int, ago: kotlin.time.Duration, community: String? = "Rowery", tags: List<String> = listOf("rower", "trasa"), author: String = "demo_a") =
        LivePost("u$n", "s$n", now - ago, author, "Tytuł $n", "Opis $n", community, tags, LiveFlags())

    private fun state(vararg posts: LivePost) = StreamState(items = posts.sortedByDescending { it.at }, updatedAt = now, revision = 1)

    private fun labelled(metric: HistoryMetric): Map<String, Int> =
        history.snapshot().fine.filter { it.metric == metric.id }.groupBy { it.label!! }.mapValues { (_, cells) -> cells.sumOf { it.value } }

    @Test
    fun theFirstReadWritesTheCommunityAndTagCountsOfTheBucketsItCovers() {
        val recorder = PulseRecorder(history, clock)
        recorder.onPosts(state(post(1, 10.minutes), post(2, 20.minutes), post(3, 30.minutes, community = "Kuchnia", tags = listOf("przepis"))))

        assertEquals(mapOf("Rowery" to 2, "Kuchnia" to 1), labelled(HistoryMetric.CommunityPosts))
        assertEquals(mapOf("rower" to 2, "trasa" to 2, "przepis" to 1), labelled(HistoryMetric.TagPosts))
    }

    @Test
    fun aRestartOverTheSameHistoryNeverCountsAPostTwice() {
        PulseRecorder(history, clock).onPosts(state(post(1, 10.minutes), post(2, 20.minutes)))
        PulseRecorder(history, clock).onPosts(state(post(1, 10.minutes), post(2, 20.minutes)))

        assertEquals(mapOf("Rowery" to 2), labelled(HistoryMetric.CommunityPosts))
        assertEquals(mapOf("rower" to 2, "trasa" to 2), labelled(HistoryMetric.TagPosts))
    }

    @Test
    fun aLaterPostIsCountedOnceInTheBucketOfItsOwnTime() {
        val recorder = PulseRecorder(history, clock)
        recorder.onPosts(state(post(1, 10.minutes)))
        val second = state(post(2, 2.minutes), post(1, 10.minutes))
        recorder.onPosts(second)
        recorder.onPosts(second)

        assertEquals(mapOf("Rowery" to 2), labelled(HistoryMetric.CommunityPosts))
        assertEquals(mapOf("rower" to 2, "trasa" to 2), labelled(HistoryMetric.TagPosts))
    }

    @Test
    fun aPostWithoutAPlaceCountsInNoPlace() {
        PulseRecorder(history, clock).onPosts(state(post(1, 10.minutes, community = null, tags = emptyList()), post(2, 15.minutes, community = "  ", tags = listOf(" "))))

        assertEquals(emptyMap(), labelled(HistoryMetric.CommunityPosts))
        assertEquals(emptyMap(), labelled(HistoryMetric.TagPosts))
        assertEquals(2, history.series(HistoryMetric.Posts, window = 1.hours).sumOf { it.value ?: 0 })
    }

    @Test
    fun aNameCutAtTheLimitOfAStoredNameIsNotKept() {
        val longTag = "t".repeat(64)
        val wholeTag = "t".repeat(63)
        PulseRecorder(history, clock).onPosts(state(post(1, 10.minutes, tags = listOf(longTag, wholeTag))))

        assertEquals(setOf(wholeTag), labelled(HistoryMetric.TagPosts).keys)
    }

    @Test
    fun aTagRepeatedOnAPostCountsOnce() {
        PulseRecorder(history, clock).onPosts(state(post(1, 10.minutes, tags = listOf("rower", "rower"))))

        assertEquals(mapOf("rower" to 1), labelled(HistoryMetric.TagPosts))
    }

    @Test
    fun noAuthorTitleOrTextEverReachesTheHistory() {
        val recorder = PulseRecorder(history, clock)
        recorder.onPosts(state(post(1, 10.minutes, author = "demo_tajny_autor")))
        recorder.onPosts(state(post(2, 1.minutes, author = "demo_inny_autor"), post(1, 10.minutes, author = "demo_tajny_autor")))

        val everything = history.snapshot().fine + history.snapshot().hourly + history.snapshot().coarse
        assertTrue(everything.all { it.label == null || it.label in setOf("Rowery", "rower", "trasa") })
        assertTrue(everything.none { "autor" in it.toString() || "Tytuł" in it.toString() || "Opis" in it.toString() })
    }
}
