package pl.hejtownik.core.api

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.pluginOrNull
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HejtoHttpClientTest {

    @Test
    fun redirectsAreNotFollowedAndNon2xxDoesNotThrow() = runTest {
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/start") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://www.hejto.pl/landing"))
            } else {
                respond("landing", HttpStatusCode.OK)
            }
        }
        val client = createHejtoHttpClient(engine)
        val response = client.get("https://www.hejto.pl/start")
        assertEquals(HttpStatusCode.Found, response.status)
        assertEquals(1, engine.requestHistory.size, "the Location must not be fetched")
        client.close()
    }

    @Test
    fun redirectToAnotherHostIsNotFollowedEvenWhenTheCallerSentAnAuthorizationHeader() = runTest {
        val engine = MockEngine {
            respond("", HttpStatusCode.TemporaryRedirect, headersOf(HttpHeaders.Location, "https://evil.example/steal"))
        }
        val client = createHejtoHttpClient(engine)
        val response = client.get("https://api.hejto.pl/posts") {
            headers.append(HttpHeaders.Authorization, "Bearer FAKE_TOKEN")
        }
        assertEquals(HttpStatusCode.TemporaryRedirect, response.status)
        assertEquals(listOf("api.hejto.pl"), engine.requestHistory.map { it.url.host })
        client.close()
    }

    @Test
    fun serverErrorIsReturnedNotThrown() = runTest {
        val engine = MockEngine { respond("boom", HttpStatusCode.InternalServerError) }
        val client = createHejtoHttpClient(engine)
        assertEquals(HttpStatusCode.InternalServerError, client.get("https://api.hejto.pl/x").status)
        client.close()
    }

    @Test
    fun clientErrorIsReturnedNotThrown() = runTest {
        val engine = MockEngine { respond("nope", HttpStatusCode.NotFound) }
        val client = createHejtoHttpClient(engine)
        assertEquals(HttpStatusCode.NotFound, client.get("https://api.hejto.pl/x").status)
        client.close()
    }

    @Test
    fun failedRequestsAreNotRetriedByTheClient() = runTest {
        val engine = MockEngine { respond("busy", HttpStatusCode.ServiceUnavailable) }
        val client = createHejtoHttpClient(engine)
        client.get("https://api.hejto.pl/x")
        assertEquals(1, engine.requestHistory.size)
        client.close()
    }

    @Test
    fun noCookieLoggingOrRetryPluginIsInstalledAndTimeoutIs() {
        val client = createHejtoHttpClient(MockEngine { respond("") })
        assertNull(client.pluginOrNull(HttpCookies), "cookies are threaded by hand, never stored by the client")
        assertNull(client.pluginOrNull(Logging), "headers and bodies carry bearer tokens, cookies and passwords")
        assertNull(client.pluginOrNull(HttpRequestRetry), "a retried POST would replay credentials")
        assertNotNull(client.pluginOrNull(HttpTimeout), "a dead socket must not hang the UI")
        client.close()
    }

    @Test
    fun cookiesFromAResponseAreNeverSentBack() = runTest {
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/first") {
                respond("", HttpStatusCode.OK, headersOf(HttpHeaders.SetCookie, "authjs.session-token=FAKE_SESSION; Path=/; HttpOnly"))
            } else {
                respond("", HttpStatusCode.OK)
            }
        }
        val client = createHejtoHttpClient(engine)
        client.get("https://www.hejto.pl/first")
        client.get("https://www.hejto.pl/second")
        assertNull(engine.requestHistory[1].headers[HttpHeaders.Cookie])
        client.close()
    }

    @Test
    fun clientAddsNoAuthorizationOrCookieHeaderOnItsOwn() = runTest {
        val engine = MockEngine { respond("") }
        val client = createHejtoHttpClient(engine)
        client.get("https://api.hejto.pl/posts")
        val headers = engine.requestHistory.single().headers
        assertNull(headers[HttpHeaders.Authorization])
        assertNull(headers[HttpHeaders.Cookie])
        client.close()
    }
}
