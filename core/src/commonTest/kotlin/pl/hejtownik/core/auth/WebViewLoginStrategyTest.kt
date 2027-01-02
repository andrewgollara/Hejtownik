package pl.hejtownik.core.auth

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WebViewLoginStrategyTest {
    private class FakeDriver(
        var outcome: WebSignInOutcome = WebSignInOutcome.Submitted,

        val jar: Map<String, String> = mapOf(
            "__Secure-authjs.session-token" to FAKE_SESSION_COOKIE,
            "sesscookie" to "1790751779.008.40|6e49",
            "__Host-authjs.csrf-token" to "$FAKE_CSRF%7Chash",
            "tracking" to "should-never-be-read",
        ),
    ) : WebLoginDriver {
        val urls = mutableListOf<String>()
        val typed = mutableListOf<Pair<String, String>>()
        val asked = mutableListOf<String>()
        var cleared = 0
        var failWith: Throwable? = null

        override suspend fun signIn(loginUrl: String, username: String, password: String): WebSignInOutcome {
            urls += loginUrl
            typed += username to password
            failWith?.let { throw it }
            return outcome
        }

        override suspend fun cookies(siteUrl: String, acceptCookie: (String) -> Boolean): Map<String, String> =
            jar.filterKeys { name -> acceptCookie(name).also { if (it) asked += name } }

        override suspend fun clear() {
            cleared++
        }
    }

    private val server = FakeAuthServer()
    private val logger = RecordingLogger()
    private val webLogin = HejtoWebLogin(testClient(server.engine), userAgent = "Hejtownik/0.1 (test)", logger = logger)
    private val credentials = Credentials("kasia", FAKE_PASSWORD)

    private fun strategy(driver: WebLoginDriver) = WebViewLoginStrategy(driver, webLogin, logger = logger)

    @Test
    fun signsInInTheWebViewAndRunsStepThreeForTheSameSession() = runTest {
        val driver = FakeDriver()
        val session = assertIs<LoginResult.Ok>(strategy(driver).login(credentials)).session
        assertEquals(FAKE_TOKEN, session.accessToken)
        assertEquals("kasia", session.username)
        assertEquals(listOf("https://www.hejto.pl/logowanie"), driver.urls)
        assertEquals(listOf("kasia" to FAKE_PASSWORD), driver.typed)

        assertEquals(listOf("/api/auth/session"), server.requests.map { it.url.encodedPath })
        val sent = server.requests.single().headers[HttpHeaders.Cookie].orEmpty()
        assertTrue("__Secure-authjs.session-token=$FAKE_SESSION_COOKIE" in sent, sent)
        assertFalse("tracking" in sent || "csrf" in sent, "only session cookie names leave the web view: $sent")
        assertEquals(setOf("__Secure-authjs.session-token", "sesscookie"), session.cookies.keys)
        assertEquals(1, driver.cleared)
    }

    @Test
    fun onlySessionCookieNamesAreEverRead() = runTest {
        val driver = FakeDriver()
        strategy(driver).login(credentials)
        assertEquals(setOf("__Secure-authjs.session-token", "sesscookie"), driver.asked.toSet())
    }

    @Test
    fun thePasswordIsNeverLoggedOrPutInAnError() = runTest {
        val results = listOf(
            strategy(FakeDriver()).login(credentials),
            strategy(FakeDriver(WebSignInOutcome.Challenge)).login(credentials),
            strategy(FakeDriver().also { it.failWith = IllegalStateException(FAKE_PASSWORD) }).login(credentials),
        )
        for (r in results) assertFalse(FAKE_PASSWORD in r.toString(), r.toString())
        val logged = logger.lines.joinToString("\n")
        for (secret in listOf(FAKE_PASSWORD, FAKE_TOKEN, FAKE_SESSION_COOKIE, FAKE_CSRF, "1790751779.008.40|6e49")) {
            assertFalse(secret in logged, "log must not contain $secret")
        }
    }

    @Test
    fun pageOutcomesBecomeTheSameErrorsAsThePlainLogin() = runTest {
        suspend fun error(outcome: WebSignInOutcome) = (strategy(FakeDriver(outcome)).login(credentials) as LoginResult.Err).error
        assertEquals(LoginError.BotProtection, error(WebSignInOutcome.Challenge))
        assertEquals(LoginError.InvalidCredentials, error(WebSignInOutcome.CredentialsRejected))
        assertIs<LoginError.FlowChanged>(error(WebSignInOutcome.FormNotFound))
        assertIs<LoginError.Network>(error(WebSignInOutcome.TimedOut))
        assertTrue(server.requests.isEmpty(), "no request is made when the page did not sign in")
    }

    @Test
    fun noSessionCookieAfterSubmitIsAChangedFlow() = runTest {
        val driver = FakeDriver(jar = mapOf("sesscookie" to "x", "tracking" to "y"))
        assertIs<LoginError.FlowChanged>((strategy(driver).login(credentials) as LoginResult.Err).error)
        assertTrue(server.requests.isEmpty())
        assertEquals(1, driver.cleared)
    }

    @Test
    fun aBadStepThreeIsReportedAndCookiesAreStillCleared() = runTest {
        server.sessionStatus = HttpStatusCode.ServiceUnavailable
        server.sessionBody = "busy"
        val driver = FakeDriver()
        assertIs<LoginResult.Err>(strategy(driver).login(credentials))
        assertEquals(1, driver.cleared)
    }

    @Test
    fun aThrowingDriverNeverEscapesAndStillClears() = runTest {
        val driver = FakeDriver().also { it.failWith = IllegalStateException("boom $FAKE_PASSWORD") }
        val err = (strategy(driver).login(credentials) as LoginResult.Err).error
        assertIs<LoginError.Network>(err)
        assertFalse(FAKE_PASSWORD in err.toString())
        assertEquals(1, driver.cleared)
    }

    @Test
    fun aCancellationFromInsideTheDriverIsAFailureNotACancellation() = runTest {
        val driver = FakeDriver().also { it.failWith = CancellationException("engine gave up") }
        assertIs<LoginResult.Err>(strategy(driver).login(credentials))
        assertEquals(1, driver.cleared)
    }

    @Test
    fun theSignInUrlMustBeHttpsOnTheSite() {
        val driver = FakeDriver()
        assertTrue(runCatching { WebViewLoginStrategy(driver, webLogin, baseUrl = "http://www.hejto.pl") }.isFailure)
        assertTrue(runCatching { WebViewLoginStrategy(driver, webLogin, loginPath = "//evil.example/x") }.isFailure)
    }



    private class Scripted(val result: LoginResult) : LoginStrategy {
        var calls = 0
        override suspend fun login(credentials: Credentials): LoginResult = result.also { calls++ }
    }

    private val ok = LoginResult.Ok(Session("t", null, 1_800_000_000_000L, "kasia"))

    @Test
    fun theFallbackRunsOnlyForBotProtectionAndAChangedFlow() = runTest {
        suspend fun run(first: LoginResult): Pair<LoginResult, Int> {
            val fallback = Scripted(ok)
            val result = FallbackLoginStrategy(Scripted(first), fallback).login(credentials)
            return result to fallback.calls
        }
        assertEquals(ok to 1, run(LoginResult.Err(LoginError.BotProtection)))
        assertEquals(ok to 1, run(LoginResult.Err(LoginError.FlowChanged("x"))))
        assertEquals(0, run(LoginResult.Err(LoginError.InvalidCredentials)).second)
        assertEquals(0, run(LoginResult.Err(LoginError.RateLimited(null))).second)
        assertEquals(0, run(LoginResult.Err(LoginError.Network(RuntimeException()))).second)
        assertEquals(0, run(ok).second)
    }



    private val noForm = LoginResult.Err(LoginError.FlowChanged("login form not found in the web view"))

    @Test
    fun throughARouteTheHeldWebViewsNoFormKeepsTheRefusalAsTheReason() = runTest {
        val refusal = LoginResult.Err(LoginError.BotProtection)
        assertEquals(refusal, FallbackLoginStrategy(Scripted(refusal), Scripted(noForm), routed = { true }).login(credentials))

        assertEquals(noForm, FallbackLoginStrategy(Scripted(refusal), Scripted(noForm), routed = { false }).login(credentials))

        assertEquals(ok, FallbackLoginStrategy(Scripted(refusal), Scripted(ok), routed = { true }).login(credentials))
        val wrong = LoginResult.Err(LoginError.InvalidCredentials)
        assertEquals(wrong, FallbackLoginStrategy(Scripted(refusal), Scripted(wrong), routed = { true }).login(credentials))

        val changed = LoginResult.Err(LoginError.FlowChanged("x"))
        assertEquals(noForm, FallbackLoginStrategy(Scripted(changed), Scripted(noForm), routed = { true }).login(credentials))
    }
}
