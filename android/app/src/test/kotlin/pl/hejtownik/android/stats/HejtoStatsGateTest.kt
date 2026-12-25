package pl.hejtownik.android.stats

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.core.auth.Credentials
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HejtoStatsGateTest {

    private val dispatcher = StandardTestDispatcher()

    @Test
    fun itIsOffByDefaultAndOnlyTheConsentedLoggedInPersonSwitchesItOn() = runTest(dispatcher) {
        val store = MemoryStatsPairingStore()
        val gate = HejtoStatsGate(store, loggedInSession(dispatcher), FakeStatsRepository(), MyMonthFigures(), backgroundScope).also { it.start() }
        runCurrent()
        assertFalse(gate.enabled.value, "default off")
        assertTrue(gate.needsConsent)
        gate.enable()
        runCurrent()
        assertTrue(gate.enabled.value)
        assertFalse(gate.needsConsent)
        assertEquals(StatsPairingState("kasia", StatsConsent.CURRENT_VERSION), store.state.value)
    }

    @Test
    fun aGuestCannotPairAndNothingIsWritten() = runTest(dispatcher) {
        val store = MemoryStatsPairingStore()
        val gate = HejtoStatsGate(store, guestSession(dispatcher), FakeStatsRepository(), MyMonthFigures(), backgroundScope)
        runCurrent()
        gate.enable()
        runCurrent()
        assertFalse(gate.enabled.value)
        assertEquals(StatsPairingState(), store.state.value)
    }

    @Test
    fun aFileOfAnotherAccountOrAnOlderConsentTextSwitchesNothingOn() = runTest(dispatcher) {
        val other = MemoryStatsPairingStore(StatsPairingState("ola", StatsConsent.CURRENT_VERSION))
        val first = HejtoStatsGate(other, loggedInSession(dispatcher), FakeStatsRepository(), MyMonthFigures(), backgroundScope)
        runCurrent()
        assertFalse(first.enabled.value)
        val old = MemoryStatsPairingStore(StatsPairingState("kasia", StatsConsent.CURRENT_VERSION - 1))
        val second = HejtoStatsGate(old, loggedInSession(dispatcher), FakeStatsRepository(), MyMonthFigures(), backgroundScope)
        runCurrent()
        assertFalse(second.enabled.value)
        assertTrue(second.needsConsent, "an older consent text asks again")
    }

    @Test
    fun unpairingClearsThePairingThePagesAndTheFiguresButNotTheBackoff() = runTest(dispatcher) {
        val store = MemoryStatsPairingStore(StatsPairingState("kasia", StatsConsent.CURRENT_VERSION))
        val repository = FakeStatsRepository()
        val figures = MyMonthFigures().also { it.remember("rowerowyrownik", "2026-12", cell("900 km")) }
        val gate = HejtoStatsGate(store, loggedInSession(dispatcher), repository, figures, backgroundScope)
        runCurrent()
        assertTrue(gate.enabled.value)
        gate.disable()
        runCurrent()
        assertFalse(gate.enabled.value)
        assertEquals(StatsPairingState(), store.state.value)
        assertEquals(listOf<StatsCall>(StatsCall.Clear), repository.calls, "the cache is cleared, nothing is requested")
        assertTrue(figures.figures.value.isEmpty())
    }

    @Test
    fun aLogoutUnpairsAndForgetsTheCache() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        session.login(Credentials("kasia", "not-a-real-password"))
        val store = MemoryStatsPairingStore(StatsPairingState("kasia", StatsConsent.CURRENT_VERSION))
        val repository = FakeStatsRepository()
        val gate = HejtoStatsGate(store, session, repository, MyMonthFigures(), backgroundScope).also { it.start() }
        runCurrent()
        assertTrue(gate.enabled.value)
        assertTrue(repository.calls.isEmpty(), "still logged in: kept")
        session.logout()
        runCurrent()
        assertFalse(gate.enabled.value)
        assertEquals(StatsPairingState(), store.state.value)
        assertTrue(StatsCall.Clear in repository.calls)
    }

    @Test
    fun anotherAccountLoggingInFindsNoPairingOfTheFirst() = runTest(dispatcher) {
        val store = MemoryStatsPairingStore(StatsPairingState("ola", StatsConsent.CURRENT_VERSION))
        val repository = FakeStatsRepository()
        HejtoStatsGate(store, loggedInSession(dispatcher), repository, MyMonthFigures(), backgroundScope).also { it.start() }
        runCurrent()
        assertEquals(StatsPairingState(), store.state.value, "ola's pairing is not kasia's")
        assertTrue(StatsCall.Clear in repository.calls)
    }

    @Test
    fun aStartThatFindsNobodyLoggedInForgetsWhatAnEndedSessionLeft() = runTest(dispatcher) {
        val store = MemoryStatsPairingStore(StatsPairingState("kasia", StatsConsent.CURRENT_VERSION))
        val repository = FakeStatsRepository()
        HejtoStatsGate(store, guestSession(dispatcher), repository, MyMonthFigures(), backgroundScope).also { it.start() }
        runCurrent()
        assertEquals(StatsPairingState(), store.state.value)
        assertTrue(StatsCall.Clear in repository.calls)
    }
}
