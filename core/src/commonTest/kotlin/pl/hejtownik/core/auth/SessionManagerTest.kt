@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package pl.hejtownik.core.auth

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.RefreshOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class SessionManagerTest {

    private val t0 = Instant.fromEpochMilliseconds(1_700_000_000_000L)
    private val clock = FakeClock(t0)
    private val secrets = CountingSecretStore()
    private val store = SessionStore(secrets)
    private val credentials = Credentials("kasia", FAKE_PASSWORD)

    private fun ok(token: String, expiresIn: Duration = 30.hours) =
        LoginResult.Ok(sessionExpiringAt((clock.current + expiresIn).toEpochMilliseconds(), token))

    private fun TestScope.manager(strategy: LoginStrategy, store: SessionStore = this@SessionManagerTest.store) =
        SessionManager(strategy, store, clock, workContext = StandardTestDispatcher(testScheduler))

    private suspend fun TestScope.restoredWith(
        session: Session,
        strategy: LoginStrategy,
        password: String? = FAKE_PASSWORD,
        store: SessionStore = this@SessionManagerTest.store,
    ): SessionManager {
        store.saveSession(session)
        if (password != null) store.savePassword(password)
        return manager(strategy, store).also { it.restore() }
    }

    private fun tokenExpiringIn(duration: Duration, token: String = "t1") =
        sessionExpiringAt((clock.current + duration).toEpochMilliseconds(), token)

    private fun passTime(duration: Duration) {
        clock.current += duration
    }

    @Test
    fun startsUnknownThenRestoresStoredSession() = runTest {
        val strategy = FakeLoginStrategy(ok("never"))
        store.saveSession(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "stored"))
        val manager = manager(strategy)
        assertEquals(SessionState.Unknown, manager.state.value)
        manager.restore()
        assertEquals(SessionState.LoggedIn("kasia", t0 + 30.hours), manager.state.value)
        assertEquals("stored", manager.accessToken())
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun restoreWithoutStoredSessionIsLoggedOut() = runTest {
        val manager = manager(FakeLoginStrategy(ok("never")))
        manager.restore()
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertNull(manager.accessToken())
    }

    @Test
    fun loginStoresSessionAndPasswordWhenRemembered() = runTest {
        val manager = manager(FakeLoginStrategy(ok("t1")))
        val result = manager.login(credentials, rememberPassword = true)
        assertIs<LoginResult.Ok>(result)
        assertEquals("t1", store.loadSession()?.accessToken)
        assertEquals(FAKE_PASSWORD, store.loadPassword())
        assertEquals(SessionState.LoggedIn("kasia", t0 + 30.hours), manager.state.value)
        assertEquals("t1", manager.accessToken())
    }

    @Test
    fun loginWithoutRememberStoresNoPassword() = runTest {
        val manager = manager(FakeLoginStrategy(ok("t1")))
        store.savePassword("stale")
        manager.login(credentials, rememberPassword = false)
        assertNull(store.loadPassword())
        assertEquals("t1", store.loadSession()?.accessToken)
    }

    @Test
    fun failedLoginStoresNothingAndKeepsState() = runTest {
        val manager = manager(FakeLoginStrategy(LoginResult.Err(LoginError.InvalidCredentials)))
        manager.restore()
        assertEquals(LoginResult.Err(LoginError.InvalidCredentials), manager.login(credentials))
        assertNull(store.loadSession())
        assertNull(store.loadPassword())
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
    }

    @Test
    fun logoutClearsEverything() = runTest {
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds()), FakeLoginStrategy(ok("x")))
        manager.logout()
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertNull(store.loadSession())
        assertNull(store.loadPassword())
        assertNull(manager.accessToken())
    }

    @Test
    fun hasStoredPasswordFollowsTheRememberChoiceAndLogout() = runTest {
        val manager = manager(FakeLoginStrategy(ok("t1")))
        manager.restore()
        assertFalse(manager.hasStoredPassword(), "nothing is stored before a login")
        manager.login(credentials, rememberPassword = true)
        assertTrue(manager.hasStoredPassword())
        manager.logout()
        assertFalse(manager.hasStoredPassword())
        manager.login(credentials, rememberPassword = false)
        assertFalse(manager.hasStoredPassword(), "a login without the remember choice keeps no password")
    }

    @Test
    fun forgettingThePasswordKeepsTheSessionButDeletesThePassword() = runTest {
        val strategy = FakeLoginStrategy(ok("never"))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy)
        assertTrue(manager.hasStoredPassword())

        manager.forgetPassword()

        assertFalse(manager.hasStoredPassword())
        assertNull(store.loadPassword())
        assertEquals(SessionState.LoggedIn("kasia", t0 + 30.hours), manager.state.value, "the person stays logged in")
        assertEquals("t1", store.loadSession()?.accessToken, "the session itself is untouched")
        assertEquals("t1", manager.accessToken())
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun afterForgettingThePasswordATokenThatIsAboutToExpireIsNotRenewed() = runTest {
        val strategy = FakeLoginStrategy(ok("never"))
        val manager = restoredWith(sessionExpiringAt((t0 + 1.hours).toEpochMilliseconds(), "t1"), strategy)
        manager.forgetPassword()
        assertEquals("t1", manager.accessToken(), "inside the renewal window the old token is still handed out")
        assertEquals(0, strategy.calls.size, "no automatic login: there is no password to log in with")
    }

    @Test
    fun afterForgettingThePasswordARejectedTokenEndsTheSessionWithoutALoginAttempt() = runTest {
        val strategy = FakeLoginStrategy(ok("never"))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy)
        manager.forgetPassword()

        assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("t1"))

        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertNull(store.loadSession())
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun forgettingThePasswordWhileLoggedOutChangesNothing() = runTest {
        val manager = manager(FakeLoginStrategy(ok("never")))
        manager.restore()
        manager.forgetPassword()
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertFalse(manager.hasStoredPassword())
    }

    @Test
    fun aNewLoginWithTheRememberChoiceStoresThePasswordAgainAfterForgettingIt() = runTest {
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), FakeLoginStrategy(ok("t2")))
        manager.forgetPassword()
        manager.login(credentials, rememberPassword = true)
        assertTrue(manager.hasStoredPassword())
        assertEquals(FAKE_PASSWORD, store.loadPassword())
    }

    @Test
    fun tokenWithMoreThanADayLeftIsUsedAsIs() = runTest {
        val strategy = FakeLoginStrategy(ok("t2"))
        val manager = restoredWith(sessionExpiringAt((t0 + 24.hours + 1.minutes).toEpochMilliseconds(), "t1"), strategy)
        assertEquals("t1", manager.accessToken())
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun tokenExpiringWithinADayIsRenewedWithStoredPassword() = runTest {
        val strategy = FakeLoginStrategy(ok("t2"))
        val manager = restoredWith(sessionExpiringAt((t0 + 23.hours).toEpochMilliseconds(), "t1"), strategy)
        assertEquals("t2", manager.accessToken())
        assertEquals(listOf(Credentials("kasia", FAKE_PASSWORD)), strategy.calls)
        assertEquals("t2", store.loadSession()?.accessToken)
        assertEquals(SessionState.LoggedIn("kasia", t0 + 30.hours), manager.state.value)
    }

    @Test
    fun expiredByLocalClockStillRenewsAndKeepsTokenOnTransientFailure() = runTest {

        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.Network(IllegalStateException("offline"))), ok("t2"))
        val manager = restoredWith(sessionExpiringAt((t0 - 1.hours).toEpochMilliseconds(), "t1"), strategy)

        assertEquals("t1", manager.accessToken(), "old token is handed out while renewal fails transiently")
        assertEquals(1, strategy.calls.size)
        assertIs<SessionState.LoggedIn>(manager.state.value)

        clock.current = t0 + 1.minutes
        assertEquals("t1", manager.accessToken())
        assertEquals(1, strategy.calls.size, "renewal is not retried within 5 minutes")

        clock.current = t0 + 5.minutes + 1.seconds
        assertEquals("t2", manager.accessToken())
        assertEquals(2, strategy.calls.size)
    }

    @Test
    fun renewalWithInvalidCredentialsLogsOutAndForgetsPassword() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.InvalidCredentials))
        val manager = restoredWith(sessionExpiringAt((t0 + 1.hours).toEpochMilliseconds(), "t1"), strategy)
        assertNull(manager.accessToken())
        assertEquals(SessionState.LoggedOut(LoginError.InvalidCredentials), manager.state.value)
        assertNull(store.loadPassword())
        assertNull(store.loadSession())
    }

    @Test
    fun expiringTokenWithoutStoredPasswordIsUsedUntilTheServerRejectsIt() = runTest {
        val strategy = FakeLoginStrategy(ok("never"))
        val manager = restoredWith(sessionExpiringAt((t0 + 1.hours).toEpochMilliseconds(), "t1"), strategy, password = null)
        assertEquals("t1", manager.accessToken())
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun rejectedCurrentTokenTriggersRelogin() = runTest {
        val strategy = FakeLoginStrategy(ok("t2"))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy)
        assertEquals(RefreshOutcome.Refreshed("t2"), manager.refreshAfterUnauthorized("t1"))
        assertEquals("t2", manager.accessToken())
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun staleRejectedTokenReturnsCurrentWithoutRelogin() = runTest {
        val strategy = FakeLoginStrategy(ok("t2"))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy)
        manager.refreshAfterUnauthorized("t1")
        clock.current = t0 + 10.minutes
        assertEquals(RefreshOutcome.Refreshed("t2"), manager.refreshAfterUnauthorized("t1"))
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun concurrentUnauthorizedCallersTriggerOneRelogin() = runTest {
        val strategy = FakeLoginStrategy(ok("t2"))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy)
        val outcomes = mutableListOf<RefreshOutcome>()
        coroutineScope {
            repeat(5) { launch { outcomes += manager.refreshAfterUnauthorized("t1") } }
        }
        assertEquals(5, outcomes.size)
        assertTrue(outcomes.all { it == RefreshOutcome.Refreshed("t2") }, outcomes.toString())
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun freshTokenRejectedLogsOutInsteadOfLooping() = runTest {
        val strategy = FakeLoginStrategy(ok("t2"), ok("t3"))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy)
        assertEquals(RefreshOutcome.Refreshed("t2"), manager.refreshAfterUnauthorized("t1"))
        clock.current = t0 + 30.seconds
        assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("t2"))
        val state = assertIs<SessionState.LoggedOut>(manager.state.value)
        assertIs<LoginError.FlowChanged>(state.reason)
        assertEquals(1, strategy.calls.size)
        assertNull(store.loadSession())
        assertNull(store.loadPassword(), "logged out means nothing is stored: a password without a session is of no use")
        assertEquals(emptySet(), secrets.keys)
        assertNull(manager.accessToken())
    }

    @Test
    fun loggedOutAlwaysMeansNothingIsStored() = runTest {

        val endings = mapOf<String, suspend (SessionStore) -> Unit>(
            "invalid credentials on renewal" to { st ->
                restoredWith(tokenExpiringIn(1.hours), FakeLoginStrategy(LoginResult.Err(LoginError.InvalidCredentials)), store = st).accessToken()
            },
            "invalid credentials on a 401" to { st ->
                restoredWith(tokenExpiringIn(30.hours), FakeLoginStrategy(LoginResult.Err(LoginError.InvalidCredentials)), store = st)
                    .refreshAfterUnauthorized("t1")
            },
            "fresh token rejected" to { st ->
                val manager = restoredWith(tokenExpiringIn(30.hours), FakeLoginStrategy(ok("t2")), store = st)
                manager.refreshAfterUnauthorized("t1")
                passTime(30.seconds)
                manager.refreshAfterUnauthorized("t2")
            },
            "401 without a stored password" to { st ->
                restoredWith(tokenExpiringIn(30.hours), FakeLoginStrategy(ok("never")), password = null, store = st)
                    .refreshAfterUnauthorized("t1")
            },
            "logout" to { st ->
                restoredWith(tokenExpiringIn(30.hours), FakeLoginStrategy(ok("never")), store = st).logout()
            },
        )
        for ((name, scenario) in endings) {
            clock.current = t0
            val backing = CountingSecretStore()
            scenario(SessionStore(backing))
            assertEquals(emptySet(), backing.keys, "after '$name' nothing may be stored")
        }
    }

    @Test
    fun tokenRejectedLongAfterIssueIsReloggedNormally() = runTest {
        val strategy = FakeLoginStrategy(ok("t2"), ok("t3"))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy)
        manager.refreshAfterUnauthorized("t1")
        clock.current = t0 + 3.minutes
        assertEquals(RefreshOutcome.Refreshed("t3"), manager.refreshAfterUnauthorized("t2"))
        assertEquals(2, strategy.calls.size)
    }

    @Test
    fun rejectedTokenWithoutStoredPasswordEndsTheSession() = runTest {
        val strategy = FakeLoginStrategy(ok("never"))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy, password = null)
        assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("t1"))
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertNull(store.loadSession())
        assertEquals(0, strategy.calls.size)
    }

    @Test
    fun rejectedTokenWithWrongStoredPasswordFailsAndLogsOut() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.InvalidCredentials))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy)
        assertEquals(RefreshOutcome.Failed(LoginError.InvalidCredentials), manager.refreshAfterUnauthorized("t1"))
        assertEquals(SessionState.LoggedOut(LoginError.InvalidCredentials), manager.state.value)
        assertNull(store.loadPassword())
    }

    @Test
    fun rejectedTokenWithTransientFailureKeepsSessionAndReportsFailure() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.BotProtection))
        val manager = restoredWith(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"), strategy)
        assertEquals(RefreshOutcome.Failed(LoginError.BotProtection), manager.refreshAfterUnauthorized("t1"))
        assertIs<SessionState.LoggedIn>(manager.state.value)
        assertEquals("t1", store.loadSession()?.accessToken)
    }

    @Test
    fun refreshWhenLoggedOutIsLoggedOut() = runTest {
        val manager = manager(FakeLoginStrategy(ok("never")))
        manager.restore()
        assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("whatever"))
    }

    @Test
    fun invalidCredentialsOnRenewalNeverTriggersAnotherAutomaticAttempt() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.InvalidCredentials), ok("t2"))
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)

        assertNull(manager.accessToken())
        assertEquals(SessionState.LoggedOut(LoginError.InvalidCredentials), manager.state.value)
        assertNull(store.loadPassword(), "the stored password is forgotten")
        assertNull(store.loadSession())

        repeat(3) {
            passTime(1.hours)
            assertNull(manager.accessToken())
            assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("t1"))
        }
        assertEquals(1, strategy.calls.size, "no automatic attempt after InvalidCredentials")
        assertEquals(SessionState.LoggedOut(LoginError.InvalidCredentials), manager.state.value)

        val restarted = manager(strategy)
        restarted.restore()
        assertEquals(SessionState.LoggedOut(null), restarted.state.value)
        assertNull(restarted.accessToken())
        assertEquals(1, strategy.calls.size)

        val fresh = Credentials("kasia", FAKE_OTHER_PASS)
        assertIs<LoginResult.Ok>(manager.login(fresh))
        assertEquals(2, strategy.calls.size)
        assertEquals(fresh, strategy.calls.last())
        assertEquals("t2", manager.accessToken())
    }

    @Test
    fun invalidCredentialsFromA401RefreshEndsTheSessionAndStopsRetrying() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.InvalidCredentials), ok("t2"))
        val manager = restoredWith(tokenExpiringIn(30.hours), strategy)

        assertEquals(RefreshOutcome.Failed(LoginError.InvalidCredentials), manager.refreshAfterUnauthorized("t1"))
        assertNull(store.loadPassword())
        repeat(3) {
            passTime(1.hours)
            assertEquals(RefreshOutcome.LoggedOut, manager.refreshAfterUnauthorized("t1"))
            assertNull(manager.accessToken())
        }
        assertEquals(1, strategy.calls.size)
        assertEquals(SessionState.LoggedOut(LoginError.InvalidCredentials), manager.state.value)
    }

    private val transientErrors: List<LoginError> = listOf(
        LoginError.Network(IllegalStateException("offline")),
        LoginError.Network(LoginTransportException("HTTP 503")),
        LoginError.Network(LoginTransportException("login timed out")),
        LoginError.RateLimited(null),
        LoginError.RateLimited(10.minutes),
        LoginError.RateLimited(3.hours),
        LoginError.BotProtection,
        LoginError.FlowChanged("callback returned 200 without a session cookie"),
    )

    @Test
    fun transientErrorsDuringProactiveRenewalNeverLogOutOrDropCredentials() = runTest {
        for (error in transientErrors) {
            clock.current = t0
            val isolated = SessionStore(CountingSecretStore())
            val strategy = FakeLoginStrategy(LoginResult.Err(error), ok("t2"))
            val manager = restoredWith(tokenExpiringIn(1.hours), strategy, store = isolated)

            assertEquals("t1", manager.accessToken(), "old token is kept for $error")
            assertEquals(1, strategy.calls.size)
            assertEquals(SessionState.LoggedIn("kasia", t0 + 1.hours), manager.state.value, "state for $error")
            assertEquals("t1", isolated.loadSession()?.accessToken, "session kept for $error")
            assertEquals(FAKE_PASSWORD, isolated.loadPassword(), "password kept for $error")

            passTime(2.hours)
            assertEquals("t2", manager.accessToken(), "retried after $error")
            assertEquals(2, strategy.calls.size)
        }
    }

    @Test
    fun transientErrorsDuringA401RefreshNeverLogOutOrDropCredentials() = runTest {
        for (error in transientErrors) {
            clock.current = t0
            val isolated = SessionStore(CountingSecretStore())
            val strategy = FakeLoginStrategy(LoginResult.Err(error), ok("t2"))
            val manager = restoredWith(tokenExpiringIn(30.hours), strategy, store = isolated)

            assertEquals(RefreshOutcome.Failed(error), manager.refreshAfterUnauthorized("t1"), "outcome for $error")
            assertEquals(SessionState.LoggedIn("kasia", t0 + 30.hours), manager.state.value, "state for $error")
            assertEquals("t1", isolated.loadSession()?.accessToken)
            assertEquals(FAKE_PASSWORD, isolated.loadPassword())

            passTime(2.hours)
            assertEquals(RefreshOutcome.Refreshed("t2"), manager.refreshAfterUnauthorized("t1"), "retried after $error")
            assertEquals(2, strategy.calls.size)
        }
    }

    @Test
    fun hammeringAccessTokenAfterAFailureCausesOneAttemptPerInterval() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.Network(IllegalStateException("offline"))))
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)

        repeat(100) { assertEquals("t1", manager.accessToken()) }
        assertEquals(1, strategy.calls.size, "100 calls in the same instant")

        passTime(5.minutes - 1.seconds)
        repeat(100) { manager.accessToken() }
        assertEquals(1, strategy.calls.size, "still inside the interval")

        passTime(2.seconds)
        repeat(100) { manager.accessToken() }
        assertEquals(2, strategy.calls.size, "one more once the interval has passed")

        passTime(5.minutes + 1.seconds)
        repeat(100) { manager.accessToken() }
        assertEquals(3, strategy.calls.size)
    }

    @Test
    fun theCooldownFollowsTheManagersClockNotTheSchedulers() = runTest {

        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.BotProtection))
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        manager.accessToken()
        delay(10.minutes)
        repeat(100) { manager.accessToken() }
        assertEquals(1, strategy.calls.size, "the cooldown follows the manager's clock, not the scheduler's")
        passTime(10.minutes)
        manager.accessToken()
        assertEquals(2, strategy.calls.size)
    }

    @Test
    fun aHundredConcurrentAccessTokenCallsShareOneAttempt() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        val callers = List(100) { async { manager.accessToken() } }
        strategy.awaitCall()
        runCurrent()
        strategy.complete(LoginResult.Err(LoginError.Network(IllegalStateException("offline"))))
        assertTrue(callers.awaitAll().all { it == "t1" })
        assertEquals(1, strategy.calls.size)
        repeat(100) { manager.accessToken() }
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun hammeringRefreshAfterUnauthorizedAfterAFailureAttemptsOncePerInterval() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.BotProtection))
        val manager = restoredWith(tokenExpiringIn(30.hours), strategy)

        repeat(100) { assertEquals(RefreshOutcome.Failed(LoginError.BotProtection), manager.refreshAfterUnauthorized("t1")) }
        assertEquals(1, strategy.calls.size)

        passTime(5.minutes - 1.seconds)
        repeat(100) { manager.refreshAfterUnauthorized("t1") }
        assertEquals(1, strategy.calls.size)

        passTime(2.seconds)
        repeat(100) { manager.refreshAfterUnauthorized("t1") }
        assertEquals(2, strategy.calls.size)
        assertIs<SessionState.LoggedIn>(manager.state.value)
    }

    @Test
    fun bothEntryPointsShareOneCooldown() = runTest {

        val first = FakeLoginStrategy(LoginResult.Err(LoginError.Network(IllegalStateException("offline"))))
        val manager = restoredWith(tokenExpiringIn(1.hours), first)
        assertEquals("t1", manager.accessToken())
        assertIs<RefreshOutcome.Failed>(manager.refreshAfterUnauthorized("t1"))
        assertEquals(1, first.calls.size)

        clock.current = t0
        val second = FakeLoginStrategy(LoginResult.Err(LoginError.BotProtection))
        val other = restoredWith(tokenExpiringIn(1.hours), second, store = SessionStore(CountingSecretStore()))
        assertIs<RefreshOutcome.Failed>(other.refreshAfterUnauthorized("t1"))
        assertEquals("t1", other.accessToken())
        assertEquals(1, second.calls.size)
    }

    @Test
    fun rateLimitedRetryAfterExtendsTheWaitWithinBounds() = runTest {
        val cases = listOf<Pair<Duration?, Duration>>(
            null to 5.minutes,
            Duration.ZERO to 5.minutes,
            1.seconds to 5.minutes,
            10.minutes to 10.minutes,
            59.minutes to 59.minutes,
            2.hours to 1.hours,
            Duration.INFINITE to 1.hours,
        )
        for ((retryAfter, expectedWait) in cases) {
            clock.current = t0
            val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.RateLimited(retryAfter)), ok("t2"))
            val manager = restoredWith(tokenExpiringIn(1.hours), strategy, store = SessionStore(CountingSecretStore()))

            assertEquals("t1", manager.accessToken())
            passTime(expectedWait - 1.seconds)
            assertEquals("t1", manager.accessToken(), "retryAfter=$retryAfter: still waiting")
            assertEquals(1, strategy.calls.size, "retryAfter=$retryAfter: no attempt before $expectedWait")
            assertIs<SessionState.LoggedIn>(manager.state.value)

            passTime(2.seconds)
            assertEquals("t2", manager.accessToken(), "retryAfter=$retryAfter: attempt after $expectedWait")
            assertEquals(2, strategy.calls.size)
        }
    }

    @Test
    fun botProtectionAndFlowChangedGetTheSameCooldownAsNetworkErrors() = runTest {
        val errors = listOf<LoginError>(
            LoginError.BotProtection,
            LoginError.FlowChanged("session step returned 404"),
            LoginError.Network(LoginTransportException("HTTP 502")),
        )
        for (error in errors) {
            clock.current = t0
            val strategy = FakeLoginStrategy(LoginResult.Err(error), ok("t2"))
            val manager = restoredWith(tokenExpiringIn(1.hours), strategy, store = SessionStore(CountingSecretStore()))
            manager.accessToken()
            passTime(5.minutes - 1.seconds)
            manager.accessToken()
            assertEquals(1, strategy.calls.size, "$error: cooldown holds for the full interval")
            passTime(2.seconds)
            assertEquals("t2", manager.accessToken())
            assertEquals(2, strategy.calls.size)
        }
    }

    @Test
    fun aSuccessfulRenewalIsNotRepeatedOnEveryCallWhenTheNewTokenAlsoLooksExpiring() = runTest {

        val strategy = FakeLoginStrategy(ok("t2", 1.hours), ok("t3", 1.hours))
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)

        assertEquals("t2", manager.accessToken())
        repeat(100) { assertEquals("t2", manager.accessToken()) }
        assertEquals(1, strategy.calls.size)

        passTime(5.minutes + 1.seconds)
        assertEquals("t3", manager.accessToken())
        assertEquals(2, strategy.calls.size)
    }

    @Test
    fun manualLoginIsNeverThrottledAndClearsTheCooldown() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.BotProtection), ok("t2"))
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        assertEquals("t1", manager.accessToken())
        assertIs<LoginResult.Ok>(manager.login(credentials))
        assertEquals(2, strategy.calls.size)
        assertEquals("t2", manager.accessToken())
        assertEquals(SessionState.LoggedIn("kasia", t0 + 30.hours), manager.state.value)
    }

    @Test
    fun aFailedManualLoginDoesNotThrottleAutomaticRenewal() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.InvalidCredentials), ok("t2"))
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        assertEquals(LoginResult.Err(LoginError.InvalidCredentials), manager.login(Credentials("kasia", "not-the-password")))
        assertIs<SessionState.LoggedIn>(manager.state.value)
        assertEquals("t2", manager.accessToken(), "the stored session and password are untouched by a mistyped login")
        assertEquals(Credentials("kasia", FAKE_PASSWORD), strategy.calls.last())
    }

    @Test
    fun logoutDuringProactiveRenewalDiscardsTheLateSuccess() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        val pending = async { manager.accessToken() }
        strategy.awaitCall()
        val writesBeforeLogout = secrets.writes

        manager.logout()
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertNull(store.loadSession())
        assertNull(store.loadPassword())

        strategy.complete(ok("t2"))
        assertNull(pending.await(), "logged out: no token")
        advanceUntilIdle()

        assertEquals(SessionState.LoggedOut(null), manager.state.value, "the late result must not flip the state back")
        assertEquals(writesBeforeLogout, secrets.writes, "nothing was written after the logout")
        assertEquals(emptySet(), secrets.keys, "neither a session nor a password was persisted")
        assertNull(manager.accessToken())
    }

    @Test
    fun logoutDuringA401RefreshDiscardsTheLateSuccess() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(30.hours), strategy)
        val pending = async { manager.refreshAfterUnauthorized("t1") }
        strategy.awaitCall()
        val writesBeforeLogout = secrets.writes

        manager.logout()
        strategy.complete(ok("t2"))

        assertEquals(RefreshOutcome.LoggedOut, pending.await())
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertEquals(writesBeforeLogout, secrets.writes)
        assertEquals(emptySet(), secrets.keys)
    }

    @Test
    fun logoutDuringManualLoginDiscardsTheLateSuccess() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = manager(strategy)
        manager.restore()
        val pending = async { manager.login(credentials) }
        strategy.awaitCall()

        manager.logout()
        strategy.complete(ok("t1"))

        assertIs<LoginResult.Err>(pending.await(), "a login that was logged out underneath is not a success")
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
        assertEquals(0, secrets.writes, "no session and no password were persisted")
        assertEquals(emptySet(), secrets.keys)
        assertNull(manager.accessToken())
    }

    @Test
    fun aLateFailureAfterLogoutChangesNothing() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        val pending = async { manager.accessToken() }
        strategy.awaitCall()

        manager.logout()
        strategy.complete(LoginResult.Err(LoginError.InvalidCredentials))

        assertNull(pending.await())
        assertEquals(SessionState.LoggedOut(null), manager.state.value, "not LoggedOut(InvalidCredentials): the user logged out first")
    }

    @Test
    fun aStaleRenewalNeverOverwritesALaterLogin() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        val stale = async { manager.accessToken() }
        strategy.awaitCall()

        manager.logout()
        val newPassword = FAKE_OTHER_PASS
        val relogin = async { manager.login(Credentials("kasia", newPassword)) }
        strategy.awaitCall()
        strategy.complete(ok("t3"), index = 1)
        assertIs<LoginResult.Ok>(relogin.await())

        strategy.complete(ok("t2"), index = 0)
        assertEquals("t3", stale.await(), "the waiter gets the session that is actually current")
        assertEquals("t3", store.loadSession()?.accessToken)
        assertEquals(newPassword, store.loadPassword())
        assertEquals(SessionState.LoggedIn("kasia", t0 + 30.hours), manager.state.value)
    }

    @Test
    fun aStaleInvalidCredentialsNeverEndsALaterSession() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        val stale = async { manager.accessToken() }
        strategy.awaitCall()

        manager.logout()
        val newPassword = FAKE_OTHER_PASS
        val relogin = async { manager.login(Credentials("kasia", newPassword)) }
        strategy.awaitCall()
        strategy.complete(ok("t3"), index = 1)
        relogin.await()

        strategy.complete(LoginResult.Err(LoginError.InvalidCredentials), index = 0)
        assertEquals("t3", stale.await())
        assertEquals(newPassword, store.loadPassword(), "the new password is not forgotten because the old one was wrong")
        assertEquals("t3", store.loadSession()?.accessToken)
        assertIs<SessionState.LoggedIn>(manager.state.value)
    }

    @Test
    fun manyConcurrentRejectionsShareOneLoginAndOneToken() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(30.hours), strategy)
        val waiters = List(25) { async { manager.refreshAfterUnauthorized("t1") } }
        strategy.awaitCall()
        runCurrent()
        assertEquals(1, strategy.calls.size, "all callers wait on the one login")

        strategy.complete(ok("t2"))
        val outcomes = waiters.awaitAll()
        assertTrue(outcomes.all { it == RefreshOutcome.Refreshed("t2") }, outcomes.toString())
        assertEquals(1, strategy.calls.size)
        assertEquals("t2", store.loadSession()?.accessToken)
    }

    @Test
    fun aProactiveRenewalAndA401ShareOneLogin() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        val proactive = async { manager.accessToken() }
        val rejected = async { manager.refreshAfterUnauthorized("t1") }
        strategy.awaitCall()
        runCurrent()
        strategy.complete(ok("t2"))
        assertEquals("t2", proactive.await())
        assertEquals(RefreshOutcome.Refreshed("t2"), rejected.await())
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun cancellingTheCallerThatStartedTheLoginDoesNotAffectTheOthers() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(30.hours), strategy)
        val starter = async { manager.refreshAfterUnauthorized("t1") }
        val others = List(2) { async { manager.refreshAfterUnauthorized("t1") } }
        strategy.awaitCall()
        runCurrent()

        starter.cancelAndJoin()
        assertTrue(starter.isCancelled)
        strategy.complete(ok("t2"))

        assertEquals(listOf(RefreshOutcome.Refreshed("t2"), RefreshOutcome.Refreshed("t2")), others.awaitAll())
        assertEquals(1, strategy.calls.size)
        assertEquals("t2", store.loadSession()?.accessToken)
        assertIs<SessionState.LoggedIn>(manager.state.value)
    }

    @Test
    fun cancellingAWaiterThatJoinedDoesNotAffectTheOthers() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(30.hours), strategy)
        val starter = async { manager.refreshAfterUnauthorized("t1") }
        val joiners = List(3) { async { manager.refreshAfterUnauthorized("t1") } }
        strategy.awaitCall()
        runCurrent()

        joiners[1].cancelAndJoin()
        strategy.complete(ok("t2"))

        assertEquals(RefreshOutcome.Refreshed("t2"), starter.await())
        assertEquals(RefreshOutcome.Refreshed("t2"), joiners[0].await())
        assertEquals(RefreshOutcome.Refreshed("t2"), joiners[2].await())
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun cancellingEveryWaiterStillLetsTheRenewalFinishAndPersist() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(30.hours), strategy)
        val waiters = List(3) { async { manager.refreshAfterUnauthorized("t1") } }
        strategy.awaitCall()
        runCurrent()

        waiters.forEach { it.cancelAndJoin() }
        strategy.complete(ok("t2"))
        advanceUntilIdle()

        assertEquals("t2", store.loadSession()?.accessToken, "the renewal belongs to the manager, not to a caller")
        assertEquals(SessionState.LoggedIn("kasia", t0 + 30.hours), manager.state.value)
        assertEquals(RefreshOutcome.Refreshed("t2"), manager.refreshAfterUnauthorized("t1"))
        assertEquals(1, strategy.calls.size)
    }

    @Test
    fun aFreshTokenRejectedByManyCallersAtOnceIsNotReloggedInAgain() = runTest {
        val strategy = FakeLoginStrategy(ok("t2"), ok("t3"))
        val manager = restoredWith(tokenExpiringIn(30.hours), strategy)
        assertEquals(RefreshOutcome.Refreshed("t2"), manager.refreshAfterUnauthorized("t1"))

        passTime(30.seconds)
        val outcomes = List(5) { async { manager.refreshAfterUnauthorized("t2") } }.awaitAll()
        assertTrue(outcomes.all { it == RefreshOutcome.LoggedOut }, outcomes.toString())
        assertEquals(1, strategy.calls.size, "no second login for a token issued 30 s ago")
        assertIs<SessionState.LoggedOut>(manager.state.value)
        assertEquals(emptySet(), secrets.keys, "logged out means nothing is stored")
    }

    @Test
    fun policyDoesNotDependOnTheWordingOfFlowChangedDetail() = runTest {
        val details = listOf(
            "invalid credentials",
            "callback redirected with error=CredentialsSignin",
            "wrong password",
            "session expired",
            "the API rejected a token issued 1s ago",
            "",
        )
        for (detail in details) {
            clock.current = t0
            val error = LoginError.FlowChanged(detail)

            val proactiveStore = SessionStore(CountingSecretStore())
            val proactiveStrategy = FakeLoginStrategy(LoginResult.Err(error), ok("t2"))
            val proactive = restoredWith(tokenExpiringIn(1.hours), proactiveStrategy, store = proactiveStore)
            assertEquals("t1", proactive.accessToken(), "detail='$detail'")
            assertEquals(SessionState.LoggedIn("kasia", t0 + 1.hours), proactive.state.value, "detail='$detail'")
            assertEquals(FAKE_PASSWORD, proactiveStore.loadPassword(), "detail='$detail'")
            passTime(5.minutes - 1.seconds)
            proactive.accessToken()
            assertEquals(1, proactiveStrategy.calls.size, "same cooldown whatever the wording: '$detail'")

            clock.current = t0
            val refreshStore = SessionStore(CountingSecretStore())
            val refreshStrategy = FakeLoginStrategy(LoginResult.Err(error))
            val refreshed = restoredWith(tokenExpiringIn(30.hours), refreshStrategy, store = refreshStore)
            assertEquals(RefreshOutcome.Failed(error), refreshed.refreshAfterUnauthorized("t1"), "detail='$detail'")
            assertIs<SessionState.LoggedIn>(refreshed.state.value)
            assertEquals("t1", refreshStore.loadSession()?.accessToken)
            assertEquals(FAKE_PASSWORD, refreshStore.loadPassword())
        }
    }

    @Test
    fun theStateNeverCarriesATokenOrACause() = runTest {
        val secretToken = FAKE_TOKEN
        val states = mutableListOf<SessionState>()

        val failing = restoredWith(tokenExpiringIn(1.hours, secretToken), FakeLoginStrategy(LoginResult.Err(LoginError.Network(IllegalStateException(FAKE_PASSWORD)))))
        failing.accessToken()
        states += failing.state.value

        val ended = restoredWith(
            tokenExpiringIn(1.hours, secretToken),
            FakeLoginStrategy(LoginResult.Err(LoginError.InvalidCredentials)),
            store = SessionStore(CountingSecretStore()),
        )
        ended.accessToken()
        states += ended.state.value

        val loggedIn = manager(FakeLoginStrategy(ok(secretToken)))
        loggedIn.login(credentials)
        states += loggedIn.state.value

        for (state in states) {
            assertFalse(secretToken in state.toString(), "token in $state")
            assertFalse(FAKE_PASSWORD in state.toString(), "password in $state")
            if (state is SessionState.LoggedOut) {
                val reason = state.reason
                assertTrue(reason == null || reason == LoginError.InvalidCredentials || reason is LoginError.FlowChanged, "unexpected reason $reason")
            }
        }
    }

    @Test
    fun aBackwardsClockStepCannotStretchTheCooldown() = runTest {
        val cases = listOf(

            LoginError.BotProtection to 30.minutes,
            LoginError.RateLimited(20.minutes) to 10.minutes,
        )
        for ((error, stepBack) in cases) {
            clock.current = t0
            val strategy = FakeLoginStrategy(LoginResult.Err(error), ok("t2"))
            val manager = restoredWith(tokenExpiringIn(1.hours), strategy, store = SessionStore(CountingSecretStore()))
            assertEquals("t1", manager.accessToken())
            assertEquals(1, strategy.calls.size)

            passTime(-stepBack)
            assertEquals("t2", manager.accessToken(), "$error: a cooldown that starts in the future is not believed")
            assertEquals(2, strategy.calls.size)
        }
    }

    @Test
    fun aCooldownStillHoldsWhenTheClockStandsStillOrMovesForward() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.BotProtection), ok("t2"))
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        manager.accessToken()
        repeat(3) { manager.accessToken() }
        passTime(4.minutes + 59.seconds)
        manager.accessToken()
        assertEquals(1, strategy.calls.size)
        passTime(2.seconds)
        assertEquals("t2", manager.accessToken())
        assertEquals(2, strategy.calls.size)
    }

    @Test
    fun twoConcurrentLoginsDoNotDropEachOther() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = manager(strategy)
        manager.restore()
        val first = async { manager.login(credentials) }
        val second = async { manager.login(credentials) }
        strategy.awaitCall()
        strategy.awaitCall()
        strategy.complete(ok("t1"), index = 0)
        strategy.complete(ok("t2"), index = 1)
        assertIs<LoginResult.Ok>(first.await())
        assertIs<LoginResult.Ok>(second.await())
        assertEquals("t2", manager.accessToken(), "the last one to arrive is the session")
        assertEquals("t2", store.loadSession()?.accessToken)
    }

    @Test
    fun aLoginThatReplacesTheSessionVoidsARenewalInFlight() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        val renewal = async { manager.accessToken() }
        strategy.awaitCall()

        val newPassword = FAKE_OTHER_PASS
        val login = async { manager.login(Credentials("kasia", newPassword)) }
        strategy.awaitCall()
        strategy.complete(ok("t3"), index = 1)
        assertIs<LoginResult.Ok>(login.await())

        strategy.complete(LoginResult.Err(LoginError.InvalidCredentials), index = 0)
        assertEquals("t3", renewal.await())
        assertEquals(newPassword, store.loadPassword(), "the stale answer about the old password changes nothing")
        assertEquals("t3", store.loadSession()?.accessToken)
        assertIs<SessionState.LoggedIn>(manager.state.value)
    }

    @Test
    fun loggingInWithRememberPasswordReenablesAutomaticRenewal() = runTest {
        val strategy = FakeLoginStrategy(ok("t2", 1.hours), ok("t3"))
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy, password = null)
        assertEquals("t1", manager.accessToken())
        assertEquals(0, strategy.calls.size, "no password, no automatic attempt")

        assertIs<LoginResult.Ok>(manager.login(credentials, rememberPassword = true))
        assertEquals(1, strategy.calls.size)
        passTime(5.minutes + 1.seconds)
        assertEquals("t3", manager.accessToken())
        assertEquals(2, strategy.calls.size)
        assertEquals(FAKE_PASSWORD, strategy.calls.last().password)
    }

    @Test
    fun aStrategyThatThrowsIsAFailedAttemptNotACrash() = runTest {
        val throwing = object : LoginStrategy {
            var calls = 0
            override suspend fun login(credentials: Credentials): LoginResult {
                calls++
                throw IllegalStateException("boom, the password was ${credentials.password}")
            }
        }
        val manager = restoredWith(tokenExpiringIn(1.hours), throwing)

        assertEquals("t1", manager.accessToken())
        repeat(50) { manager.accessToken() }
        assertEquals(1, throwing.calls, "and it is throttled like any other failure")
        assertIs<SessionState.LoggedIn>(manager.state.value)

        val result = manager.login(credentials)
        val error = assertIs<LoginResult.Err>(result).error
        assertIs<LoginError.Network>(error)
        assertFalse(FAKE_PASSWORD in result.toString(), "the exception message is not carried")
        assertFalse(FAKE_PASSWORD in (error.cause.message ?: ""), "nor is it reachable through the cause")
        val refreshed = manager.refreshAfterUnauthorized("t1")
        assertIs<RefreshOutcome.Failed>(refreshed)
        assertFalse(FAKE_PASSWORD in refreshed.toString())
    }

    @Test
    fun aCancellationExceptionInsideTheStrategyIsAFailureNotACancellation() = runTest {
        val strategy = object : LoginStrategy {
            override suspend fun login(credentials: Credentials): LoginResult =
                throw kotlin.coroutines.cancellation.CancellationException("engine gave up")
        }
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        assertEquals("t1", manager.accessToken())
        assertIs<LoginResult.Err>(manager.login(credentials))
        assertIs<SessionState.LoggedIn>(manager.state.value)
    }

    @Test
    fun cancellingTheCallerOfLoginPropagatesAndPersistsNothing() = runTest(timeout = 20.seconds) {
        val strategy = ControllableLoginStrategy()
        val manager = manager(strategy)
        manager.restore()
        val job = launch { manager.login(credentials) }
        strategy.awaitCall()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        strategy.complete(ok("t1"))
        advanceUntilIdle()
        assertEquals(0, secrets.writes)
        assertEquals(SessionState.LoggedOut(null), manager.state.value)
    }

    @Test
    fun aMisbehavingStoreCannotCrashOrHangARenewal() = runTest {

        class ExplodingStore : SecretStore {
            val inner = CountingSecretStore()
            var passwordReads = 0
            override suspend fun read(key: String): String? {
                if (key == SessionStore.KEY_PASSWORD) {
                    passwordReads++
                    throw IllegalStateException("store on fire, password=$FAKE_PASSWORD")
                }
                return inner.read(key)
            }
            override suspend fun write(key: String, value: String) = inner.write(key, value)
            override suspend fun remove(key: String) = inner.remove(key)
        }

        val exploding = ExplodingStore()
        val explodingStore = SessionStore(exploding)
        explodingStore.saveSession(tokenExpiringIn(1.hours))
        val manager = manager(FakeLoginStrategy(ok("never")), explodingStore)
        manager.restore()

        assertEquals("t1", manager.accessToken())
        repeat(50) { assertEquals("t1", manager.accessToken()) }
        assertEquals(1, exploding.passwordReads, "one attempt, then the cooldown")
        assertIs<SessionState.LoggedIn>(manager.state.value)
        assertEquals("t1", explodingStore.loadSession()?.accessToken)
    }

    @Test
    fun aClockThatJumpsBackwardsDoesNotFreezeRenewals() = runTest {
        val strategy = FakeLoginStrategy(LoginResult.Err(LoginError.BotProtection), ok("t2"))
        val manager = restoredWith(tokenExpiringIn(1.hours), strategy)
        assertEquals("t1", manager.accessToken())
        assertEquals("t1", manager.accessToken())
        assertEquals(1, strategy.calls.size)

        passTime((-2).hours)
        assertEquals("t2", manager.accessToken(), "a cooldown far in the future is not believed")
        assertEquals(2, strategy.calls.size)
    }

    @Test
    fun aNonPositiveRetryIntervalOrANegativeFreshWindowIsRejected() {
        val strategy = FakeLoginStrategy(ok("never"))
        assertFailsWith<IllegalArgumentException> { SessionManager(strategy, store, clock, renewRetryInterval = Duration.ZERO) }
        assertFailsWith<IllegalArgumentException> { SessionManager(strategy, store, clock, renewRetryInterval = (-1).minutes) }
        assertFailsWith<IllegalArgumentException> { SessionManager(strategy, store, clock, freshTokenWindow = (-1).seconds) }
    }

    @Test
    fun theDefaultWorkContextRenewsOnRealDispatchers() = runTest {
        val strategy = FakeLoginStrategy(ok("t2"))
        store.saveSession(tokenExpiringIn(1.hours))
        store.savePassword(FAKE_PASSWORD)
        val manager = SessionManager(strategy, store, clock)
        manager.restore()
        assertEquals("t2", manager.accessToken())
        assertEquals(1, strategy.calls.size)
    }
}
