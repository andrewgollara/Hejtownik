package pl.hejtownik.core.api

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.pluginOrNull
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLProtocol
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HejtoApiHostPinningTest {

    private val hostilePaths = listOf(
        "https://evil.example/steal",
        "http://api.hejto.pl/posts",
        "//evil.example/steal",
        "///evil.example/steal",
        "@evil.example/x",
        "evil.example/x",
        "posts",
        "",
        "\\\\evil.example\\x",
        "/\\evil.example",
        "/posts\\..\\x",
        "/posts?redirect=https://evil.example",
        "/posts#fragment",
        "/posts with space",
        "/posts\nHost: evil.example",
        "/posts\r\nX-Injected: 1",
        "/posts/\u0000",
        "/../account",
        "/posts/../account",
        "/posts/./x",
        "/posts/%2e%2e/account",
        "/posts/%2E/x",
        "/100%",
        "/%zz",
        "javascript:alert(1)",
        "file:///etc/passwd",
        "/zażółć",
    )

    @Test
    fun hostilePathArgumentsNeverReachTheNetworkAndNeverCarryACredential() = runTest {
        for (authMode in AuthMode.entries) {
            for (path in hostilePaths) {
                val tokens = FakeTokenSource(token = "FAKE_BEARER_TOKEN", outcome = RefreshOutcome.Refreshed("FAKE_REPLACEMENT"))
                val h = apiOver(tokens) { respond("{}", HttpStatusCode.OK, jsonHeaders) }

                val result = h.api.get(path, deserializer = JsonObject.serializer(), authMode = authMode)

                assertEquals(
                    ApiResult.Err(ApiError.Validation("request path rejected")),
                    result,
                    "path=${path.replace("\n", "\\n").replace("\r", "\\r")} authMode=$authMode",
                )
                assertEquals(0, h.requests.size, "nothing is sent for ${path.length}-char hostile path in $authMode")
                assertEquals(emptyList(), tokens.refreshCalls)
            }
        }
    }

    @Test
    fun hostilePathsAreRejectedForEveryHttpVerbToo() = runTest {
        val h = apiOver(FakeTokenSource(token = "FAKE_BEARER_TOKEN")) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        for (method in listOf(HttpMethod.Post, HttpMethod.Put, HttpMethod.Patch, HttpMethod.Delete)) {
            assertEquals(
                ApiResult.Err(ApiError.Validation("request path rejected")),
                h.api.callNoContent(method, "https://evil.example/x"),
            )
            assertIs<ApiResult.Err>(h.api.call(method, "//evil.example/x", deserializer = JsonObject.serializer()))
        }
        assertEquals(0, h.requests.size)
    }

    @Test
    fun hostileQueryKeysAndValuesStayInsideTheQueryOfAnApiRequest() = runTest {
        val h = apiOver(FakeTokenSource(token = "T1")) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        val query = listOf(
            "url" to "https://evil.example/x",
            "@evil.example" to "//evil.example",
            "q" to "a b&c=d#e",
            "next" to "/\\evil.example",
        )
        assertIs<ApiResult.Ok<JsonObject>>(h.api.get("/posts", query = query, deserializer = JsonObject.serializer()))

        val request = h.requests.single()
        assertEquals("api.hejto.pl", request.url.host)
        assertEquals(URLProtocol.HTTPS, request.url.protocol)
        assertEquals("/posts", request.url.encodedPath)
        assertEquals("Bearer T1", request.headers[HttpHeaders.Authorization])
        for ((name, value) in query) assertEquals(value, request.url.parameters[name], "round-trips: $name")
        assertNull(request.url.fragment.takeIf { it.isNotEmpty() })
    }

    @Test
    fun aRedirectResponseIsNeverFollowedAndNeitherTokenNorCookieGoesToTheTarget() = runTest {
        val tokens = FakeTokenSource(token = "T1")
        for (status in listOf(HttpStatusCode.MovedPermanently, HttpStatusCode.Found, HttpStatusCode.SeeOther, HttpStatusCode.TemporaryRedirect, HttpStatusCode.PermanentRedirect)) {
            val engine = MockEngine {
                respond(
                    "",
                    status,
                    headersOf(
                        HttpHeaders.Location to listOf("https://evil.example/steal"),
                        HttpHeaders.SetCookie to listOf("sesscookie=FAKE_COOKIE; Path=/"),
                    ),
                )
            }
            val api = HejtoApi(createHejtoHttpClient(engine), tokens, TEST_UA)

            val result = api.get("/posts", deserializer = JsonObject.serializer())

            assertEquals(ApiResult.Err(ApiError.Server(status.value)), result, status.toString())
            assertEquals(listOf("api.hejto.pl"), engine.requestHistory.map { it.url.host }, "no request to the Location ($status)")
            assertTrue(engine.requestHistory.all { it.headers[HttpHeaders.Cookie] == null })
        }
    }

    @Test
    fun cookiesSetByTheServerAreNeverSentBack() = runTest {
        val h = apiOver(FakeTokenSource(token = "T1")) {
            respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.SetCookie to listOf("sesscookie=FAKE_COOKIE; Path=/; HttpOnly")))
        }
        h.api.get("/posts", deserializer = JsonObject.serializer())
        h.api.get("/posts", deserializer = JsonObject.serializer())
        h.api.callNoContent(HttpMethod.Post, "/posts/x/likes")
        assertEquals(3, h.requests.size)
        assertTrue(h.requests.all { it.headers[HttpHeaders.Cookie] == null }, "no Cookie header ever")
    }

    @Test
    fun theBearerTokenIsOnlyEverSetOnHttpsApiHejtoPl() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T2"))
        var unauthorizedOnce = true
        val h = apiOver(tokens) {
            if (unauthorizedOnce) {
                unauthorizedOnce = false
                respond("", HttpStatusCode.Unauthorized)
            } else {
                respond("{}", HttpStatusCode.OK, jsonHeaders)
            }
        }
        h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        h.api.get("/posts", query = listOf("q" to "https://evil.example"), deserializer = JsonObject.serializer())
        h.api.callNoContent(HttpMethod.Put, "/posts/x/favorites")
        h.api.get("https://evil.example/x", deserializer = JsonObject.serializer())

        assertEquals(4, h.requests.size, "the hostile call sent nothing; 401 retry made one extra")
        for (request in h.requests) {
            assertEquals("api.hejto.pl", request.url.host)
            assertEquals(URLProtocol.HTTPS, request.url.protocol)
            assertTrue(request.headers[HttpHeaders.Authorization]?.startsWith("Bearer ") == true)
        }
    }

    @Test
    fun anotherHttpsBaseUrlIsNeverSentATokenAndARequiredCallFailsFast() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T2"))
        val h = apiOver(tokens, baseUrl = "https://staging.example") { respond("{}", HttpStatusCode.OK, jsonHeaders) }

        assertIs<ApiResult.Ok<JsonObject>>(h.api.get("/posts", deserializer = JsonObject.serializer()))
        assertEquals("staging.example", h.requests.single().url.host)
        assertNull(h.requests.single().headers[HttpHeaders.Authorization])

        assertEquals(ApiResult.Err(ApiError.Unauthorized), h.api.callNoContent(HttpMethod.Post, "/posts/x/likes"))
        assertEquals(1, h.requests.size, "the Required call sent nothing")
        assertEquals(0, tokens.accessTokenCalls, "the token source is not even asked for a host that must not get a token")
    }

    @Test
    fun nonHttpsBaseUrlsAreRejectedAtConstruction() {
        val client = createHejtoHttpClient(MockEngine { respond("{}") })
        val rejected = listOf(
            "http://api.hejto.pl",
            "api.hejto.pl",
            "//api.hejto.pl",
            "ftp://api.hejto.pl",
            "https://",
            "",
            "   ",
            "https://user:FAKE_PASSWORD@api.hejto.pl",
            "https://api.hejto.pl:8443",
            "https://api.hejto.pl/v2",
            "https://api.hejto.pl?x=1",
            "https://api.hejto.pl#x",
        )
        for (baseUrl in rejected) {
            val error = assertFailsWith<IllegalArgumentException>("baseUrl='$baseUrl'") {
                HejtoApi(client, NoTokenSource, TEST_UA, baseUrl = baseUrl)
            }
            assertTrue("FAKE_PASSWORD" !in error.message.orEmpty(), "the message must not echo credentials: ${error.message}")
        }
    }

    @Test
    fun theDefaultAndTheSlashedBaseUrlAreAccepted() {
        val client = createHejtoHttpClient(MockEngine { respond("{}") })
        HejtoApi(client, NoTokenSource, TEST_UA)
        HejtoApi(client, NoTokenSource, TEST_UA, baseUrl = "https://api.hejto.pl/")
        HejtoApi(client, NoTokenSource, TEST_UA, baseUrl = "https://API.HEJTO.PL")
    }

    @Test
    fun theTestHarnessRunsOnTheProductionClientFactory() {

        val client = apiOver { respond("{}") }.client
        assertNull(client.pluginOrNull(HttpCookies), "no cookie storage")
        assertNull(client.pluginOrNull(Logging), "no logging of headers or bodies")
        assertNull(client.pluginOrNull(HttpRequestRetry), "no automatic retries")
        assertNotNull(client.pluginOrNull(HttpTimeout), "timeouts are installed")
    }
}
