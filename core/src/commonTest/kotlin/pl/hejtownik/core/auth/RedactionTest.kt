@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.auth

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class RedactionTest {

    private val secrets = listOf(FAKE_PASSWORD, FAKE_TOKEN, FAKE_REFRESH_TOKEN, FAKE_SESSION_COOKIE, FAKE_CSRF)

    private fun assertNoSecretIn(produced: List<String>) {
        for (text in produced) for (secret in secrets) {
            assertTrue(secret !in text, "secret '${secret.take(6)}...' leaked into: $text")
        }
    }

    @Test
    fun theCheckerCatchesALeakOfEachSecret() {
        for (secret in secrets) {
            val logger = RecordingLogger()
            logger.log("session: a perfectly innocent line")
            logger.log("session: renewing with $secret")
            val failure = assertFails { assertNoSecretIn(logger.lines) }
            val message = failure.message.orEmpty()
            assertTrue("leaked" in message && secret.take(6) in message, "unexpected failure for '${secret.take(6)}...': $message")
        }

        assertNoSecretIn(listOf("session: login ok, remember=true", "Credentials(username=kasia, password=<redacted>)"))
    }

    private fun collectFrom(logger: RecordingLogger, manager: SessionManager, vararg results: Any?): List<String> =
        logger.lines + manager.state.value.toString() + results.map { it.toString() }

    @Test
    fun successfulLoginAndRenewalLeakNothing() = runTest {
        val server = FakeAuthServer()
        val logger = RecordingLogger()
        val login = HejtoWebLogin(testClient(server.engine), "Hejtownik/0.1 (test)", logger = logger)
        val clock = FakeClock(Instant.fromEpochMilliseconds(FAKE_EXPIRY_MS - 3_600_000L))
        val manager = SessionManager(login, SessionStore(InMemorySecretStore()), clock, logger)

        val result = manager.login(Credentials("kasia", FAKE_PASSWORD))
        clock.current += 6.minutes
        val renewed = manager.accessToken()
        val refreshed = manager.refreshAfterUnauthorized("not-the-current-token")

        assertEquals(2, server.requests.count { it.url.encodedPath == "/api/auth/csrf" }, "the renewal must have logged in again")
        assertEquals(FAKE_TOKEN, renewed)
        assertNoSecretIn(collectFrom(logger, manager, result, refreshed))
    }

    @Test
    fun everyFailurePathLeaksNothing() = runTest {
        val logger = RecordingLogger()
        val produced = mutableListOf<String>()

        suspend fun runFailure(configure: FakeAuthServer.() -> Unit) {
            val server = FakeAuthServer().apply(configure)
            val login = HejtoWebLogin(testClient(server.engine), "Hejtownik/0.1 (test)", logger = logger)
            val manager = SessionManager(login, SessionStore(InMemorySecretStore()), logger = logger)
            val result = manager.login(Credentials("kasia", FAKE_PASSWORD))
            produced += collectFrom(logger, manager, result)
        }

        runFailure {
            callbackHeaders = listOf(HttpHeaders.Location to "https://www.hejto.pl/api/auth/signin?error=CredentialsSignin")
        }
        runFailure {
            callbackStatus = HttpStatusCode.OK
            callbackBody = "echo: $FAKE_PASSWORD $FAKE_CSRF"
            callbackHeaders = listOf(HttpHeaders.ContentType to "text/html")
        }
        runFailure {
            sessionBody = """{"accessToken":{"oops":"$FAKE_TOKEN"},"accessTokenExpiry":"$FAKE_TOKEN"}"""
        }
        runFailure {
            sessionBody = """{"accessToken":"$FAKE_TOKEN"}"""
        }
        runFailure {

            failWith = IOException("socket closed while sending password=$FAKE_PASSWORD")
        }
        runFailure {
            csrfStatus = HttpStatusCode.Forbidden
            csrfBody = "<html>$FAKE_CSRF</html>"
            csrfHeaders = listOf(HttpHeaders.ContentType to "text/html", "cf-mitigated" to "challenge")
        }

        assertTrue(produced.isNotEmpty())
        assertNoSecretIn(produced)
        assertTrue(logger.lines.size >= 6, "every flow must log something: ${logger.lines}")
    }

    @Test
    fun silentRenewalAndRefreshFailuresLeakNothing() = runTest {
        val logger = RecordingLogger()
        val produced = mutableListOf<String>()

        suspend fun runRenewalFailure(configure: FakeAuthServer.() -> Unit) {
            val server = FakeAuthServer().apply(configure)
            val clock = FakeClock(Instant.fromEpochMilliseconds(FAKE_EXPIRY_MS - 3_600_000L))
            val store = SessionStore(InMemorySecretStore())
            store.saveSession(
                Session(
                    accessToken = FAKE_TOKEN,
                    refreshToken = FAKE_REFRESH_TOKEN,
                    expiresAtEpochMillis = FAKE_EXPIRY_MS,
                    username = "kasia",
                    cookies = mapOf("__Secure-authjs.session-token" to FAKE_SESSION_COOKIE, "sesscookie" to FAKE_CSRF),
                ),
            )
            store.savePassword(FAKE_PASSWORD)
            val login = HejtoWebLogin(testClient(server.engine), "Hejtownik/0.1 (test)", logger = logger)
            val manager = SessionManager(login, store, clock, logger)
            manager.restore()

            val proactive = manager.accessToken()
            clock.current += 6.minutes
            val rejected = manager.refreshAfterUnauthorized(FAKE_TOKEN)

            produced += collectFrom(logger, manager, "handed out a token: ${proactive != null}", rejected, store.loadSession())
        }

        runRenewalFailure {
            callbackHeaders = listOf(HttpHeaders.Location to "https://www.hejto.pl/api/auth/signin?error=CredentialsSignin")
        }
        runRenewalFailure {
            failWith = IOException("socket closed while sending password=$FAKE_PASSWORD token=$FAKE_TOKEN")
        }
        runRenewalFailure {
            csrfStatus = HttpStatusCode.TooManyRequests
            csrfBody = "slow down $FAKE_CSRF"
            csrfHeaders = listOf(HttpHeaders.RetryAfter to "120")
        }
        runRenewalFailure {
            csrfStatus = HttpStatusCode.Forbidden
            csrfBody = "<html>$FAKE_CSRF</html>"
            csrfHeaders = listOf(HttpHeaders.ContentType to "text/html", "cf-mitigated" to "challenge")
        }
        runRenewalFailure {
            sessionBody = """{"accessToken":"$FAKE_TOKEN"}"""
        }
        runRenewalFailure {
            csrfStatus = HttpStatusCode.BadGateway
            csrfBody = "<html>$FAKE_PASSWORD</html>"
        }

        assertTrue(produced.isNotEmpty())
        assertNoSecretIn(produced)
        assertTrue(logger.lines.any { "renewal failed" in it }, "renewal failures are logged by type: ${logger.lines}")
    }
}
