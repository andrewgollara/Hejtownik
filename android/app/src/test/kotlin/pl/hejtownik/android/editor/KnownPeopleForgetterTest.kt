package pl.hejtownik.android.editor

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.SessionManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KnownPeopleForgetterTest {

    private val dispatcher = StandardTestDispatcher()
    private val known = KnownPeople().apply { note(KnownPerson("anna")) }

    private fun forgetter(scope: CoroutineScope, session: SessionManager) = KnownPeopleForgetter(session, known, scope).also { it.start() }

    @Test
    fun aLogoutForgetsEveryone() = runTest(dispatcher) {
        val session = loggedInSession(dispatcher)
        forgetter(backgroundScope, session)
        runCurrent()
        assertEquals(1, known.matching("an", 5).size, "still logged in: kept")
        session.logout()
        runCurrent()
        assertTrue(known.matching("an", 5).isEmpty())
    }

    @Test
    fun aStartWithNobodyLoggedInForgetsWhatWasLeft() = runTest(dispatcher) {
        forgetter(backgroundScope, guestSession(dispatcher))
        runCurrent()
        assertTrue(known.matching("an", 5).isEmpty())
    }

    @Test
    fun anotherPersonLoggingInStartsFromNobody() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        forgetter(backgroundScope, session)
        runCurrent()
        session.login(Credentials("kasia", "not-a-real-password"))
        runCurrent()
        known.note(KnownPerson("anna"))
        session.logout()
        runCurrent()
        session.login(Credentials("ola", "not-a-real-password"))
        runCurrent()
        assertTrue(known.matching("an", 5).isEmpty())
    }
}
