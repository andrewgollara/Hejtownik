@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.auth

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class HejtoWebLoginTest {

    private val server = FakeAuthServer()
    private val logger = RecordingLogger()
    private val login = HejtoWebLogin(testClient(server.engine), userAgent = "Hejtownik/0.1 (test)", logger = logger)
    private val credentials = Credentials("kasia", FAKE_PASSWORD)

    @Test
    fun successfulLoginThreadsCookiesAndReturnsSession() = runTest {
        val result = login.login(credentials)

        val session = assertIs<LoginResult.Ok>(result).session
        assertEquals(FAKE_TOKEN, session.accessToken)
        assertNull(session.refreshToken, "the refresh token is not kept: nothing consumes it and it would only be one more stored secret")
        assertEquals(Instant.fromEpochMilliseconds(FAKE_EXPIRY_MS), session.expiresAt)
        assertEquals("kasia", session.username)
        assertEquals(FAKE_SESSION_COOKIE, session.cookies["__Secure-authjs.session-token"])

        assertEquals(listOf("/api/auth/csrf", "/api/auth/callback/credentials", "/api/auth/session"), server.requests.map { it.url.encodedPath })
        assertEquals(HttpMethod.Post, server.requestTo("/api/auth/callback/credentials").method)

        val step2Cookies = server.requestTo("/api/auth/callback/credentials").headers[HttpHeaders.Cookie].orEmpty()
        assertTrue("sesscookie=1790751779.008.40|6e49" in step2Cookies, step2Cookies)
        assertTrue("__Host-authjs.csrf-token=$FAKE_CSRF%7Chash" in step2Cookies, step2Cookies)
        assertTrue("__Secure-authjs.callback-url=https%3A%2F%2Fwww.hejto.pl" in step2Cookies, step2Cookies)

        val step3Cookies = server.requestTo("/api/auth/session").headers[HttpHeaders.Cookie].orEmpty()
        assertTrue("__Secure-authjs.session-token=$FAKE_SESSION_COOKIE" in step3Cookies, step3Cookies)
        assertTrue("sesscookie=" in step3Cookies, step3Cookies)
        assertTrue("__Host-authjs.csrf-token=" in step3Cookies, step3Cookies)


        assertEquals(setOf("__Secure-authjs.session-token", "sesscookie"), session.cookies.keys)


        assertTrue(logger.lines.isNotEmpty())
        val logged = logger.lines.joinToString("\n")
        for (secret in listOf(FAKE_PASSWORD, FAKE_TOKEN, FAKE_REFRESH_TOKEN, FAKE_SESSION_COOKIE, FAKE_CSRF, "1790751779.008.40|6e49", "%7Chash")) {
            assertFalse(secret in logged, "log must not contain $secret: $logged")
        }
    }

    @Test
    fun formBodyEncodesSpecialCharacterPassword() = runTest {
        login.login(credentials)

        val body = server.bodies[1]
        val form = parseQueryString(body)
        assertEquals(FAKE_PASSWORD, form["password"])
        assertEquals("kasia", form["username"])
        assertEquals(FAKE_CSRF, form["csrfToken"])
        assertEquals("true", form["json"])
        assertFalse("*V!\"" in body, "raw password characters must be percent-encoded: $body")
        assertTrue("password=p%256m" in body, "the percent sign must be encoded as %25: $body")
        assertEquals("application/x-www-form-urlencoded", server.requestTo("/api/auth/callback/credentials").body.contentType?.withoutParameters()?.toString())
    }

    @Test
    fun politeHeadersOnEveryStep() = runTest {
        login.login(credentials)
        for (request in server.requests) {
            assertEquals("Hejtownik/0.1 (test)", request.headers[HttpHeaders.UserAgent], request.url.toString())
            assertEquals("pl-PL", request.headers[HttpHeaders.AcceptLanguage], request.url.toString())
            assertEquals("application/json", request.headers[HttpHeaders.Accept], request.url.toString())
            assertNull(request.headers["X-Auth-Return-Redirect"], request.url.toString())
            assertEquals("1", request.headers["Sec-GPC"], request.url.toString())
            assertEquals("1", request.headers["DNT"], request.url.toString())
        }
    }

    @Test
    fun wrongPasswordYieldsInvalidCredentialsWithoutSessionStep() = runTest {
        server.callbackHeaders = listOf(
            HttpHeaders.Location to "https://www.hejto.pl/api/auth/signin?error=CredentialsSignin&code=credentials",
            HttpHeaders.SetCookie to "__Host-authjs.csrf-token=$FAKE_CSRF%7Chash; Path=/; HttpOnly; Secure; SameSite=Lax",
        )
        val result = login.login(credentials)
        assertEquals(LoginResult.Err(LoginError.InvalidCredentials), result)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun clearedSessionCookieWithCredentialsErrorIsInvalidCredentials() = runTest {
        server.callbackHeaders = listOf(
            HttpHeaders.Location to "https://www.hejto.pl/api/auth/signin?error=CredentialsSignin",
            HttpHeaders.SetCookie to "__Secure-authjs.session-token=; Path=/; Max-Age=0; HttpOnly; Secure",
        )
        assertEquals(LoginResult.Err(LoginError.InvalidCredentials), login.login(credentials))
    }

    @Test
    fun chunkedSessionCookiesCountAsSuccessAndAreReplayed() = runTest {
        server.callbackHeaders = listOf(
            HttpHeaders.Location to "https://www.hejto.pl/",
            HttpHeaders.SetCookie to "__Secure-authjs.session-token.0=CHUNK-ZERO; Path=/; HttpOnly; Secure",
            HttpHeaders.SetCookie to "__Secure-authjs.session-token.1=CHUNK-ONE; Path=/; HttpOnly; Secure",
        )
        val result = login.login(credentials)
        assertIs<LoginResult.Ok>(result)
        val step3Cookies = server.requestTo("/api/auth/session").headers[HttpHeaders.Cookie].orEmpty()
        assertTrue("__Secure-authjs.session-token.0=CHUNK-ZERO" in step3Cookies, step3Cookies)
        assertTrue("__Secure-authjs.session-token.1=CHUNK-ONE" in step3Cookies, step3Cookies)
        assertEquals("CHUNK-ONE", result.session.cookies["__Secure-authjs.session-token.1"])
    }

    @Test
    fun foldedSetCookieFromDarwinStillYieldsSuccess() = runTest {
        server.callbackHeaders = listOf(
            HttpHeaders.Location to "https://www.hejto.pl/",
            HttpHeaders.SetCookie to "sesscookie=x|y; Expires=Thu, 01-Oct-26 15:33:34 GMT; Path=/?(.*); Secure, __Secure-authjs.session-token=$FAKE_SESSION_COOKIE; Path=/; HttpOnly; Secure",
        )
        assertIs<LoginResult.Ok>(login.login(credentials))
    }

    @Test
    fun redirectsAreNeverFollowed() = runTest {
        login.login(credentials)
        assertTrue(server.requests.none { it.url.encodedPath == "/" }, "the 302 Location must not be fetched")
        assertEquals(3, server.requests.size)
    }

    @Test
    fun otherAuthErrorInLocationIsFlowChanged() = runTest {
        server.callbackHeaders = listOf(HttpHeaders.Location to "https://www.hejto.pl/api/auth/error?error=Configuration")
        val error = assertIs<LoginResult.Err>(login.login(credentials)).error
        val flowChanged = assertIs<LoginError.FlowChanged>(error)
        assertTrue("Configuration" in flowChanged.detail, flowChanged.detail)
    }

    @Test
    fun unexpectedCallbackStatusIsFlowChangedWithoutBody() = runTest {
        server.callbackStatus = HttpStatusCode.OK
        server.callbackBody = "<html>login page containing $FAKE_PASSWORD echoed back</html>"
        server.callbackHeaders = listOf(HttpHeaders.ContentType to "text/html")
        val error = assertIs<LoginResult.Err>(login.login(credentials)).error
        val flowChanged = assertIs<LoginError.FlowChanged>(error)
        assertTrue("200" in flowChanged.detail, flowChanged.detail)
        assertFalse(FAKE_PASSWORD in flowChanged.detail)
    }

    @Test
    fun cloudflareChallengeIsBotProtection() = runTest {
        server.csrfStatus = HttpStatusCode.Forbidden
        server.csrfBody = "<html><title>Just a moment...</title></html>"
        server.csrfHeaders = listOf(HttpHeaders.ContentType to "text/html; charset=UTF-8", "cf-mitigated" to "challenge")
        assertEquals(LoginResult.Err(LoginError.BotProtection), login.login(credentials))
        assertEquals(1, server.requests.size)
    }

    @Test
    fun htmlServiceUnavailableIsBotProtectionEvenWithoutCfHeader() = runTest {
        server.callbackStatus = HttpStatusCode.ServiceUnavailable
        server.callbackBody = "<html>checking your browser</html>"
        server.callbackHeaders = listOf(HttpHeaders.ContentType to "text/html")
        assertEquals(LoginResult.Err(LoginError.BotProtection), login.login(credentials))
    }

    @Test
    fun rateLimitedCarriesRetryAfter() = runTest {
        server.callbackStatus = HttpStatusCode.TooManyRequests
        server.callbackHeaders = listOf(HttpHeaders.RetryAfter to "30")
        assertEquals(LoginResult.Err(LoginError.RateLimited(30.seconds)), login.login(credentials))
    }

    @Test
    fun rateLimitedWithoutHeaderHasNullRetryAfter() = runTest {
        server.csrfStatus = HttpStatusCode.TooManyRequests
        server.csrfHeaders = emptyList()
        assertEquals(LoginResult.Err(LoginError.RateLimited(null)), login.login(credentials))
    }

    @Test
    fun networkFailureIsTypedNotThrown() = runTest {
        server.failWith = IOException("connection reset")
        val error = assertIs<LoginResult.Err>(login.login(credentials)).error
        assertIs<LoginError.Network>(error)
    }

    @Test
    fun csrfWithoutTokenIsFlowChanged() = runTest {
        server.csrfBody = """{"unexpected":true}"""
        val error = assertIs<LoginResult.Err>(login.login(credentials)).error
        assertIs<LoginError.FlowChanged>(error)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun nullSessionBodyIsFlowChanged() = runTest {
        server.sessionBody = "null"
        val error = assertIs<LoginResult.Err>(login.login(credentials)).error
        assertIs<LoginError.FlowChanged>(error)
    }

    @Test
    fun sessionWithoutExpiryIsFlowChanged() = runTest {
        server.sessionBody = """{"accessToken":"$FAKE_TOKEN","username":"kasia"}"""
        val error = assertIs<LoginResult.Err>(login.login(credentials)).error
        val flowChanged = assertIs<LoginError.FlowChanged>(error)
        assertFalse(FAKE_TOKEN in flowChanged.detail)
    }

    @Test
    fun malformedSessionJsonNeverLeaksTheBody() = runTest {
        server.sessionBody = """{"accessToken":{"nested":"$FAKE_TOKEN"},"accessTokenExpiry":"soon"}"""
        val error = assertIs<LoginResult.Err>(login.login(credentials)).error
        val flowChanged = assertIs<LoginError.FlowChanged>(error)
        assertFalse(FAKE_TOKEN in flowChanged.detail)
        assertFalse(FAKE_TOKEN in flowChanged.toString())
        assertTrue(logger.lines.none { FAKE_TOKEN in it || FAKE_PASSWORD in it || FAKE_SESSION_COOKIE in it || FAKE_CSRF in it }, logger.lines.toString())
    }

    @Test
    fun expiryInSecondsIsNormalisedToMillis() = runTest {
        server.sessionBody = """{"accessToken":"$FAKE_TOKEN","accessTokenExpiry":1800000000,"username":"kasia"}"""
        val session = assertIs<LoginResult.Ok>(login.login(credentials)).session
        assertEquals(1_800_000_000_000L, session.expiresAtEpochMillis)
    }

    @Test
    fun expiryGivenAsStringIsAccepted() = runTest {
        server.sessionBody = """{"accessToken":"$FAKE_TOKEN","accessTokenExpiry":"$FAKE_EXPIRY_MS","username":"kasia"}"""
        val session = assertIs<LoginResult.Ok>(login.login(credentials)).session
        assertEquals(FAKE_EXPIRY_MS, session.expiresAtEpochMillis)
    }

    @Test
    fun usernameFallsBackToNestedUserThenToTheLoginName() = runTest {
        server.sessionBody = """{"accessToken":"$FAKE_TOKEN","accessTokenExpiry":$FAKE_EXPIRY_MS,"user":{"username":"nested"}}"""
        assertEquals("nested", assertIs<LoginResult.Ok>(login.login(credentials)).session.username)

        server.requests.clear(); server.bodies.clear()
        server.sessionBody = """{"accessToken":"$FAKE_TOKEN","accessTokenExpiry":$FAKE_EXPIRY_MS}"""
        assertEquals("kasia", assertIs<LoginResult.Ok>(login.login(credentials)).session.username)
    }

    @Test
    fun nonOkSessionStatusIsFlowChanged() = runTest {
        server.sessionStatus = HttpStatusCode.NotFound
        server.sessionBody = "boom"
        val error = assertIs<LoginResult.Err>(login.login(credentials)).error
        assertIs<LoginError.FlowChanged>(error)
    }



    @Test
    fun clientWithDefaultConfigNeverFollowsTheRedirectAfterStepTwo() = runTest {
        server.callbackHeaders = listOf(
            HttpHeaders.Location to "https://www.hejto.pl/redirect-target",
            HttpHeaders.SetCookie to "__Secure-authjs.session-token=$FAKE_SESSION_COOKIE; Path=/; HttpOnly; Secure; SameSite=Lax",
        )
        val defaultConfigClient = HttpClient(server.engine)
        val result = HejtoWebLogin(defaultConfigClient, userAgent = "Hejtownik/0.1 (test)").login(credentials)

        assertIs<LoginResult.Ok>(result)
        assertTrue(server.requests.none { it.url.encodedPath == "/redirect-target" }, "the Location target must never be requested")
        assertEquals(3, server.requests.size)
    }

    @Test
    fun clientWithDefaultConfigNeverFollowsARedirectOnTheCsrfStep() = runTest {
        server.csrfStatus = HttpStatusCode.Found
        server.csrfBody = ""
        server.csrfHeaders = listOf(HttpHeaders.Location to "https://www.hejto.pl/csrf-redirect-target")
        val result = HejtoWebLogin(HttpClient(server.engine), userAgent = "Hejtownik/0.1 (test)").login(credentials)

        assertIs<LoginError.FlowChanged>(assertIs<LoginResult.Err>(result).error)
        assertTrue(server.requests.none { it.url.encodedPath == "/csrf-redirect-target" }, "the Location target must never be requested")
        assertEquals(1, server.requests.size)
    }

    @Test
    fun clientWithDefaultConfigNeverFollowsARedirectOnTheSessionStep() = runTest {
        server.sessionStatus = HttpStatusCode.Found
        server.sessionBody = ""
        server.sessionHeaders = listOf(HttpHeaders.Location to "https://www.hejto.pl/session-redirect-target")
        val result = HejtoWebLogin(HttpClient(server.engine), userAgent = "Hejtownik/0.1 (test)").login(credentials)

        assertIs<LoginError.FlowChanged>(assertIs<LoginResult.Err>(result).error)
        assertTrue(server.requests.none { it.url.encodedPath == "/session-redirect-target" }, "the Location target must never be requested")
        assertEquals(3, server.requests.size)
    }

    @Test
    fun clientWithDefaultConfigStillReportsInvalidCredentialsWithoutFollowing() = runTest {
        server.callbackHeaders = listOf(
            HttpHeaders.Location to "https://www.hejto.pl/api/auth/signin?error=CredentialsSignin&code=credentials",
        )
        val result = HejtoWebLogin(HttpClient(server.engine), userAgent = "Hejtownik/0.1 (test)").login(credentials)

        assertEquals(LoginResult.Err(LoginError.InvalidCredentials), result)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun clientWithExpectSuccessStillYieldsTypedResultsInsteadOfExceptions() = runTest {
        server.callbackStatus = HttpStatusCode.TooManyRequests
        server.callbackHeaders = listOf(HttpHeaders.RetryAfter to "30")
        val strictClient = HttpClient(server.engine) { expectSuccess = true }
        val result = HejtoWebLogin(strictClient, userAgent = "Hejtownik/0.1 (test)").login(credentials)

        assertEquals(LoginResult.Err(LoginError.RateLimited(30.seconds)), result)
    }

    @Test
    fun derivedClientLeavesAManagedEngineOpenForTheCaller() = runTest {


        val managed = HttpClient(MockEngine) {
            followRedirects = false
            engine { requestHandlers.addAll(server.engine.config.requestHandlers) }
        }
        val managedLogin = HejtoWebLogin(managed, userAgent = "Hejtownik/0.1 (test)")

        assertIs<LoginResult.Ok>(managedLogin.login(credentials))
        assertIs<LoginResult.Ok>(managedLogin.login(credentials))
        assertEquals(HttpStatusCode.OK, managed.get("https://www.hejto.pl/api/auth/csrf").status)
        managed.close()
    }

    @Test
    fun secondLoginOnTheSameInstanceStartsWithoutCookies() = runTest {
        assertIs<LoginResult.Ok>(login.login(credentials))
        server.requests.clear()
        server.bodies.clear()

        assertIs<LoginResult.Ok>(login.login(credentials))
        assertNull(server.requests.first().headers[HttpHeaders.Cookie], "cookies from the first login must not leak into the second")
    }



    @Test
    fun plainHttpBaseUrlIsRejectedAtConstruction() {
        assertFailsWith<IllegalArgumentException> {
            HejtoWebLogin(testClient(server.engine), userAgent = "Hejtownik/0.1 (test)", baseUrl = "http://www.hejto.pl")
        }
    }

    @Test
    fun baseUrlWithoutSchemeIsRejectedAtConstruction() {
        assertFailsWith<IllegalArgumentException> {
            HejtoWebLogin(testClient(server.engine), userAgent = "Hejtownik/0.1 (test)", baseUrl = "www.hejto.pl")
        }
    }

    @Test
    fun baseUrlWithoutHostIsRejectedAtConstruction() {
        assertFailsWith<IllegalArgumentException> {
            HejtoWebLogin(testClient(server.engine), userAgent = "Hejtownik/0.1 (test)", baseUrl = "https://")
        }
    }

    @Test
    fun trailingSlashInBaseUrlDoesNotProduceDoubleSlashPaths() = runTest {
        val slashed = HejtoWebLogin(testClient(server.engine), userAgent = "Hejtownik/0.1 (test)", baseUrl = "https://www.hejto.pl/")

        assertIs<LoginResult.Ok>(slashed.login(credentials))
        assertEquals(listOf("/api/auth/csrf", "/api/auth/callback/credentials", "/api/auth/session"), server.requests.map { it.url.encodedPath })
    }



    private fun sessionBodyWithExpiry(raw: String) =
        """{"accessToken":"$FAKE_TOKEN","accessTokenExpiry":$raw,"username":"kasia"}"""

    @Test
    fun implausibleExpiryValuesAreFlowChanged() = runTest {
        val implausible = listOf(
            "0",
            "-1",
            "999999999",
            "999999999999",
            "4100000001",
            "4100000000001",
            "9223372036854776",
            Long.MAX_VALUE.toString(),
            Long.MIN_VALUE.toString(),
        )
        for (raw in implausible) {
            server.sessionBody = sessionBodyWithExpiry(raw)
            assertEquals(
                LoginResult.Err(LoginError.FlowChanged("session step returned implausible accessTokenExpiry")),
                login.login(credentials),
                "expiry $raw",
            )
        }
    }

    @Test
    fun plausibleExpiryBoundariesAreAccepted() = runTest {
        val accepted = mapOf(
            "1000000000000" to 1_000_000_000_000L,
            "4100000000000" to 4_100_000_000_000L,
            "1000000000" to 1_000_000_000_000L,
            "4100000000" to 4_100_000_000_000L,
        )
        for ((raw, millis) in accepted) {
            server.sessionBody = sessionBodyWithExpiry(raw)
            val session = assertIs<LoginResult.Ok>(login.login(credentials), "expiry $raw").session
            assertEquals(millis, session.expiresAtEpochMillis, "expiry $raw")
        }
    }



    private fun assertHttpStatusFailure(result: LoginResult, status: Int) {
        val error = assertIs<LoginError.Network>(assertIs<LoginResult.Err>(result).error)
        assertEquals("HTTP $status", error.cause.message)
    }

    @Test
    fun badGatewayOnTheCsrfStepIsNetwork() = runTest {
        server.csrfStatus = HttpStatusCode.BadGateway
        assertHttpStatusFailure(login.login(credentials), 502)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun internalServerErrorOnTheCallbackStepIsNetworkEvenIfACookieCameWithIt() = runTest {
        server.callbackStatus = HttpStatusCode.InternalServerError
        assertHttpStatusFailure(login.login(credentials), 500)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun serviceUnavailableOnTheSessionStepIsNetwork() = runTest {
        server.sessionStatus = HttpStatusCode.ServiceUnavailable
        assertHttpStatusFailure(login.login(credentials), 503)
    }

    @Test
    fun requestTimeoutStatusIsNetwork() = runTest {
        server.csrfStatus = HttpStatusCode.RequestTimeout
        assertHttpStatusFailure(login.login(credentials), 408)
    }

    @Test
    fun statusFailureCarriesNeitherTheBodyNorTheHeaders() = runTest {
        server.csrfStatus = HttpStatusCode.BadGateway
        server.csrfBody = "upstream said: $FAKE_TOKEN $FAKE_PASSWORD"
        val result = login.login(credentials)
        assertFalse(FAKE_TOKEN in result.toString())
        assertFalse(FAKE_PASSWORD in result.toString())
    }



    private fun assertNoSecrets(text: String, what: String) {
        for (secret in listOf(FAKE_PASSWORD, FAKE_TOKEN, FAKE_REFRESH_TOKEN, FAKE_SESSION_COOKIE, FAKE_CSRF)) {
            assertFalse(secret in text, "$what must not contain $secret")
        }
    }

    @Test
    fun callerCancellationPropagatesOutOfLogin() = runTest {
        val entered = CompletableDeferred<Unit>()
        server.onRequest = { entered.complete(Unit); awaitCancellation() }
        var returned: LoginResult? = null
        val job = launch { returned = login.login(credentials) }
        entered.await()

        job.cancelAndJoin()

        assertTrue(job.isCancelled)
        assertNull(returned, "login() must not turn the caller's cancellation into a result")
    }

    @Test
    fun cancellationExceptionFromTheEngineAfterTheCallerWasCancelledStillPropagates() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        server.onRequest = {
            entered.complete(Unit)
            withContext(NonCancellable) { release.await() }
            throw CancellationException("engine says cancelled")
        }
        var returned: LoginResult? = null
        val job = launch { returned = login.login(credentials) }
        entered.await()

        job.cancel()
        release.complete(Unit)
        job.join()

        assertTrue(job.isCancelled)
        assertNull(returned)
    }

    @Test
    fun cancellationExceptionFromTheEngineWhileTheCallerIsActiveBecomesANetworkError() = runTest {
        server.failWith = CancellationException("engine internal, message with $FAKE_TOKEN")
        val result = login.login(credentials)

        val error = assertIs<LoginError.Network>(assertIs<LoginResult.Err>(result).error)
        assertNoSecrets(result.toString(), "result")
        assertNoSecrets(error.cause.message.orEmpty(), "cause message")
    }

    @Test
    fun exceptionMessagesAndCausesFromTheEngineNeverReachTheResult() = runTest {
        server.failWith = IOException(
            "connection reset while sending password=$FAKE_PASSWORD token=$FAKE_TOKEN",
            IllegalStateException("root cause $FAKE_TOKEN $FAKE_SESSION_COOKIE"),
        )
        val result = login.login(credentials)

        val error = assertIs<LoginError.Network>(assertIs<LoginResult.Err>(result).error)
        assertEquals("IOException", error.cause.message, "only the class name is carried")
        for (link in generateSequence<Throwable>(error.cause) { it.cause }) {
            assertNoSecrets(link.message.orEmpty(), "cause chain message")
        }
        assertNoSecrets(result.toString(), "result")
        assertNoSecrets(logger.lines.toString(), "log lines")
    }

    @Test
    fun truncatedSessionJsonNeverLeaksTheTokenAnywhere() = runTest {
        server.sessionBody = """{"accessToken":"$FAKE_TOKEN","refreshToken":"$FAKE_REFRESH_TOKEN","accessTokenExpi"""
        val result = login.login(credentials)

        val error = assertIs<LoginError.FlowChanged>(assertIs<LoginResult.Err>(result).error)
        assertNoSecrets(error.detail, "detail")
        assertNoSecrets(result.toString(), "result")
        assertNoSecrets(logger.lines.toString(), "log lines")
    }



    @Test
    fun aStalledServerEndsInANetworkErrorAfterTheTimeout() = runTest {
        server.onRequest = { awaitCancellation() }
        val impatient = HejtoWebLogin(
            testClient(server.engine),
            userAgent = "Hejtownik/0.1 (test)",
            logger = logger,
            timeout = 200.milliseconds,
        )

        val error = assertIs<LoginError.Network>(assertIs<LoginResult.Err>(impatient.login(credentials)).error)
        assertEquals("login timed out", error.cause.message)
    }

    @Test
    fun nonPositiveTimeoutIsRejectedAtConstruction() {
        assertFailsWith<IllegalArgumentException> {
            HejtoWebLogin(testClient(server.engine), userAgent = "Hejtownik/0.1 (test)", timeout = Duration.ZERO)
        }
    }

    @Test
    fun oversizedSessionBodyIsFlowChangedAndNeverParsed() = runTest {
        val padding = "x".repeat(1_100_000)
        server.sessionBody = """{"accessToken":"$FAKE_TOKEN","accessTokenExpiry":$FAKE_EXPIRY_MS,"username":"kasia","pad":"$padding"}"""
        val result = login.login(credentials)

        val error = assertIs<LoginError.FlowChanged>(assertIs<LoginResult.Err>(result).error)
        assertTrue("too large" in error.detail, error.detail)
        assertNoSecrets(result.toString(), "result")
    }

    @Test
    fun declaredContentLengthOverTheCapIsRefusedOnTheCsrfStep() = runTest {
        server.csrfHeaders = listOf(HttpHeaders.ContentType to "application/json", HttpHeaders.ContentLength to "5000000")
        val error = assertIs<LoginError.FlowChanged>(assertIs<LoginResult.Err>(login.login(credentials)).error)

        assertTrue("too large" in error.detail, error.detail)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun aLargeButAcceptableSessionBodyIsStillParsed() = runTest {
        val padding = "x".repeat(900_000)
        server.sessionBody = """{"accessToken":"$FAKE_TOKEN","accessTokenExpiry":$FAKE_EXPIRY_MS,"username":"kasia","pad":"$padding"}"""

        assertEquals(FAKE_TOKEN, assertIs<LoginResult.Ok>(login.login(credentials)).session.accessToken)
    }



    @Test
    fun refreshTokenFromTheSiteIsNeverCarriedIntoTheSession() = runTest {

        val session = assertIs<LoginResult.Ok>(login.login(credentials)).session
        assertNull(session.refreshToken)
        assertFalse(FAKE_REFRESH_TOKEN in session.toString())
    }

    @Test
    fun sessionCookiesHoldOnlyTheSessionTokenChunksAndTheLoadBalancerCookie() = runTest {
        server.callbackHeaders = listOf(
            HttpHeaders.Location to "https://www.hejto.pl/",
            HttpHeaders.SetCookie to "__Secure-authjs.session-token.0=CHUNK-ZERO; Path=/; HttpOnly; Secure",
            HttpHeaders.SetCookie to "__Secure-authjs.session-token.1=CHUNK-ONE; Path=/; HttpOnly; Secure",
            HttpHeaders.SetCookie to "some-tracking-cookie=TRACK; Path=/",
        )
        val session = assertIs<LoginResult.Ok>(login.login(credentials)).session

        assertEquals(
            setOf("sesscookie", "__Secure-authjs.session-token.0", "__Secure-authjs.session-token.1"),
            session.cookies.keys,
        )
    }

    @Test
    fun sessionCookieFromAnEarlierStepDoesNotCountAsLoginSuccess() = runTest {
        server.csrfHeaders += HttpHeaders.SetCookie to "__Secure-authjs.session-token=STALE-FROM-STEP-ONE; Path=/; HttpOnly; Secure"
        server.callbackHeaders = listOf(
            HttpHeaders.Location to "https://www.hejto.pl/api/auth/signin?error=CredentialsSignin&code=credentials",
        )
        val result = login.login(credentials)

        assertEquals(LoginResult.Err(LoginError.InvalidCredentials), result)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun retryAfterIsClampedToOneHour() = runTest {
        server.callbackStatus = HttpStatusCode.TooManyRequests
        server.callbackHeaders = listOf(HttpHeaders.RetryAfter to "999999")
        assertEquals(LoginResult.Err(LoginError.RateLimited(1.hours)), login.login(credentials))
    }

    @Test
    fun negativeOrDateRetryAfterIsIgnored() = runTest {
        server.callbackStatus = HttpStatusCode.TooManyRequests
        for (value in listOf("-5", "Wed, 21 Oct 2026 07:28:00 GMT", "")) {
            server.callbackHeaders = listOf(HttpHeaders.RetryAfter to value)
            assertEquals(LoginResult.Err(LoginError.RateLimited(null)), login.login(credentials), "Retry-After: $value")
        }
    }

    @Test
    fun overlongErrorCodeInTheLocationIsTruncatedInTheDetail() = runTest {
        server.callbackHeaders = listOf(HttpHeaders.Location to "https://www.hejto.pl/api/auth/error?error=" + "A".repeat(200))
        val error = assertIs<LoginError.FlowChanged>(assertIs<LoginResult.Err>(login.login(credentials)).error)

        assertTrue("A".repeat(64) in error.detail, error.detail)
        assertFalse("A".repeat(65) in error.detail, error.detail)
    }

    @Test
    fun formEncodingRoundTripsSeparatorsControlCharactersAndUnicode() = runTest {
        val tricky = Credentials("us&er=na+me;x", "p&w=1+2;3\r\n4 ąłż 😀 %41")
        assertIs<LoginResult.Ok>(login.login(tricky))

        val body = server.bodies[1]
        val form = parseQueryString(body)
        assertEquals(tricky.username, form["username"])
        assertEquals(tricky.password, form["password"])
        assertEquals(FAKE_CSRF, form["csrfToken"])
        assertEquals("true", form["json"])
        assertEquals(setOf("csrfToken", "username", "password", "json"), form.names())
        assertTrue(body.none { it == '\r' || it == '\n' || it == ' ' || it.code > 127 }, "the body must be pure ASCII without raw separators: $body")
        assertFalse("p&w" in body || "us&er" in body, body)
    }



    private val stored = Session(
        accessToken = "old-token",
        expiresAtEpochMillis = FAKE_EXPIRY_MS - 1,
        username = "kasia",
        cookies = mapOf("__Secure-authjs.session-token" to "OLD-COOKIE", "sesscookie" to "lb-old", "other-cookie" to "must-not-leave"),
    )

    @Test
    fun cookieRenewalRefreshesThenReadsTheSessionAndKeepsTheRotatedCookie() = runTest {
        server.refreshStatus = HttpStatusCode.OK
        server.refreshHeaders = listOf(HttpHeaders.SetCookie to "__Secure-authjs.session-token=ROTATED-COOKIE; Path=/; HttpOnly; Secure")

        val session = assertIs<LoginResult.Ok>(login.renewFromCookies(stored)).session

        assertEquals(listOf("/api/auth/refresh-token", "/api/auth/session"), server.requests.map { it.url.encodedPath })
        val refresh = server.requests[0]
        assertEquals(HttpMethod.Get, refresh.method)
        assertEquals("_silent", refresh.url.parameters["next"])
        val sent = refresh.headers[HttpHeaders.Cookie].orEmpty()
        assertTrue("__Secure-authjs.session-token=OLD-COOKIE" in sent && "sesscookie=lb-old" in sent, sent)
        assertFalse("must-not-leave" in sent, "only the session cookies are sent")
        assertTrue("ROTATED-COOKIE" in server.requests[1].headers[HttpHeaders.Cookie].orEmpty(), "the session step uses the rotated cookie")
        assertEquals("ROTATED-COOKIE", session.cookies["__Secure-authjs.session-token"])
        assertEquals(setOf("__Secure-authjs.session-token", "sesscookie"), session.cookies.keys)
        assertEquals(FAKE_TOKEN, session.accessToken)
        assertEquals("kasia", session.username)
    }

    @Test
    fun cookieRenewalWithoutANewCookieKeepsTheOldOne() = runTest {
        server.refreshStatus = HttpStatusCode.NoContent

        val session = assertIs<LoginResult.Ok>(login.renewFromCookies(stored)).session

        assertEquals("OLD-COOKIE", session.cookies["__Secure-authjs.session-token"])
        assertEquals(2, server.requests.size)
    }



    @Test
    fun aPlain403OnTheRefreshStepIsARefusalNotADeadCookie() = runTest {
        for (headers in listOf(emptyList(), listOf(HttpHeaders.ContentType to "application/json"), listOf(HttpHeaders.ContentType to "text/plain"))) {
            server.requests.clear()
            server.refreshStatus = HttpStatusCode.Forbidden
            server.refreshHeaders = headers
            assertEquals(LoginResult.Err(LoginError.BotProtection), login.renewFromCookies(stored), "headers $headers")
            assertEquals(listOf("/api/auth/refresh-token"), server.requests.map { it.url.encodedPath })
        }
    }

    @Test
    fun aPlain403OnTheSessionStepIsARefusalNotAChangedFlow() = runTest {
        server.sessionStatus = HttpStatusCode.Forbidden
        server.sessionHeaders = listOf(HttpHeaders.ContentType to "application/json")
        server.sessionBody = """{"message":"forbidden"}"""
        assertEquals(LoginResult.Err(LoginError.BotProtection), login.renewFromCookies(stored))
        server.sessionStatus = HttpStatusCode.Forbidden
        assertEquals(LoginResult.Err(LoginError.BotProtection), login.login(credentials))
    }

    @Test
    fun aPlain403OnTheCsrfOrCallbackStepIsARefusalToo() = runTest {
        server.csrfStatus = HttpStatusCode.Forbidden
        server.csrfBody = ""
        server.csrfHeaders = emptyList()
        assertEquals(LoginResult.Err(LoginError.BotProtection), login.login(credentials))

        val callbackRefused = FakeAuthServer().apply { callbackStatus = HttpStatusCode.Forbidden; callbackHeaders = emptyList() }
        assertEquals(LoginResult.Err(LoginError.BotProtection), HejtoWebLogin(testClient(callbackRefused.engine), userAgent = "ua").login(credentials))
    }

    @Test
    fun aProxyAskingForItsOwnLoginIsATransportProblem() = runTest {
        server.refreshStatus = HttpStatusCode.ProxyAuthenticationRequired
        assertIs<LoginError.Network>(assertIs<LoginResult.Err>(login.renewFromCookies(stored)).error)
        server.csrfStatus = HttpStatusCode.ProxyAuthenticationRequired
        server.csrfBody = ""
        assertIs<LoginError.Network>(assertIs<LoginResult.Err>(login.login(credentials)).error)
    }

    @Test
    fun deadRefreshFailsWithoutReadingTheSession() = runTest {
        for (status in listOf(HttpStatusCode.Unauthorized, HttpStatusCode.NotFound, HttpStatusCode.Found)) {
            server.requests.clear()
            server.refreshStatus = status
            val error = assertIs<LoginResult.Err>(login.renewFromCookies(stored)).error
            assertIs<LoginError.FlowChanged>(error, "status ${status.value}")
            assertEquals(listOf("/api/auth/refresh-token"), server.requests.map { it.url.encodedPath })
        }
    }

    @Test
    fun refreshRateLimitAndBotChallengeAreReportedAsSuch() = runTest {
        server.refreshStatus = HttpStatusCode.TooManyRequests
        server.refreshHeaders = listOf(HttpHeaders.RetryAfter to "30")
        assertEquals(LoginResult.Err(LoginError.RateLimited(30.seconds)), login.renewFromCookies(stored))

        server.refreshStatus = HttpStatusCode.Forbidden
        server.refreshHeaders = listOf(HttpHeaders.ContentType to "text/html", "cf-mitigated" to "challenge")
        assertEquals(LoginResult.Err(LoginError.BotProtection), login.renewFromCookies(stored))

        server.refreshStatus = HttpStatusCode.InternalServerError
        server.refreshHeaders = emptyList()
        assertIs<LoginError.Network>(assertIs<LoginResult.Err>(login.renewFromCookies(stored)).error)
    }

    @Test
    fun aRedirectThatCarriesASessionCookieCountsAsARefresh() = runTest {
        server.refreshStatus = HttpStatusCode.Found
        server.refreshHeaders = listOf(
            HttpHeaders.Location to "https://www.hejto.pl/",
            HttpHeaders.SetCookie to "__Secure-authjs.session-token=REDIRECT-COOKIE; Path=/; HttpOnly; Secure",
        )

        val session = assertIs<LoginResult.Ok>(login.renewFromCookies(stored)).session

        assertEquals("REDIRECT-COOKIE", session.cookies["__Secure-authjs.session-token"])
        assertEquals(listOf("/api/auth/refresh-token", "/api/auth/session"), server.requests.map { it.url.encodedPath })
    }

    @Test
    fun aRedirectWithoutASessionCookieStillFails() = runTest {
        server.refreshStatus = HttpStatusCode.Found
        server.refreshHeaders = listOf(HttpHeaders.Location to "https://www.hejto.pl/logowanie", HttpHeaders.SetCookie to "other=1; Path=/")
        assertIs<LoginError.FlowChanged>(assertIs<LoginResult.Err>(login.renewFromCookies(stored)).error)
        assertEquals(listOf("/api/auth/refresh-token"), server.requests.map { it.url.encodedPath })
    }

    @Test
    fun aRotatedSessionTokenReplacesTheWholeChunkSet() = runTest {
        val chunked = stored.copy(
            cookies = mapOf(
                "__Secure-authjs.session-token.0" to "OLD-0",
                "__Secure-authjs.session-token.1" to "OLD-1",
                "__Secure-authjs.session-token.2" to "OLD-2",
                "sesscookie" to "lb-old",
            ),
        )
        server.refreshStatus = HttpStatusCode.OK
        server.refreshHeaders = listOf(HttpHeaders.SetCookie to "__Secure-authjs.session-token.0=NEW-0; Path=/; HttpOnly; Secure")

        val session = assertIs<LoginResult.Ok>(login.renewFromCookies(chunked)).session

        assertEquals(setOf("__Secure-authjs.session-token.0", "sesscookie"), session.cookies.keys, "stale chunks are dropped")
        assertEquals("NEW-0", session.cookies["__Secure-authjs.session-token.0"])
        val sentToSession = server.requests[1].headers[HttpHeaders.Cookie].orEmpty()
        assertFalse("OLD-1" in sentToSession || "OLD-2" in sentToSession, sentToSession)
    }

    @Test
    fun cookieRenewalWithoutASessionCookieSendsNothing() = runTest {
        val noToken = stored.copy(cookies = mapOf("sesscookie" to "lb"))
        assertIs<LoginError.FlowChanged>(assertIs<LoginResult.Err>(login.renewFromCookies(noToken)).error)
        assertEquals(0, server.requests.size)
    }

    @Test
    fun cookieRenewalNeverLogsASecret() = runTest {
        server.refreshStatus = HttpStatusCode.OK
        server.refreshHeaders = listOf(HttpHeaders.SetCookie to "__Secure-authjs.session-token=ROTATED-COOKIE; Path=/")
        login.renewFromCookies(stored)
        server.refreshStatus = HttpStatusCode.Unauthorized
        login.renewFromCookies(stored)
        server.failWith = IOException("boom OLD-COOKIE")
        login.renewFromCookies(stored)

        assertTrue(logger.lines.isNotEmpty())
        val logged = logger.lines.joinToString("\n")
        for (secret in listOf("OLD-COOKIE", "ROTATED-COOKIE", FAKE_TOKEN, FAKE_REFRESH_TOKEN, "lb-old")) {
            assertFalse(secret in logged, "log must not contain $secret: $logged")
        }
    }

    @Test
    fun cookieRenewalTransportFailureIsANetworkErrorWithoutTheMessage() = runTest {
        server.failWith = IOException("connection reset for OLD-COOKIE")
        val error = assertIs<LoginError.Network>(assertIs<LoginResult.Err>(login.renewFromCookies(stored)).error)
        assertFalse("OLD-COOKIE" in (error.cause?.message.orEmpty()))
    }
}
