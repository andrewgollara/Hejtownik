package pl.hejtownik.android.interact

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SnackbarControllerTest {

    private val controller = SnackbarController()

    private fun failed(target: String) = SnackbarMessage(SnackbarText.WriteFailed(WriteKind.Like, FailureReason.Network, target))

    @Test
    fun theFirstMessageIsShownAtOnce() {
        val message = failed("a")
        assertTrue(controller.show(message))
        assertSame(message, controller.current.value)
    }

    @Test
    fun laterMessagesWaitForTheOneOnScreenAndComeInOrder() {
        val a = failed("a")
        val b = failed("b")
        val c = failed("c")
        controller.show(a)
        controller.show(b)
        controller.show(c)
        assertSame(a, controller.current.value)
        controller.dismissed(a)
        assertSame(b, controller.current.value)
        controller.dismissed(b)
        assertSame(c, controller.current.value)
        controller.dismissed(c)
        assertNull(controller.current.value)
    }

    @Test
    fun theSameMessageTwiceIsShownOnce() {
        assertTrue(controller.show(failed("a")))
        assertFalse(controller.show(failed("a")), "same text, same target, while the first is on screen")
        val b = failed("b")
        controller.show(b)
        assertFalse(controller.show(failed("b")), "also while the first is only waiting")
        controller.dismissed(controller.current.value!!)
        controller.dismissed(controller.current.value!!)
        assertNull(controller.current.value, "exactly two messages were ever queued")
    }

    @Test
    fun theSameMessageMayComeAgainOnceTheFirstIsGone() {
        val first = failed("a")
        controller.show(first)
        controller.dismissed(first)
        assertTrue(controller.show(failed("a")))
        assertEquals(failed("a").key, controller.current.value!!.key)
    }

    @Test
    fun aMessageForAnotherTargetIsNotADuplicate() {
        assertTrue(controller.show(failed("a")))
        assertTrue(controller.show(failed("b")))
    }

    @Test
    fun aBurstKeepsTheNewestFewAndDropsTheOldestWaiting() {
        val capped = SnackbarController(maxQueued = 2)
        val messages = ('a'..'e').map { failed(it.toString()) }
        messages.forEach { capped.show(it) }
        val shown = mutableListOf<SnackbarMessage>()
        while (capped.current.value != null) {
            val now = capped.current.value!!
            shown += now
            capped.dismissed(now)
        }
        assertEquals(listOf("a", "d", "e"), shown.map { (it.text as SnackbarText.WriteFailed).target })
    }

    @Test
    fun dismissingAMessageThatIsNoLongerCurrentChangesNothing() {
        val a = failed("a")
        val b = failed("b")
        controller.show(a)
        controller.show(b)
        controller.dismissed(b)
        assertSame(a, controller.current.value)
        controller.dismissed(a)
        assertSame(b, controller.current.value, "the waiting one was not lost by the stale dismissal")
    }

    @Test
    fun anActionRunsExactlyOnceHoweverOftenItIsTapped() {
        var runs = 0
        val message = SnackbarMessage(SnackbarText.FavoriteChanged(added = true, slug = "a"), SnackbarAction(SnackbarActionLabel.Undo) { runs++ })
        controller.show(message)
        assertTrue(controller.performAction(message))
        assertFalse(controller.performAction(message))
        assertFalse(controller.performAction(message))
        assertEquals(1, runs)
    }

    @Test
    fun performingTheActionDismissesTheMessageFirstSoTheActionMayShowAnotherOne() {
        val follow = failed("follow")
        val undo = SnackbarMessage(
            SnackbarText.FavoriteChanged(added = true, slug = "a"),
            SnackbarAction(SnackbarActionLabel.Undo) { controller.show(follow) },
        )
        controller.show(undo)
        controller.performAction(undo)
        assertSame(follow, controller.current.value, "the message the action raised is shown, the performed one is gone")
    }

    @Test
    fun aMessageWithoutAnActionHasNothingToPerform() {
        val message = failed("a")
        controller.show(message)
        assertFalse(controller.performAction(message))
    }

    @Test
    fun aMessageKeyNamesTheSortOfMessageAndItsTarget() {
        assertEquals(failed("a").key, failed("a").key)
        assertFalse(failed("a").key == failed("b").key)
        assertFalse(
            SnackbarMessage(SnackbarText.FavoriteChanged(true, "a")).key == SnackbarMessage(SnackbarText.FavoriteChanged(false, "a")).key,
            "adding and removing are two different messages",
        )
    }

    @Test
    fun withdrawingTheMessageOnScreenShowsTheNextOne() {
        val a = failed("a")
        val b = failed("b")
        controller.show(a)
        controller.show(b)
        controller.withdraw(a)
        assertSame(b, controller.current.value)
    }

    @Test
    fun withdrawingAWaitingMessageMeansItNeverShows() {
        val a = failed("a")
        val b = failed("b")
        val c = failed("c")
        controller.show(a)
        controller.show(b)
        controller.show(c)
        controller.withdraw(b)
        controller.dismissed(a)
        assertSame(c, controller.current.value, "b was taken back before its turn")
        controller.dismissed(c)
        assertNull(controller.current.value)
    }

    @Test
    fun withdrawingAMessageThatIsNotThereChangesNothing() {
        val a = failed("a")
        controller.show(a)
        controller.withdraw(failed("a"))
        assertSame(a, controller.current.value, "another message with the same key is not this message")
        controller.withdraw(a)
        assertNull(controller.current.value)
        controller.withdraw(a)
        assertNull(controller.current.value)
    }

    @Test
    fun aWithdrawnMessageCanBeShownAgainWithItsKey() {
        val a = failed("a")
        controller.show(a)
        controller.withdraw(a)
        assertTrue(controller.show(failed("a")), "the key is free again")
    }
}
