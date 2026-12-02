@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package pl.hejtownik.core.auth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.RefreshOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class CookieRenewalTest {

    private val t0 = Instant.fromEpochMilliseconds(1_700_000_000_000L)
    private val clock = FakeClock(t0)
    private val store = SessionStore(CountingSecretStore())

    private fun at(duration: Duration) = (t0 + duration).toEpochMilliseconds()

    private fun renewed(token: String = "cookie-t2", expiresIn: Duration = 72.hours) =
        LoginResult.Ok(
            sessionWithCookies(at(expiresIn), token)
                .copy(cookies = mapOf("__Secure-authjs.session-token" to "NEW-COOKIE", "sesscookie" to "lb")),
        )

    private fun passwordOk(token: String = "pw-t2") = LoginResult.Ok(sessionExpiringAt(at(30.hours), token))

    private suspend fun TestScope.restored(
        session: Session,
        strategy: LoginStrategy,
        password: String? = FAKE_PASSWORD,
    ): SessionManager {
        store.saveSession(session)
        if (password != null) store.savePassword(password)
        return SessionManager(strategy, store, clock, workContext = StandardTestDispatcher(testScheduler)).also { it.restore() }
    }

    private fun FakeLoginStrategy.renewsWith(result: LoginResult?) = apply { renewal = result }

    private val dead = LoginResult.Err(LoginError.FlowChanged("refresh step returned 401"))

    @Test
    fun successfulCookieRenewalSkipsThePasswordLoginAndStoresTheRotatedCookie() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(renewed())
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)

        assertEquals("cookie-t2", manager.accessToken())

        assertEquals(1, strategy.renewCalls.size)
        assertEquals(0, strategy.calls.size, "no password login")
        assertEquals("NEW-COOKIE", store.loadSession()?.cookies?.get("__Secure-authjs.session-token"))
        assertEquals(SessionState.LoggedIn("kasia", t0 + 72.hours), manager.state.value)
    }

    @Test
    fun cookieRenewalWorksWithoutAStoredPassword() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(renewed())
        val manager = restored(sessionWithCookies(at(1.hours)), strategy, password = null)
        assertEquals("cookie-t2", manager.accessToken())
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun cookieRenewalAnswersAnUnauthorizedTokenToo() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(renewed())
        val manager = restored(sessionWithCookies(at(30.hours)), strategy, password = null)
        assertEquals(RefreshOutcome.Refreshed("cookie-t2"), manager.refreshAfterUnauthorized("t1"))
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun aForgottenPasswordOrALoginWithoutOneStillRenewsFromTheCookies() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(renewed())
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)
        manager.forgetPassword()
        assertEquals("cookie-t2", manager.accessToken(), "proactive renewal")

        val again = FakeLoginStrategy(passwordOk()).renewsWith(renewed("cookie-t3"))
        val other = restored(sessionWithCookies(at(30.hours)), again)
        other.forgetPassword()
        assertEquals(RefreshOutcome.Refreshed("cookie-t3"), other.refreshAfterUnauthorized("t1"), "after a 401")
        assertEquals(0, strategy.calls.size + again.calls.size)
    }

    @Test
    fun deadCookiesFallBackToThePasswordLoginUnchanged() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(dead)
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)

        assertEquals("pw-t2", manager.accessToken())

        assertEquals(1, strategy.renewCalls.size)
        assertEquals(listOf(Credentials("kasia", FAKE_PASSWORD)), strategy.calls)
        assertIs<SessionState.LoggedIn>(manager.state.value)
    }

    @Test
    fun aRenewalThatDoesNotMoveTheExpiryForwardFallsBackToThePasswordLogin() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(renewed(token = "same", expiresIn = 1.hours))
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)
        assertEquals("pw-t2", manager.accessToken())
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun aStrategyWithoutCookieRenewalGoesStraightToThePasswordLogin() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(null)
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)
        assertEquals("pw-t2", manager.accessToken())
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun noStoredCookiesMeansNoCookieAttempt() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(renewed())
        val manager = restored(sessionExpiringAt(at(1.hours)), strategy)
        assertEquals("pw-t2", manager.accessToken())
        assertEquals(0, strategy.renewCalls.size)
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun aSessionWithOnlyTheLoadBalancerCookieHasNothingToRenewFrom() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(renewed())
        val session = sessionExpiringAt(at(1.hours)).copy(cookies = mapOf("sesscookie" to "lb"))
        val manager = restored(session, strategy)
        manager.accessToken()
        assertEquals(0, strategy.renewCalls.size)
    }

    @Test
    fun rateLimitedRefreshDoesNotFallBackToThePasswordLoginAndIsThrottled() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(LoginResult.Err(LoginError.RateLimited(null)))
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)

        assertEquals("t1", manager.accessToken(), "the old token stays in use")
        assertEquals(0, strategy.calls.size, "no fallback storm")
        assertIs<SessionState.LoggedIn>(manager.state.value)

        clock.current = t0 + 1.minutes
        assertEquals("t1", manager.accessToken())
        assertEquals(1, strategy.renewCalls.size, "not retried within the throttle interval")
    }

    @Test
    fun botProtectionOnTheRefreshDoesNotFallBackToThePasswordLogin() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(LoginResult.Err(LoginError.BotProtection))
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)

        assertEquals("t1", manager.accessToken())
        assertEquals(0, strategy.calls.size)
        assertIs<SessionState.LoggedIn>(manager.state.value)
        assertEquals("t1", store.loadSession()?.accessToken)
        assertEquals(FAKE_PASSWORD, store.loadPassword(), "the password is kept")
    }

    @Test
    fun rateLimitedRefreshAfterA401ReportsAFailureWithoutEndingTheSession() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(LoginResult.Err(LoginError.RateLimited(null)))
        val manager = restored(sessionWithCookies(at(30.hours)), strategy)
        assertIs<RefreshOutcome.Failed>(manager.refreshAfterUnauthorized("t1"))
        assertIs<SessionState.LoggedIn>(manager.state.value)
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun deadCookiesWithoutAPasswordEndTheSessionOnA401AndNeverLoop() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(dead)
        val manager = restored(sessionWithCookies(at(30.hours)), strategy, password = null)

        assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("t1"))

        assertEquals(1, strategy.renewCalls.size)
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertNull(store.loadSession())
    }

    @Test
    fun deadCookiesWithoutAPasswordAreNotTriedAgainOnEveryTokenRead() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(dead)
        val manager = restored(sessionWithCookies(at(1.hours)), strategy, password = null)

        repeat(5) {
            clock.current += 10.minutes
            assertEquals("t1", manager.accessToken(), "the old token keeps being handed out")
        }

        assertEquals(1, strategy.renewCalls.size, "a failed renewal never loops")
        assertIs<SessionState.LoggedIn>(manager.state.value)
    }

    @Test
    fun aNetworkFailureOfTheRefreshWithoutAPasswordIsRetriedLaterNotForever() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(LoginResult.Err(LoginError.Network(LoginTransportException("offline"))))
        val manager = restored(sessionWithCookies(at(1.hours)), strategy, password = null)

        assertEquals("t1", manager.accessToken())
        clock.current = t0 + 1.minutes
        assertEquals("t1", manager.accessToken())
        assertEquals(1, strategy.renewCalls.size, "throttled")

        strategy.renewsWith(renewed())
        clock.current = t0 + 6.minutes
        assertEquals("cookie-t2", manager.accessToken())
        assertEquals(2, strategy.renewCalls.size)
    }

    @Test
    fun aFreshlyRenewedTokenThatIsRejectedStillEndsTheSessionInsteadOfLooping() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(renewed())
        val manager = restored(sessionWithCookies(at(30.hours)), strategy)
        assertEquals(RefreshOutcome.Refreshed("cookie-t2"), manager.refreshAfterUnauthorized("t1"))
        clock.current = t0 + 30.seconds
        assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("cookie-t2"))
        assertEquals(1, strategy.renewCalls.size)
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun theRenewedSessionNeverPrintsItsTokenOrCookies() = runTest {
        val strategy = FakeLoginStrategy(passwordOk()).renewsWith(renewed())
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)
        manager.accessToken()
        val text = store.loadSession().toString()
        assertFalse("NEW-COOKIE" in text || "cookie-t2" in text, text)
    }

    private class ParkedRenewal(private val loginAnswer: LoginResult) : LoginStrategy {
        val gate = CompletableDeferred<LoginResult?>()
        var started = false
        override suspend fun login(credentials: Credentials): LoginResult = loginAnswer
        override suspend fun renewFromCookies(session: Session): LoginResult? {
            started = true
            return gate.await()
        }
    }

    @Test
    fun aLogoutDuringACookieRenewalDiscardsItsResult() = runTest {
        val strategy = ParkedRenewal(passwordOk())
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)
        val token = async { manager.accessToken() }
        runCurrent()
        assertEquals(true, strategy.started)

        manager.logout()
        strategy.gate.complete(renewed())
        token.await()
        runCurrent()

        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertNull(store.loadSession(), "nothing is persisted after the logout")
        assertNull(manager.accessToken())
    }

    @Test
    fun aLoginAsAnotherAccountDuringACookieRenewalDiscardsItsResult() = runTest {
        val strategy = ParkedRenewal(LoginResult.Ok(sessionExpiringAt(at(30.hours), "other-token", "ola")))
        val manager = restored(sessionWithCookies(at(1.hours)), strategy)
        val token = async { manager.accessToken() }
        runCurrent()

        manager.login(Credentials("ola", FAKE_OTHER_PASS), rememberPassword = false)
        strategy.gate.complete(renewed())
        token.await()
        runCurrent()

        assertEquals(SessionState.LoggedIn("ola", t0 + 30.hours), manager.state.value)
        assertEquals("other-token", store.loadSession()?.accessToken)
        assertEquals("ola", store.loadSession()?.username)
    }
}
