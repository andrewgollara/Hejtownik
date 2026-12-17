package pl.hejtownik.android.tinder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TinderStateTest {

    private fun record(name: String, at: Long = 0) = MatchRecord(name, null, "Gwiazdor", listOf("rower"), at)

    @Test
    fun swipesKeepTheirOrderAndSplitIntoMatchesAndPasses() {
        val state = TinderState(account = "kasia")
            .withSwipe("anna", SwipeDecision.Match)
            .withSwipe("bartek", SwipeDecision.Pass)
            .withSwipe("celina", SwipeDecision.Match)
        assertEquals(listOf("anna", "bartek", "celina"), state.swipes.map { it.username })
        assertEquals(listOf("anna", "celina"), state.matchNames)
        assertEquals(listOf("bartek"), state.passes)
    }

    @Test
    fun aPersonIsCountedOnceAndTheLatestDecisionWinsAtTheEnd() {
        val state = TinderState().withSwipe("Anna", SwipeDecision.Pass).withSwipe("bartek", SwipeDecision.Pass).withSwipe("anna", SwipeDecision.Match)
        assertEquals(listOf("bartek", "anna"), state.swipes.map { it.username })
        assertEquals(listOf("anna"), state.matchNames)
    }

    @Test
    fun undoTakesBackTheLastSwipeAndItsMatch() {
        val state = TinderState().withSwipe("anna", SwipeDecision.Match).withMatch(record("anna")).withSwipe("bartek", SwipeDecision.Match).withMatch(record("bartek"))
        val undone = state.withoutLastSwipe()
        assertEquals(listOf("anna"), undone.matches.map { it.username })
        assertEquals(listOf("anna"), undone.matchNames)
        assertNull(TinderState().withoutLastSwipe().lastSwipe)
        val empty = TinderState(account = "kasia")
        assertSame(empty, empty.withoutLastSwipe())
    }

    @Test
    fun theListsAreBoundedAndTheOldestGoFirst() {
        var state = TinderState()
        repeat(TinderState.MAX_SWIPES + 5) { state = state.withSwipe("u$it", SwipeDecision.Pass) }
        assertEquals(TinderState.MAX_SWIPES, state.swipes.size)
        assertEquals("u5", state.swipes.first().username)
        repeat(TinderState.MAX_MATCHES + 3) { state = state.withMatch(record("m$it")) }
        assertEquals(TinderState.MAX_MATCHES, state.matches.size)
        assertEquals("m3", state.matches.first().username)
        repeat(TinderState.MAX_EXCLUDED + 2) { state = state.withExcludedWord("w$it") }
        assertEquals(TinderState.MAX_EXCLUDED, state.excludedWords.size)
        assertEquals("w2", state.excludedWords.first())
    }

    @Test
    fun matchesExpireAfterNinetyDaysAndTakeTheirSwipeWithThem() {
        val day = 24L * 60 * 60 * 1000
        val state = TinderState().withSwipe("old", SwipeDecision.Match).withMatch(record("old", at = 0))
            .withSwipe("new", SwipeDecision.Match).withMatch(record("new", at = 80 * day))
            .withSwipe("bartek", SwipeDecision.Pass)
        val swept = state.withoutExpiredMatches(91 * day)
        assertEquals(listOf("new"), swept.matches.map { it.username })
        assertEquals(listOf("new", "bartek"), swept.swipes.map { it.username }, "a pass is not a match and stays")
        assertSame(swept, swept.withoutExpiredMatches(91 * day))
    }

    @Test
    fun theDeckIsOnOnlyWithTheSwitchAndTheCurrentConsent() {
        assertFalse(TinderState().active)
        assertFalse(TinderState(enabled = true).active, "the switch without a consent is off")
        assertFalse(TinderState(enabled = true, consentVersion = TinderConsent.CURRENT_VERSION - 1).active)
        assertFalse(TinderState(enabled = false, consentVersion = TinderConsent.CURRENT_VERSION).active)
        assertTrue(TinderState(enabled = true, consentVersion = TinderConsent.CURRENT_VERSION).active)
        assertFalse(TinderState(enabled = true, consentVersion = TinderConsent.CURRENT_VERSION + 1).active, "a newer consent text than this build knows is not agreed to")
    }

    @Test
    fun aWipeKeepsTheSwitchAndTheConsentButNoDecisionMatchOrWord() {
        val state = TinderState("kasia", true, TinderConsent.CURRENT_VERSION).withSwipe("anna", SwipeDecision.Match).withMatch(record("anna")).withExcludedWord("kot")
        assertTrue(state.hasData)
        val wiped = state.withoutData()
        assertFalse(wiped.hasData)
        assertTrue(wiped.active)
        assertEquals("kasia", wiped.account)
    }

    @Test
    fun forgettingAPersonTakesTheDecisionAndTheMatch() {
        val state = TinderState().withSwipe("anna", SwipeDecision.Match).withMatch(record("anna")).withSwipe("bartek", SwipeDecision.Match).withMatch(record("bartek")).withoutPerson("ANNA")
        assertEquals(listOf("bartek"), state.matches.map { it.username })
        assertEquals(listOf("bartek"), state.swipes.map { it.username })
    }

    @Test
    fun startingTheRejectedAgainKeepsTheMatches() {
        val state = TinderState().withSwipe("anna", SwipeDecision.Match).withSwipe("bartek", SwipeDecision.Pass).withoutPasses()
        assertEquals(listOf("anna"), state.matchNames)
        assertTrue(state.passes.isEmpty())
    }

    @Test
    fun aStateBelongsToOneAccountAndAnotherAccountStartsEmpty() {
        val state = TinderState(account = "kasia", enabled = true, consentVersion = 1).withSwipe("anna", SwipeDecision.Match)
        assertSame(state, state.forAccount("KASIA"))
        assertEquals(TinderState(account = "ola"), state.forAccount("ola"))
        assertEquals(TinderState(account = null), state.forAccount(null))
    }

    @Test
    fun printingNeverShowsNamesOrWords() {
        val text = TinderState(account = "kasia").withSwipe("anna_secret", SwipeDecision.Match).withMatch(MatchRecord("anna_secret", null, "Gwiazdor", listOf("tajne"), 0)).withExcludedWord("sekret").toString() +
            record("anna_secret").toString()
        assertFalse("anna_secret" in text || "kasia" in text || "tajne" in text || "sekret" in text, text)
    }
}
