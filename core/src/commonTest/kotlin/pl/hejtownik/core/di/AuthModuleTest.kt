package pl.hejtownik.core.di

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.test.runTest
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import pl.hejtownik.core.api.TokenSource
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
import kotlin.test.assertSame

class AuthModuleTest {

    @Test
    fun authModuleWiresSessionManagerAsTokenSource() {
        val secretStore = InMemorySecretStore()
        val httpModule = module {
            single<HttpClient> { HttpClient(MockEngine { respond("") }) { followRedirects = false } }
        }

        val app = koinApplication { modules(httpModule, authModule(secretStore, "Hejtownik/0.1 (test)")) }
        val koin = app.koin

        val manager = koin.get<SessionManager>()
        assertSame(manager, koin.get<TokenSource>())
        assertIs<HejtoWebLogin>(koin.get<LoginStrategy>())
        assertSame(secretStore, koin.get<SecretStore>())
        koin.get<HttpClient>().close()
        app.close()
    }

    @Test
    fun theBindingsAreSingletonsOverTheGivenSecretStore() = runTest {
        val secretStore = InMemorySecretStore()
        val httpModule = module {
            single<HttpClient> { HttpClient(MockEngine { respond("") }) { followRedirects = false } }
        }
        val app = koinApplication { modules(httpModule, authModule(secretStore, "Hejtownik/0.1 (test)")) }
        val koin = app.koin

        assertSame(koin.get<SessionManager>(), koin.get<SessionManager>())
        assertSame(koin.get<SessionStore>(), koin.get<SessionStore>())

        val sessionStore = koin.get<SessionStore>()
        sessionStore.saveSession(
            Session(accessToken = "t1", expiresAtEpochMillis = 4_000_000_000_000L, username = "kasia"),
        )
        koin.get<SessionManager>().restore()
        assertEquals("kasia", (koin.get<SessionManager>().state.value as SessionState.LoggedIn).username)

        koin.get<HttpClient>().close()
        app.close()
    }
}
