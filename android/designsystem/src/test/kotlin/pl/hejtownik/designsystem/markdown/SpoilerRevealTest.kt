package pl.hejtownik.designsystem.markdown

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpoilerRevealTest {

    @Test
    fun nothingIsRevealedAtFirst() {
        assertFalse(SpoilerReveal().isRevealed("a"))
    }

    @Test
    fun aTapRevealsTheTextItWasMadeFor() {
        val reveal = SpoilerReveal()
        reveal.reveal("a")
        assertTrue(reveal.isRevealed("a"))
    }

    @Test
    fun otherTextInTheSameSlotIsNotRevealed() {

        val reveal = SpoilerReveal()
        reveal.reveal("old comment")
        assertFalse(reveal.isRevealed("new comment"))
    }

    @Test
    fun aTapAfterTheTextChangedRevealsTheNewText() {
        val reveal = SpoilerReveal()
        reveal.reveal("old")
        reveal.reveal("new")
        assertTrue(reveal.isRevealed("new"))
        assertFalse(reveal.isRevealed("old"))
    }
}
