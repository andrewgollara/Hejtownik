@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package pl.hejtownik.core.auth

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.RefreshOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class SessionRouteTest {

    private val t0 = Instant.fromEpochMilliseconds(1_700_000_000_000L)
    private val clock = FakeClock(t0)
    private val secrets = CountingSecretStore()
    private val store = SessionStore(secrets)

    private fun at(duration: Duration) = (t0 + duration).toEpochMilliseconds()

    private var routeOn = true
    private var routeEpoch = 0

    private suspend fun TestScope.restored(
        session: Session,
        strategy: LoginStrategy,
        password: String? = FAKE_PASSWORD,
        routed: Boolean = true,
    ): SessionManager {
        routeOn = routed
        store.saveSession(session)
        if (password != null) store.savePassword(password)
        return SessionManager(strategy, store, clock, routed = { routeOn }, routeEpoch = { routeEpoch }, workContext = StandardTestDispatcher(testScheduler))
            .also { it.restore() }
    }

    private fun ok(token: String, expiresIn: Duration = 30.hours) = LoginResult.Ok(sessionExpiringAt(at(expiresIn), token))

    private val rejected = LoginResult.Err(LoginError.InvalidCredentials)
    private val refused = LoginResult.Err(LoginError.BotProtection)
    private val timedOut = LoginResult.Err(LoginError.Network(LoginTransportException("login timed out")))
    private val deadCookie = LoginResult.Err(LoginError.FlowChanged("refresh step returned 401"))

    private suspend fun assertIntact(manager: SessionManager, password: Boolean = true) {
        assertIs<SessionState.LoggedIn>(manager.state.value)
        assertNotNull(store.loadSession(), "the stored session stays")
        if (password) assertNotNull(store.loadPassword(), "the stored password stays")
    }

    @Test
    fun aRoutedRenewalRejectedAsWrongPasswordDoesNotEndTheSessionOrDeleteThePassword() = runTest {
        val strategy = FakeLoginStrategy(rejected)
        val manager = restored(sessionExpiringAt(at(1.hours)), strategy)

        assertEquals("t1", manager.accessToken(), "the old token keeps being handed out")

        assertEquals(1, strategy.calls.size)
        assertIntact(manager)
    }

    @Test
    fun theSameRenewalWithNoRouteStillEndsTheSession() = runTest {
        val manager = restored(sessionExpiringAt(at(1.hours)), FakeLoginStrategy(rejected), routed = false)

        manager.accessToken()

        assertEquals(SessionState.LoggedOut(LoginError.InvalidCredentials), manager.state.value)
        assertNull(store.loadSession())
        assertNull(store.loadPassword())
    }

    @Test
    fun afterARoutedRejectionNoAutomaticPasswordAttemptIsMadeHoweverLongWeWait() = runTest {
        val strategy = FakeLoginStrategy(rejected)
        val manager = restored(sessionExpiringAt(at(1.hours)), strategy)
        manager.accessToken()
        assertEquals(1, strategy.calls.size)

        for (later in listOf(1.minutes, 6.minutes, 1.hours, 25.hours, 72.hours)) {
            clock.current += later
            assertEquals("t1", manager.accessToken(), "a worker asking for the token after $later")
        }

        assertEquals(1, strategy.calls.size, "exactly one password POST")
        assertIntact(manager)
    }

    @Test
    fun aRoutedTokenRejectedByTheApiAndAPasswordRejectedByTheLoginEndsTheSession() = runTest {
        val strategy = FakeLoginStrategy(rejected)
        val manager = restored(sessionExpiringAt(at(30.hours)), strategy)

        assertEquals(RefreshOutcome.Failed(LoginError.InvalidCredentials), manager.refreshAfterUnauthorized("t1"))

        assertEquals(SessionState.LoggedOut(LoginError.InvalidCredentials), manager.state.value)
        assertNull(store.loadSession())
        assertNull(store.loadPassword())
    }

    @Test
    fun aPendingRoutedRejectionIsMadeFinalByARealApi401EvenLongAfterTheCooldown() = runTest {
        val strategy = FakeLoginStrategy(rejected, ok("t2"))
        val manager = restored(sessionExpiringAt(at(1.hours)), strategy)
        manager.accessToken()
        assertIntact(manager)
        clock.current += 2.hours

        assertEquals(RefreshOutcome.Failed(LoginError.InvalidCredentials), manager.refreshAfterUnauthorized("t1"))

        assertEquals(SessionState.LoggedOut(LoginError.InvalidCredentials), manager.state.value)
        assertNull(store.loadSession())
        assertNull(store.loadPassword())
        assertEquals(1, strategy.calls.size, "decided from the pending rejection, no second password attempt")
    }

    @Test
    fun aRouteChangeDropsAPendingRejectionSoOneNewAttemptIsAllowed() = runTest {
        val strategy = FakeLoginStrategy(rejected, ok("t2", expiresIn = 72.hours))
        val manager = restored(sessionExpiringAt(at(1.hours)), strategy)
        manager.accessToken()
        clock.current += 10.minutes
        manager.accessToken()
        assertEquals(1, strategy.calls.size)

        routeEpoch++
        assertEquals("t2", manager.accessToken())

        assertEquals(2, strategy.calls.size)
        assertIntact(manager)
    }

    @Test
    fun turningTheRouteOffDropsAPendingRejectionAndTheRulesOfNoRouteApply() = runTest {
        val strategy = FakeLoginStrategy(rejected)
        val manager = restored(sessionExpiringAt(at(1.hours)), strategy)
        manager.accessToken()
        assertIntact(manager)

        routeOn = false
        clock.current += 10.minutes
        manager.accessToken()

        assertEquals(SessionState.LoggedOut(LoginError.InvalidCredentials), manager.state.value, "without a route the rejection is a verdict")
    }

    @Test
    fun aUserLoginDropsAPendingRejection() = runTest {
        val strategy = FakeLoginStrategy(rejected, ok("t2", expiresIn = 1.hours))
        val manager = restored(sessionExpiringAt(at(1.hours)), strategy)
        manager.accessToken()

        assertIs<LoginResult.Ok>(manager.login(Credentials("kasia", FAKE_OTHER_PASS)))
        clock.current += 10.minutes
        assertEquals(RefreshOutcome.Refreshed("t2"), manager.refreshAfterUnauthorized("t2"), "the new session renews by itself: the old rejection is gone")

        assertEquals(3, strategy.calls.size, "the rejected renewal, the user's login, the renewal after a 401")
        assertIs<SessionState.LoggedIn>(manager.state.value)
    }

    @Test
    fun aRoutedRefusalOrTimeoutNeverEndsTheSessionNotEvenAfterA401() = runTest {
        for (failure in listOf(refused, timedOut, LoginResult.Err(LoginError.RateLimited(null)))) {
            store.clearSession()
            store.clearPassword()
            val strategy = FakeLoginStrategy(failure)
            val manager = restored(sessionExpiringAt(at(30.hours)), strategy)

            assertIs<RefreshOutcome.Failed>(manager.refreshAfterUnauthorized("t1"), "failure $failure")

            assertIntact(manager)
        }
    }

    @Test
    fun aRoutedCookieRenewalWithNoVerdictNeverMarksTheCookiesDead() = runTest {

        for (noVerdict in listOf(refused, timedOut, LoginResult.Err(LoginError.RateLimited(null)))) {
            store.clearSession()
            val strategy = FakeLoginStrategy(rejected).apply { renewal = noVerdict }
            val manager = restored(sessionWithCookies(at(30.hours)), strategy, password = null)

            assertIs<RefreshOutcome.Failed>(manager.refreshAfterUnauthorized("t1"), "verdict $noVerdict")
            assertIntact(manager, password = false)

            clock.current += 6.minutes
            strategy.renewal = LoginResult.Ok(sessionWithCookies(at(72.hours), "t2"))
            assertEquals(RefreshOutcome.Refreshed("t2"), manager.refreshAfterUnauthorized("t1"), "later the same cookies renew")
            clock.current = t0
        }
    }

    @Test
    fun aDefiniteVerdictOfTheCookieRefreshStillMarksTheCookiesDeadThroughARoute() = runTest {
        val strategy = FakeLoginStrategy(rejected).apply { renewal = deadCookie }
        val manager = restored(sessionWithCookies(at(30.hours)), strategy, password = null)

        assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("t1"))

        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertNull(store.loadSession())
    }

    @Test
    fun aRealApi401FollowedByADefinitePasswordVerdictEndsARoutedSession() = runTest {
        val definite = LoginResult.Err(LoginError.FlowChanged("session step returned 404"))
        val strategy = FakeLoginStrategy(definite)
        val manager = restored(sessionExpiringAt(at(30.hours)), strategy)

        assertIs<RefreshOutcome.Failed>(manager.refreshAfterUnauthorized("t1"))

        assertIs<SessionState.LoggedOut>(manager.state.value)
        assertNull(store.loadSession())
    }

    @Test
    fun aDefiniteVerdictOfAProactiveRoutedRenewalKeepsTheSessionUntilARealApi401() = runTest {
        val definite = LoginResult.Err(LoginError.FlowChanged("session step returned 404"))
        val strategy = FakeLoginStrategy(definite)
        val manager = restored(sessionExpiringAt(at(1.hours)), strategy)

        assertEquals("t1", manager.accessToken())
        assertIntact(manager)

        assertIs<RefreshOutcome.Failed>(manager.refreshAfterUnauthorized("t1"))
        assertIs<SessionState.LoggedOut>(manager.state.value)
    }

    @Test
    fun theSameCookieRenewalWithNoRouteStillEndsTheSessionOnA401() = runTest {
        val strategy = FakeLoginStrategy(rejected).apply { renewal = deadCookie }
        val manager = restored(sessionWithCookies(at(30.hours)), strategy, password = null, routed = false)

        assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("t1"))

        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertNull(store.loadSession())
    }

    @Test
    fun aRoutedTimeoutOfTheCookieRenewalKeepsEverything() = runTest {
        val strategy = FakeLoginStrategy(timedOut).apply { renewal = timedOut }
        val manager = restored(sessionWithCookies(at(30.hours)), strategy, password = null)

        assertIs<RefreshOutcome.Failed>(manager.refreshAfterUnauthorized("t1"))

        assertIntact(manager, password = false)
    }

    @Test
    fun aRoutedRouteThatIsNotReadyNeverTouchesTheSession() = runTest {

        val strategy = FakeLoginStrategy(timedOut).apply { renewal = timedOut }
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)

        assertEquals("t1", manager.accessToken())

        assertIntact(manager)
    }
}
