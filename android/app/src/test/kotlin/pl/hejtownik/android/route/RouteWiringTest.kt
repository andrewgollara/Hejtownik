package pl.hejtownik.android.route

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.koinApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.di.hejtownikModules
import pl.hejtownik.android.stripKotlinComments
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class RouteWiringTest {

    private class NoSecrets : SecretStore {
        override suspend fun read(key: String): String? = null
        override suspend fun write(key: String, value: String) = Unit
        override suspend fun remove(key: String) = Unit
    }

    private fun koinOver(route: RoutePolicy) = koinApplication {
        androidContext(ApplicationProvider.getApplicationContext<Application>())
        modules(hejtownikModules(secretStore = NoSecrets(), route = route, userAgent = "Hejtownik/test"))
    }.koin

    @Test
    fun theApiClientOfTheAppModulesIsHeldBackByTheSameRouteThatIsBound() = runBlocking {
        val origin = HttpStub()
        val socks = Socks5Stub()
        try {
            val route = RouteController(RouteMode.Tor)
            val koin = koinOver(route)
            assertSame(route, koin.get<RoutePolicy>())
            val api = koin.get<HttpClient>()

            assertFailsWith<RouteBlockedException> { api.get("http://127.0.0.1:${origin.port}/x") }
            assertEquals(0, origin.accepts)
            assertEquals(0, socks.accepts)

            route.reportReady(RouteMode.Tor, socks.port)
            assertEquals("ok", api.get("http://api.hejto.invalid:${origin.port}/x").bodyAsText())
            assertEquals("api.hejto.invalid", socks.connects.single().host, "the name went to the proxy, unresolved")
            assertEquals(0, origin.accepts)
        } finally {
            origin.close()
            socks.close()
        }
    }

    @Test
    fun thePlayersOfTheAppModulesOpenNothingWhileTheRouteIsBlocked() {
        val origin = HttpStub()
        try {
            val players = koinOver(RouteController(RouteMode.Tor)).get<RoutedPlayers>()
            assertFailsWith<RouteBlockedException> {
                players.client.newCall(okhttp3.Request.Builder().url("http://127.0.0.1:${origin.port}/v.mp4").build()).execute()
            }
            assertEquals(0, origin.accepts)
        } finally {
            origin.close()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun theSwitcherOfTheAppModulesDrivesTheSameControllerThatIsBound() {

        kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.test.StandardTestDispatcher())
        try {
            val route = RouteController(RouteMode.Tor)
            val koin = koinOver(route)
            assertSame(route, koin.get<RouteSwitcher>().policy, "a wrapped policy would make every tap on the settings a no-op")
            assertEquals(RouteMode.Tor, koin.get<RouteSettingsViewModel>().state.value.view.mode)
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }

    @Test
    fun theApplicationStartsTheEngineOfThePersistedModeRightAfterKoin() {
        val source = stripKotlinComments(File(checkNotNull(System.getProperty("user.dir")), "src/main/kotlin/pl/hejtownik/android/HejtownikApp.kt").readText())
        val resumed = source.indexOf("koin.get<RouteSwitcher>().resume()")
        assertTrue(resumed > source.indexOf("startKoin {"), "after Koin exists")
        assertTrue(resumed >= 0)
    }

    @Test
    fun theApplicationBuildsTheRouteBeforeKoinAndHandsItOn() {
        val source = stripKotlinComments(File(checkNotNull(System.getProperty("user.dir")), "src/main/kotlin/pl/hejtownik/android/HejtownikApp.kt").readText())
        val created = source.indexOf("routeControllerFor(RouteModeStore.of(")
        assertTrue(created >= 0, "the app reads the persisted mode through the synchronous store")
        assertTrue(created < source.indexOf("startKoin {"), "...and before Koin builds the network client")
        assertTrue("route = route" in source, "the same controller is the one the modules bind")
    }
}
