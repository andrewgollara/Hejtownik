package pl.hejtownik.android.tinder

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TinderGateTest {

    private val dispatcher = StandardTestDispatcher()

    @Test
    fun theDeckIsOnOnlyWhenTheFileSaysSoWithTheCurrentConsentForTheLoggedInAccount() = runTest(dispatcher) {
        val store = MemoryTinderStore()
        val settings = InMemoryLocalSettings()
        val gate = TinderGate(store, MemoryWordCacheStore(), loggedInSession(dispatcher), settings, backgroundScope).also { it.start() }
        runCurrent()
        assertFalse(gate.enabled.value)
        assertTrue(gate.needsConsent)
        gate.enable()
        runCurrent()
        assertTrue(gate.enabled.value)
        assertFalse(gate.needsConsent)
        assertTrue(settings.settings.value.hejtoTinder, "the settings flag mirrors the file")
        assertEquals(TinderConsent.CURRENT_VERSION, store.state.value.consentVersion)
    }

    @Test
    fun aRestoredSettingsFlagWithoutTheFileSwitchesNothingOnAndIsTurnedOff() = runTest(dispatcher) {
        val settings = InMemoryLocalSettings(LocalSettings(hejtoTinder = true))
        val gate = TinderGate(MemoryTinderStore(), MemoryWordCacheStore(), loggedInSession(dispatcher), settings, backgroundScope).also { it.start() }
        runCurrent()
        assertFalse(gate.enabled.value)
        assertFalse(settings.settings.value.hejtoTinder)
    }

    @Test
    fun aFileOfAnotherAccountOrAnOlderConsentTextSwitchesNothingOn() = runTest(dispatcher) {
        val other = MemoryTinderStore(TinderState("ola", enabled = true, consentVersion = TinderConsent.CURRENT_VERSION))
        assertFalse(TinderGate(other, MemoryWordCacheStore(), loggedInSession(dispatcher), InMemoryLocalSettings(), backgroundScope).enabled.also { runCurrent() }.value)
        val old = MemoryTinderStore(TinderState("kasia", enabled = true, consentVersion = TinderConsent.CURRENT_VERSION - 1))
        val gate = TinderGate(old, MemoryWordCacheStore(), loggedInSession(dispatcher), InMemoryLocalSettings(), backgroundScope)
        runCurrent()
        assertFalse(gate.enabled.value)
        assertTrue(gate.needsConsent)
    }

    @Test
    fun aGuestCannotSwitchItOn() = runTest(dispatcher) {
        val store = MemoryTinderStore()
        val gate = TinderGate(store, MemoryWordCacheStore(), guestSession(dispatcher), InMemoryLocalSettings(), backgroundScope)
        runCurrent()
        gate.enable()
        runCurrent()
        assertFalse(gate.enabled.value)
        assertEquals(TinderState(), store.state.value)
    }

    @Test
    fun theStartupCheckDeletesWhatAnOffOrForeignDeckLeft() = runTest(dispatcher) {
        val store = MemoryTinderStore(TinderState("kasia", enabled = false).withSwipe("anna", SwipeDecision.Match))
        val words = filledWords()
        TinderStartupCheck(store, words, loggedInSession(dispatcher), backgroundScope).run("kasia")
        assertFalse(store.state.value.hasData)
        assertTrue(words.isEmpty())
    }

    @Test
    fun theStartupCheckKeepsAnActiveDeckOfTheLoggedInAccount() = runTest(dispatcher) {
        val store = MemoryTinderStore(onState.withSwipe("anna", SwipeDecision.Match))
        val words = filledWords()
        TinderStartupCheck(store, words, loggedInSession(dispatcher), backgroundScope).run("kasia")
        assertEquals(listOf("anna"), store.state.value.matchNames)
        assertFalse(words.isEmpty())
        TinderStartupCheck(store, words, loggedInSession(dispatcher), backgroundScope).run("ola")
        assertFalse(store.state.value.hasData, "another account than the file's: wiped")
        assertTrue(words.isEmpty())
    }

    @Test
    fun deletingTheDataKeepsTheDeckOnAndTheConsent() = runTest(dispatcher) {
        val store = MemoryTinderStore(onState.withSwipe("anna", SwipeDecision.Match))
        val words = filledWords()
        val gate = TinderGate(store, words, loggedInSession(dispatcher), InMemoryLocalSettings(), backgroundScope).also { it.start() }
        runCurrent()
        assertTrue(gate.enabled.value)
        gate.deleteData()
        runCurrent()
        assertFalse(store.state.value.hasData)
        assertTrue(words.isEmpty())
        assertTrue(gate.enabled.value, "the deck stays on")
        assertFalse(gate.needsConsent, "the consent stays")
        assertEquals(TinderConsent.CURRENT_VERSION, store.state.value.consentVersion)
        assertEquals("kasia", store.state.value.account)
    }
}
