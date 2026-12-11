package pl.hejtownik.android.tinder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TinderStateTest {

    private fun card(name: String) = TinderCard(username = name, name = name, rank = null, avatarUrl = null, snippet = "tekst $name")

    @Test
    fun swipesKeepTheirOrderAndSplitIntoMatchesAndPasses() {
        val state = TinderState(account = "kasia")
            .withSwipe("anna", SwipeDecision.Match)
            .withSwipe("bartek", SwipeDecision.Pass)
            .withSwipe("celina", SwipeDecision.Match)
        assertEquals(listOf("anna", "bartek", "celina"), state.swipes.map { it.username })
        assertEquals(listOf("anna", "celina"), state.matches)
        assertEquals(listOf("bartek"), state.passes)
    }

    @Test
    fun aPersonIsCountedOnceAndTheLatestDecisionWinsAtTheEnd() {
        val state = TinderState()
            .withSwipe("Anna", SwipeDecision.Pass)
            .withSwipe("bartek", SwipeDecision.Pass)
            .withSwipe("anna", SwipeDecision.Match)
        assertEquals(listOf("bartek", "anna"), state.swipes.map { it.username })
        assertEquals(listOf("anna"), state.matches)
        assertTrue(state.passes == listOf("bartek"))
    }

    @Test
    fun undoTakesBackTheLastSwipeOnly() {
        val state = TinderState().withSwipe("anna", SwipeDecision.Match).withSwipe("bartek", SwipeDecision.Pass)
        assertEquals(Swipe("bartek", SwipeDecision.Pass), state.lastSwipe)
        val undone = state.withoutLastSwipe()
        assertEquals(listOf("anna"), undone.matches)
        assertTrue(undone.passes.isEmpty())
        assertNull(undone.withoutLastSwipe().lastSwipe)
    }

    @Test
    fun undoOfNothingChangesNothing() {
        val empty = TinderState(account = "kasia")
        assertSame(empty, empty.withoutLastSwipe())
    }

    @Test
    fun theListOfSwipesIsBoundedAndTheOldestGoFirst() {
        var state = TinderState()
        repeat(TinderState.MAX_SWIPES + 5) { state = state.withSwipe("u$it", SwipeDecision.Pass) }
        assertEquals(TinderState.MAX_SWIPES, state.swipes.size)
        assertEquals("u5", state.swipes.first().username)
        assertEquals("u${TinderState.MAX_SWIPES + 4}", state.swipes.last().username)
    }

    @Test
    fun startingTheRejectedAgainKeepsTheMatches() {
        val state = TinderState().withSwipe("anna", SwipeDecision.Match).withSwipe("bartek", SwipeDecision.Pass).withoutPasses()
        assertEquals(listOf("anna"), state.matches)
        assertTrue(state.passes.isEmpty())
    }

    @Test
    fun forgettingAMatchTakesOnlyThatPersonOut() {
        val state = TinderState().withSwipe("anna", SwipeDecision.Match).withSwipe("bartek", SwipeDecision.Match).withoutSwipe("ANNA")
        assertEquals(listOf("bartek"), state.matches)
    }

    @Test
    fun aStateBelongsToOneAccountAndAnotherAccountStartsEmpty() {
        val state = TinderState(account = "kasia").withSwipe("anna", SwipeDecision.Match)
        assertSame(state, state.forAccount("KASIA"))
        assertEquals(TinderState(account = "ola"), state.forAccount("ola"))
        assertEquals(TinderState(account = null), state.forAccount(null))
    }

    @Test
    fun printingAStateNeverShowsNames() {
        val text = TinderState(account = "kasia").withSwipe("anna_secret", SwipeDecision.Match).toString()
        assertFalse("anna_secret" in text || "kasia" in text, text)
    }

    @Test
    fun theDeckLeavesOutWhoWasSwipedKeepsTheOrderAndDropsDoubles() {
        val state = TinderState().withSwipe("bartek", SwipeDecision.Pass)
        val deck = TinderDeck.remaining(listOf(card("anna"), card("bartek"), card("Anna"), card("celina")), state)
        assertEquals(listOf("anna", "celina"), deck.map { it.username })
    }

    @Test
    fun theCardTakenBackComesFirst() {
        val deck = TinderDeck.remaining(listOf(card("anna"), card("bartek"), card("celina")), TinderState(), front = "celina")
        assertEquals(listOf("celina", "anna", "bartek"), deck.map { it.username })
        assertEquals(listOf("anna", "bartek", "celina"), TinderDeck.remaining(listOf(card("anna"), card("bartek"), card("celina")), TinderState(), front = "zofia").map { it.username })
    }

    @Test
    fun aCardNeverPrintsItsSnippetOrName() {
        val text = card("anna_secret").toString()
        assertFalse("anna_secret" in text || "tekst" in text, text)
    }
}
