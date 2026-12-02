package pl.hejtownik.core.di

import io.ktor.client.HttpClient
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.NoTokenSource
import pl.hejtownik.core.api.TEST_UA
import pl.hejtownik.core.api.TokenSource
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.platform.createHttpClientEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class CoreModuleTest {

    private val noTokens = module { single<TokenSource> { NoTokenSource } }

    @Test
    fun coreModuleBuildsTheApiOverThePlatformEngine() {

        val app = koinApplication { modules(coreModule("Hejtownik/0.1.0 (test)"), noTokens) }
        val koin = app.koin

        assertNotNull(koin.get<HejtoApi>())
        assertSame(koin.get<HttpClient>(), koin.get<HttpClient>(), "one HttpClient per app")
        assertNotNull(koin.get<Json>())
        koin.get<HttpClient>().close()
        app.close()
    }

    @Test
    fun theDefaultParametersAreUsable() {

        val app = koinApplication { modules(coreModule(), noTokens) }
        assertNotNull(app.koin.get<HejtoApi>())
        app.koin.get<HttpClient>().close()
        app.close()
    }

    @Test
    fun theBoundClientIsTheProductionClientOverThePlatformEngine() {
        val app = koinApplication { modules(coreModule("Hejtownik/0.1.0 (test)"), noTokens) }
        val client = app.koin.get<HttpClient>()

        assertNull(client.pluginOrNull(HttpCookies), "no cookie storage")
        assertNull(client.pluginOrNull(Logging), "no logging of headers or bodies")
        assertNull(client.pluginOrNull(HttpRequestRetry), "no automatic retries")
        assertNotNull(client.pluginOrNull(HttpTimeout), "timeouts are installed")

        val platformEngine = createHttpClientEngine()
        assertEquals(platformEngine::class, client.engine::class)
        platformEngine.close()

        client.close()
        app.close()
    }

    @Test
    fun theBoundClientNeverFollowsRedirectsOrReplaysCookies() = runTest {

        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/first") {
                respond(
                    "",
                    HttpStatusCode.Found,
                    headersOf(
                        HttpHeaders.Location to listOf("https://evil.example/steal"),
                        HttpHeaders.SetCookie to listOf("authjs.session-token=FAKE_SESSION; Path=/; HttpOnly"),
                    ),
                )
            } else {
                respond("", HttpStatusCode.OK)
            }
        }
        val app = koinApplication { modules(coreModuleOver(TEST_UA, CoreLogger.None) { engine }, noTokens) }
        val client = app.koin.get<HttpClient>()

        assertEquals(HttpStatusCode.Found, client.get("https://api.hejto.pl/first").status)
        assertEquals(1, engine.requestHistory.size, "the Location must not be fetched")
        client.get("https://api.hejto.pl/second")
        assertNull(engine.requestHistory[1].headers[HttpHeaders.Cookie], "Set-Cookie is never replayed")

        client.close()
        app.close()
    }

    @Test
    fun theApiFromTheModuleUsesTheGivenUserAgentAndItsOwnClient() = runTest {
        val engine = MockEngine { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        val app = koinApplication {
            modules(coreModuleOver("Hejtownik/9.9.9 (module-test)", CoreLogger.None) { engine }, noTokens)
        }

        val result = app.koin.get<HejtoApi>().get("/posts", deserializer = JsonObject.serializer(), authMode = AuthMode.IfAvailable)

        assertIs<ApiResult.Ok<JsonObject>>(result)
        val request = engine.requestHistory.single()
        assertEquals("api.hejto.pl", request.url.host)
        assertEquals("Hejtownik/9.9.9 (module-test)", request.headers[HttpHeaders.UserAgent])
        assertNull(request.headers[HttpHeaders.Authorization], "NoTokenSource: logged out, no bearer")
        app.koin.get<HttpClient>().close()
        app.close()
    }

    @Test
    fun theLoggerGivenToTheModuleReachesTheApi() = runTest {
        val lines = mutableListOf<String>()
        val engine = MockEngine { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        val app = koinApplication {
            modules(coreModuleOver(TEST_UA, CoreLogger { lines += it }) { engine }, noTokens)
        }

        app.koin.get<HejtoApi>().get("/posts", deserializer = JsonObject.serializer(), authMode = AuthMode.None)

        assertEquals(listOf("api: GET /posts -> 200"), lines.map { it.substringBefore(" (") })
        app.koin.get<HttpClient>().close()
        app.close()
    }
}
