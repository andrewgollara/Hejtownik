package pl.hejtownik.android.media

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiveEmbedsTest {

    @Test
    fun theFirstEmbedMayWipeWhatAnEarlierOneLeft() {
        assertTrue(LiveEmbeds().opened())
    }

    @Test
    fun aSecondEmbedStartingBeforeTheFirstIsGoneDoesNotWipe() {
        val live = LiveEmbeds()
        assertTrue(live.opened())
        assertFalse(live.opened(), "the first one is still alive")
    }

    @Test
    fun theWipeAfterADiscardWaitsForTheLastEmbed() {
        val live = LiveEmbeds()
        live.opened()
        live.opened()
        assertFalse(live.closed(), "one is still alive")
        assertTrue(live.closed(), "now none is")
    }

    @Test
    fun aLoneEmbedWipesWhenItGoes() {
        val live = LiveEmbeds()
        live.opened()
        assertTrue(live.closed())
    }

    @Test
    fun aSurplusDiscardNeverGoesNegative() {
        val live = LiveEmbeds()
        assertTrue(live.closed())
        assertTrue(live.closed())
        assertTrue(live.opened(), "and the next embed is alone again")
    }

    @Test
    fun theSwitchFromOneEmbedToAnotherKeepsTheNewOnesState() {

        val live = LiveEmbeds()
        assertTrue(live.opened())
        assertFalse(live.opened())
        assertFalse(live.closed(), "the old one goes, the new one lives on: no wipe")
        assertTrue(live.closed())
    }

    @Test
    fun anEmbedThatFailedToStartGivesItsCountBackSoTheNextOneIsAloneAgain() {

        val live = LiveEmbeds()
        assertTrue(live.opened())
        assertTrue(live.closed(), "given back: no embed is alive, the state may be wiped")
        assertTrue(live.opened(), "the next embed is alone again")
    }
}
