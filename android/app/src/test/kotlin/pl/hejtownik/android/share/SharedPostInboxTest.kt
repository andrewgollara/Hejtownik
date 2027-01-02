package pl.hejtownik.android.share

import pl.hejtownik.core.share.SharedPost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedPostInboxTest {

    private val text = SharedPost.Text("Ala ma kota")

    @Test
    fun aNewInboxHoldsNothing() {
        assertNull(SharedPostInbox().pending.value)
    }

    @Test
    fun anOfferedPostIsHeldUntilTheEditorTakesItAndThenGone() {
        val inbox = SharedPostInbox()
        inbox.offer(text)
        val held = inbox.pending.value
        assertEquals(text, held?.post)
        assertEquals(text, inbox.take(held!!.token))
        assertNull(inbox.pending.value)
        assertNull(inbox.take(held.token), "consumed once")
    }

    @Test
    fun aTokenThatIsNotTheHeldOneTakesNothingAndLeavesThePostWhereItIs() {
        val inbox = SharedPostInbox()
        inbox.offer(text)
        val held = inbox.pending.value!!
        assertNull(inbox.take(held.token + 1))
        assertNull(inbox.take(-1))
        assertEquals(text, inbox.pending.value?.post)
    }

    @Test
    fun aNewerShareReplacesTheOlderOneUnreadAndGetsItsOwnToken() {
        val inbox = SharedPostInbox()
        inbox.offer(text)
        val first = inbox.pending.value!!.token
        val second = SharedPost.Link("https://example.org/a", "Tytuł")
        inbox.offer(second)
        val held = inbox.pending.value!!
        assertNotEquals(first, held.token)
        assertNull(inbox.take(first))
        assertEquals(second, inbox.take(held.token))
    }

    @Test
    fun clearingDropsWhatWaits() {
        val inbox = SharedPostInbox()
        inbox.offer(text)
        val token = inbox.pending.value!!.token
        inbox.clear()
        assertNull(inbox.pending.value)
        assertNull(inbox.take(token))
    }

    @Test
    fun theLoginIsAskedForOncePerShare() {
        val inbox = SharedPostInbox()
        inbox.offer(text)
        assertFalse(inbox.pending.value!!.loginAsked)
        inbox.markLoginAsked()
        assertTrue(inbox.pending.value!!.loginAsked)
        inbox.offer(text)
        assertFalse(inbox.pending.value!!.loginAsked, "a new share asks again")
    }

    @Test
    fun markingTheLoginOfNothingDoesNothing() {
        val inbox = SharedPostInbox()
        inbox.markLoginAsked()
        assertNull(inbox.pending.value)
    }

    @Test
    fun whatIsPrintedNeverHoldsTheSharedText() {
        val inbox = SharedPostInbox()
        inbox.offer(SharedPost.Text("sekret"))
        assertFalse("sekret" in inbox.pending.value.toString())
        assertFalse("sekret" in SharedPostToken(3).toString().plus(inbox.toString()))
    }

    @Test
    fun anEditorThatTookItsShareIsUntouchedUntilItSaysOtherwise() {
        val inbox = SharedPostInbox()
        inbox.offer(text)
        val token = inbox.pending.value!!.token
        assertEquals(emptySet(), inbox.untouched())
        inbox.take(token)
        assertEquals(setOf(token), inbox.untouched())
        inbox.markSettled(token)
        assertEquals(emptySet(), inbox.untouched())
    }

    @Test
    fun aTakeThatFindsNothingMarksNothingUntouched() {
        val inbox = SharedPostInbox()
        inbox.offer(text)
        inbox.take(-1)
        assertEquals(emptySet(), inbox.untouched())
    }

    @Test
    fun clearingForgetsTheUntouchedEditorsToo() {
        val inbox = SharedPostInbox()
        inbox.offer(text)
        inbox.take(inbox.pending.value!!.token)
        inbox.clear()
        assertEquals(emptySet(), inbox.untouched())
    }
}
