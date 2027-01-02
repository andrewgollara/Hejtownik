package pl.hejtownik.core.livewatch.hot

import pl.hejtownik.core.livewatch.TestEpoch
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveFlags
import pl.hejtownik.core.livewatch.source.LivePost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class HotThreadsTest {
    private val now: Instant = TestEpoch + 1_000.minutes
    private val longAgo: Instant = now - 3.minutes * 60

    private fun comment(
        n: Int,
        slug: String? = "wpis-a",
        ago: kotlin.time.Duration = 2.minutes,
        author: String = "autor_$n",
        title: String? = null,
        flags: LiveFlags = LiveFlags(),
    ) = LiveComment("c$n", slug, now - ago, author, title, "tekst", flags)

    private fun post(slug: String, title: String) = LivePost("u-$slug", slug, now - 30.minutes, "x", title, "", null, emptyList(), LiveFlags())

    private fun compute(comments: List<LiveComment>, posts: List<LivePost> = emptyList(), reach: Instant? = longAgo, overflowed: Boolean = false) =
        HotThreads.compute(comments, posts, now, reach, overflowed)

    @Test
    fun theConstantsAreTheSpecThresholds() {
        assertEquals(15.minutes, HotThreadRules.WINDOW)
        assertEquals(8, HotThreadRules.MIN_COMMENTS)
        assertEquals(4, HotThreadRules.MIN_AUTHORS)
        assertEquals(2, HotThreadRules.HOT_FACTOR)
        assertEquals(4, HotThreadRules.BURNING_FACTOR)
    }

    @Test
    fun aThreadNeedsEightCommentsOrFourAuthorsInTheWindow() {
        val sevenByThree = (1..7).map { comment(it, author = "autor_${it % 3}") }
        assertTrue(compute(sevenByThree).threads.isEmpty(), "7 comments by 3 people is below both thresholds")
        val eightByThree = (1..8).map { comment(it, author = "autor_${it % 3}") }
        assertEquals(1, compute(eightByThree).threads.size)
        val fourAuthors = (1..4).map { comment(it) }
        assertEquals(1, compute(fourAuthors).threads.size, "four distinct authors are enough")
        val threeAuthors = (1..3).map { comment(it) }
        assertTrue(compute(threeAuthors).threads.isEmpty())
    }

    @Test
    fun authorsAreCountedWithoutRegardToCase() {
        val comments = listOf("Ala", "ala", "ALA", "Bob", "bob", "Cezary").mapIndexed { i, a -> comment(i, author = a) }
        assertTrue(compute(comments).threads.isEmpty(), "three people, six comments")
    }

    @Test
    fun onlyTheLastQuarterOfAnHourCounts() {
        val inside = (1..4).map { comment(it, ago = 14.minutes + 50.seconds) }
        assertEquals(1, compute(inside).threads.size)
        val outside = (1..4).map { comment(it, ago = 15.minutes + 1.seconds) }
        assertTrue(compute(outside).threads.isEmpty())
    }

    @Test
    fun heatIsHowManyTimesOverTheEntryThreshold() {
        assertNull(HotThreads.heatOf(7, 3))
        assertEquals(Heat.Warming, HotThreads.heatOf(8, 1))
        assertEquals(Heat.Warming, HotThreads.heatOf(15, 7))
        assertEquals(Heat.Hot, HotThreads.heatOf(16, 1))
        assertEquals(Heat.Hot, HotThreads.heatOf(1, 8))
        assertEquals(Heat.Burning, HotThreads.heatOf(32, 1))
        assertEquals(Heat.Burning, HotThreads.heatOf(5, 16))
    }

    @Test
    fun threadsAreOrderedHottestFirstThenByCommentsAndCappedAtFive() {
        val comments = buildList {
            repeat(30) { add(comment(it, slug = "burning", author = "a$it")) }
            repeat(9) { add(comment(100 + it, slug = "warm-1", author = "b$it")) }
            repeat(12) { add(comment(200 + it, slug = "warm-2", author = "c$it")) }
            for (i in 0 until 4) repeat(8) { add(comment(300 + i * 10 + it, slug = "t$i", author = "d$it")) }
        }
        val threads = compute(comments).threads
        assertEquals(5, threads.size)
        assertEquals(listOf("burning", "warm-2", "warm-1"), threads.take(3).map { it.slug })
        assertEquals(Heat.Burning, threads.first().heat)
    }

    @Test
    fun theTitleComesFromTheCommentOrElseFromThePostStream() {
        val comments = (1..8).map { comment(it, slug = "wpis-a") } + (21..28).map { comment(it, slug = "wpis-b", title = "Tytuł z komentarza") }
        val threads = compute(comments, listOf(post("wpis-a", "Tytuł z wpisu"), post("wpis-b", "Inny"))).threads.associateBy { it.slug }
        assertEquals("Tytuł z wpisu", threads.getValue("wpis-a").title)
        assertEquals("Tytuł z komentarza", threads.getValue("wpis-b").title)
        assertNull(compute((1..8).map { comment(it) }).threads.single().title)
    }

    @Test
    fun explicitWordsAndOpenReportsAreSummed() {
        val comments = (1..8).map { comment(it, flags = LiveFlags(explicitLanguage = it <= 3, pendingReports = if (it == 1) 2 else 0)) }
        val thread = compute(comments).threads.single()
        assertEquals(3, thread.explicit)
        assertEquals(37, thread.explicitPercent)
        assertEquals(2, thread.reports)
    }

    @Test
    fun aCommentWithoutAPostCannotBeOpenedAndIsNotCounted() {
        val comments = (1..10).map { comment(it, slug = null) }
        assertTrue(compute(comments).threads.isEmpty())
    }

    @Test
    fun theQuarterBeforeShowsWhetherAThreadIsRisingButOnlyWhenTheFeedReachedBack() {
        val comments = (1..8).map { comment(it, ago = 3.minutes) } + (11..13).map { comment(it, ago = 20.minutes) }
        assertEquals(3, compute(comments, reach = now - 40.minutes).threads.single().previous)
        assertNull(compute(comments, reach = now - 20.minutes).threads.single().previous, "the feed only reaches back 20 minutes: no quarter before is known")
        assertNull(compute(comments, reach = now - 40.minutes, overflowed = true).threads.single().previous, "a page that overflowed hides some of it")
    }

    @Test
    fun theCountsAreAFloorUntilTheFeedReachesBackAWholeWindow() {
        val comments = (1..8).map { comment(it) }
        assertTrue(compute(comments, reach = now - 10.minutes).atLeast)
        assertFalse(compute(comments, reach = now - 15.minutes).atLeast)
        assertTrue(compute(comments, reach = null).atLeast)
        assertTrue(compute(comments, overflowed = true).atLeast)
    }

    @Test
    fun nothingPrintsTheTextsOrTheTitle() {
        val thread = compute((1..8).map { comment(it, title = "Tajny tytuł") }).threads.single()
        assertFalse("Tajny" in thread.toString() || "wpis-a" in thread.toString())
    }
}
