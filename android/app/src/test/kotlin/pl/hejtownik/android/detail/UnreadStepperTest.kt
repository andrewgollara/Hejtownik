package pl.hejtownik.android.detail

import pl.hejtownik.designsystem.component.CommentUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UnreadStepperTest {

    @Test
    fun nextGoesThroughTheStepsInOrderAndCountsDown() {
        val walk = UnreadStepper(listOf("a", "b", "c"))
        assertEquals(UnreadBarUi(total = 3, remaining = 3, position = 0, canGoBack = false), walk.bar())
        assertEquals("a", walk.next())
        walk.visit("a")
        assertEquals(UnreadBarUi(3, 2, 1, canGoBack = false), walk.bar())
        assertEquals("b", walk.next())
        walk.visit("b")
        assertEquals(UnreadBarUi(3, 1, 2, canGoBack = true), walk.bar())
        assertEquals("c", walk.next())
        walk.visit("c")
        assertNull(walk.bar(), "nothing left: the bar is gone")
        assertNull(walk.next())
    }

    @Test
    fun nextSkipsVisitedStepsAndWrapsAround() {
        val walk = UnreadStepper(listOf("a", "b", "c"))
        walk.visit("c")
        assertEquals("a", walk.next(), "wraps to the start")
        walk.visit("a")
        assertEquals("b", walk.next())
        walk.visit("b")
        assertNull(walk.next())
    }

    @Test
    fun previousGoesBackOneStepAndNeverUnvisits() {
        val walk = UnreadStepper(listOf("a", "b", "c"))
        assertNull(walk.previous())
        walk.visit("a")
        walk.visit("b")
        assertEquals("a", walk.previous())
        walk.visit("a")
        assertNull(walk.previous())
        assertEquals(1, walk.remaining, "going back changed nothing about what is still new")
        assertEquals("c", walk.next(), "next skips the visited b")
    }

    @Test
    fun anUnknownCommentIsNotAStepAndAnEmptyWalkHasNoBar() {
        val walk = UnreadStepper(listOf("a"))
        walk.visit("zzz")
        assertEquals(1, walk.remaining)
        assertNull(UnreadStepper(emptyList()).bar())
        assertNull(UnreadStepper(emptyList()).next())
    }

    @Test
    fun aStepThatWasNotFoundKeepsTheBarEvenWhenNothingIsLeft() {
        val walk = UnreadStepper(listOf("a"))
        walk.visit("a")
        assertNull(walk.bar())
        assertTrue(walk.bar(notFound = true)!!.notFound)
    }

    private fun comment(id: String, vararg replies: CommentUi) = CommentUi(
        id = id, authorName = "kasia", authorAvatarUrl = null, timeLabel = "", contentMarkdown = "", likeCount = 0, liked = false, depth = 0, replies = replies.toList(),
    )

    @Test
    fun ancestorsAreTheCommentsAboveInTheThreadOrNullWhenAbsent() {
        val tree = listOf(comment("1", comment("1a", comment("1a1"))), comment("2"))
        assertEquals(emptyList(), ancestorsOf(tree, "2"))
        assertEquals(listOf("1"), ancestorsOf(tree, "1a"))
        assertEquals(listOf("1", "1a"), ancestorsOf(tree, "1a1"))
        assertNull(ancestorsOf(tree, "nope"))
    }
}
