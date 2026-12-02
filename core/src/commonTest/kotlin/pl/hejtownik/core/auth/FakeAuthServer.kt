package pl.hejtownik.core.auth

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import pl.hejtownik.core.CoreLogger

internal const val FAKE_PASSWORD = "p%6m*V!\"a@U H"
internal const val FAKE_TOKEN = "eyJhbGciOiJIUzI1NiJ9.FAKE-ACCESS-TOKEN.sig"
internal const val FAKE_REFRESH_TOKEN = "FAKE-REFRESH-TOKEN"
internal const val FAKE_SESSION_COOKIE = "FAKE-SESSION-COOKIE-JWT"
internal const val FAKE_CSRF = "0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f"
internal const val FAKE_EXPIRY_MS = 1_800_000_000_000L

internal const val SUCCESS_SESSION_JSON =
    """{"user":{"name":"kasia","email":null},"expires":"2026-10-30T10:00:00.000Z","accessToken":"$FAKE_TOKEN","refreshToken":"$FAKE_REFRESH_TOKEN","accessTokenExpiry":$FAKE_EXPIRY_MS,"username":"kasia"}"""

internal fun testClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) { followRedirects = false }

internal class RecordingLogger : CoreLogger {
    val lines = mutableListOf<String>()
    override fun log(message: String) { lines += message }
}

internal class FakeAuthServer {
    var csrfStatus: HttpStatusCode = HttpStatusCode.OK
    var csrfBody: String = """{"csrfToken":"$FAKE_CSRF"}"""
    var csrfHeaders: List<Pair<String, String>> = listOf(
        HttpHeaders.ContentType to "application/json",
        HttpHeaders.SetCookie to "sesscookie=1790751779.008.40|6e49; Expires=Fri, 02-Oct-26 07:02:58 GMT; Max-Age=172800; Path=/?(.*); Secure; HttpOnly",
        HttpHeaders.SetCookie to "__Host-authjs.csrf-token=$FAKE_CSRF%7Chash; Path=/; HttpOnly; Secure; SameSite=Lax",
        HttpHeaders.SetCookie to "__Secure-authjs.callback-url=https%3A%2F%2Fwww.hejto.pl; Path=/; HttpOnly; Secure; SameSite=Lax",
    )

    var callbackStatus: HttpStatusCode = HttpStatusCode.Found
    var callbackBody: String = ""
    var callbackHeaders: List<Pair<String, String>> = listOf(
        HttpHeaders.Location to "https://www.hejto.pl/",
        HttpHeaders.SetCookie to "__Secure-authjs.session-token=$FAKE_SESSION_COOKIE; Path=/; HttpOnly; Secure; SameSite=Lax",
    )

    var sessionStatus: HttpStatusCode = HttpStatusCode.OK
    var sessionBody: String = SUCCESS_SESSION_JSON
    var sessionHeaders: List<Pair<String, String>> = listOf(HttpHeaders.ContentType to "application/json")

    var refreshStatus: HttpStatusCode = HttpStatusCode.NoContent
    var refreshHeaders: List<Pair<String, String>> = emptyList()

    var failWith: Throwable? = null

    var onRequest: suspend (HttpRequestData) -> Unit = {}

    val requests = mutableListOf<HttpRequestData>()
    val bodies = mutableListOf<String>()

    val engine: MockEngine = MockEngine { request ->
        requests += request
        bodies += request.body.toByteArray().decodeToString()
        onRequest(request)
        failWith?.let { throw it }
        when (request.url.encodedPath) {
            "/api/auth/csrf" -> respond(csrfBody, csrfStatus, headers(csrfHeaders))
            "/api/auth/callback/credentials" -> respond(callbackBody, callbackStatus, headers(callbackHeaders))
            "/api/auth/refresh-token" -> respond("", refreshStatus, headers(refreshHeaders))
            "/api/auth/session" -> respond(sessionBody, sessionStatus, headers(sessionHeaders))
            else -> respond("not found", HttpStatusCode.NotFound)
        }
    }

    fun requestTo(path: String): HttpRequestData = requests.first { it.url.encodedPath == path }

    private fun headers(pairs: List<Pair<String, String>>) =
        headersOf(*pairs.groupBy({ it.first }, { it.second }).map { (k, v) -> k to v }.toTypedArray())
}
