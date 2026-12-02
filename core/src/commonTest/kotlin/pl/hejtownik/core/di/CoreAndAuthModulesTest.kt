package pl.hejtownik.core.di

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.koin.core.Koin
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.TEST_UA
import pl.hejtownik.core.api.TokenSource
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.auth.HejtoWebLogin
import pl.hejtownik.core.auth.InMemorySecretStore
import pl.hejtownik.core.auth.LoginStrategy
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.auth.SessionStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

class CoreAndAuthModulesTest {

    private fun app(
        secretStore: SecretStore = InMemorySecretStore(),
        coreFirst: Boolean = true,
        engine: MockEngine = MockEngine { respond("{}", HttpStatusCode.OK, jsonHeaders) },
    ): KoinApplication {
        val core: Module = coreModuleOver(TEST_UA, CoreLogger.None) { engine }
        val auth: Module = authModule(secretStore, TEST_UA)

        return koinApplication { if (coreFirst) modules(core, auth) else modules(auth, core) }
    }

    @Test
    fun everyBindingResolvesWhenBothModulesAreLoaded() {
        for (coreFirst in listOf(true, false)) {
            val koin = app(coreFirst = coreFirst).koin

            val api = koin.get<HejtoApi>()
            val manager = koin.get<SessionManager>()

            assertSame(api, koin.get<HejtoApi>())
            assertSame(manager, koin.get<TokenSource>(), "the API's TokenSource is the SessionManager")
            assertIs<HejtoWebLogin>(koin.get<LoginStrategy>())
            assertSame(koin.get<HttpClient>(), koin.get<HttpClient>(), "API and login share the one HttpClient binding")
            assertEquals(SessionState.Unknown, manager.state.value, "nothing runs at resolution time")
            koin.get<HttpClient>().close()
            koin.close()
        }
    }

    @Test
    fun theResolutionOrderDoesNotMatter() {

        val entryPoints: List<(Koin) -> Any> = listOf(
            { it.get<HejtoApi>() },
            { it.get<SessionManager>() },
            { it.get<TokenSource>() },
            { it.get<LoginStrategy>() },
            { it.get<SessionStore>() },
            { it.get<HttpClient>() },
        )
        for (resolve in entryPoints) {
            val koin = app().koin
            resolve(koin)

            koin.get<HejtoApi>()
            koin.get<SessionManager>()
            koin.get<HttpClient>().close()
            koin.close()
        }
    }

    @Test
    fun theApiTakesItsBearerFromTheSessionManagerOfTheAuthModule() = runTest {
        val secrets = InMemorySecretStore()
        SessionStore(secrets).saveSession(
            Session(accessToken = "FAKE_TOKEN", expiresAtEpochMillis = 4_000_000_000_000L, username = "kasia"),
        )
        val engine = MockEngine { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        val koin = app(secrets, engine = engine).koin
        koin.get<SessionManager>().restore()

        val result = koin.get<HejtoApi>().get("/posts", deserializer = JsonObject.serializer(), authMode = AuthMode.IfAvailable)

        assertIs<ApiResult.Ok<JsonObject>>(result)
        val request = engine.requestHistory.single()
        assertEquals("api.hejto.pl", request.url.host)
        assertEquals("Bearer FAKE_TOKEN", request.headers[HttpHeaders.Authorization])
        assertEquals(TEST_UA, request.headers[HttpHeaders.UserAgent])
        koin.get<HttpClient>().close()
        koin.close()
    }

    @Test
    fun beforeRestoreOrWhenLoggedOutTheApiSendsNoBearer() = runTest {
        val engine = MockEngine { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        val koin = app(engine = engine).koin

        koin.get<HejtoApi>().get("/posts", deserializer = JsonObject.serializer(), authMode = AuthMode.IfAvailable)
        koin.get<SessionManager>().restore()
        koin.get<HejtoApi>().get("/posts", deserializer = JsonObject.serializer(), authMode = AuthMode.IfAvailable)

        assertEquals(2, engine.requestHistory.size)
        engine.requestHistory.forEach { assertNull(it.headers[HttpHeaders.Authorization]) }
        koin.get<HttpClient>().close()
        koin.close()
    }
}
