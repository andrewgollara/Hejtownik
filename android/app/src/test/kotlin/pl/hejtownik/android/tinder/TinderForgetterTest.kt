package pl.hejtownik.android.tinder

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.CachedCandidate
import pl.hejtownik.core.repo.CachedViewer
import pl.hejtownik.core.words.StemCount
import pl.hejtownik.core.words.WordProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val stems = mapOf("rower" to StemCount(3, "rower"))

internal suspend fun filledWords(): MemoryWordCacheStore = MemoryWordCacheStore().also {
    it.saveViewer(CachedViewer(WordProfile(stems, 200, 3), 0, false, emptyList(), emptyList()))
    it.saveCandidates(listOf(CachedCandidate("anna", "Gwiazdor", null, 0, 90, stems)))
}

internal val onState = TinderState("kasia", enabled = true, consentVersion = TinderConsent.CURRENT_VERSION)

@OptIn(ExperimentalCoroutinesApi::class)
class TinderForgetterTest {

    private val dispatcher = StandardTestDispatcher()
    private val store = MemoryTinderStore(onState.withSwipe("anna", SwipeDecision.Match))

    private fun forgetter(scope: CoroutineScope, session: SessionManager, words: WordCacheStore) = TinderForgetter(session, store, words, scope).also { it.start() }

    @Test
    fun aLogoutForgetsTheDecisionsTheSwitchAndTheWords() = runTest(dispatcher) {
        val session = loggedInSession(dispatcher)
        val words = filledWords()
        forgetter(backgroundScope, session, words)
        runCurrent()
        assertEquals(listOf("anna"), store.state.value.matchNames, "still logged in: kept")
        session.logout()
        runCurrent()
        assertEquals(TinderState(), store.state.value)
        assertTrue(words.isEmpty())
    }

    @Test
    fun aStartWithNobodyLoggedInForgetsWhatAnEndedSessionLeft() = runTest(dispatcher) {
        val words = filledWords()
        forgetter(backgroundScope, guestSession(dispatcher), words)
        runCurrent()
        assertEquals(TinderState(), store.state.value)
        assertTrue(words.isEmpty())
    }

    @Test
    fun anotherPersonLoggingInStartsFromNothing() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        val words = filledWords()
        forgetter(backgroundScope, session, words)
        runCurrent()
        store.update { onState.withSwipe("anna", SwipeDecision.Match) }
        session.login(Credentials("ola", "not-a-real-password"))
        runCurrent()
        assertEquals(TinderState(), store.state.value)
        assertTrue(words.isEmpty())
    }

    @Test
    fun aSessionThatOnlyRenewsKeepsEverything() = runTest(dispatcher) {
        val words = filledWords()
        forgetter(backgroundScope, loggedInSession(dispatcher), words)
        runCurrent()
        assertEquals(listOf("anna"), store.state.value.matchNames)
        assertFalse(words.isEmpty())
    }

    @Test
    fun theSwitchOffDeletesDecisionsWordsAndTheConsentButNotTheRequestCounter() = runTest(dispatcher) {
        val words = filledWords()
        val gate = TinderGate(store, words, loggedInSession(dispatcher), InMemoryLocalSettings(LocalSettings(hejtoTinder = true)), backgroundScope)
        runCurrent()
        assertTrue(gate.enabled.value)
        gate.disable()
        runCurrent()
        assertFalse(gate.enabled.value)
        assertEquals(TinderState(account = "kasia"), store.state.value)
        assertTrue(words.isEmpty())
        assertTrue(gate.needsConsent, "switching on again asks again")
    }
}
