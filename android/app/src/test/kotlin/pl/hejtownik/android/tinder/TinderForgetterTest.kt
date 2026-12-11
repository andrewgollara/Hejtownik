package pl.hejtownik.android.tinder

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.core.auth.Credentials
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class TinderForgetterTest {

    private val dispatcher = StandardTestDispatcher()
    private val store = MemoryTinderStore(TinderState(account = "kasia").withSwipe("anna", SwipeDecision.Match))

    private fun forgetter(scope: CoroutineScope, session: pl.hejtownik.core.auth.SessionManager) = TinderForgetter(session, store, scope).also { it.start() }

    @Test
    fun aLogoutForgetsEverything() = runTest(dispatcher) {
        val session = loggedInSession(dispatcher)
        forgetter(backgroundScope, session)
        runCurrent()
        assertEquals(listOf("anna"), store.state.value.matches, "still logged in: kept")
        session.logout()
        runCurrent()
        assertEquals(TinderState(), store.state.value)
    }

    @Test
    fun aStartWithNobodyLoggedInForgetsWhatAnEndedSessionLeft() = runTest(dispatcher) {
        forgetter(backgroundScope, guestSession(dispatcher))
        runCurrent()
        assertEquals(TinderState(), store.state.value)
    }

    @Test
    fun anotherPersonLoggingInStartsFromNothing() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        forgetter(backgroundScope, session)
        runCurrent()
        store.update { it.forAccount("kasia").withSwipe("anna", SwipeDecision.Match) }
        session.login(Credentials("ola", "not-a-real-password"))
        runCurrent()
        assertEquals(TinderState(), store.state.value)
    }

    @Test
    fun aSessionThatOnlyRenewsKeepsTheSwipes() = runTest(dispatcher) {
        val session = loggedInSession(dispatcher)
        forgetter(backgroundScope, session)
        runCurrent()
        assertEquals(listOf("anna"), store.state.value.matches)
    }
}
