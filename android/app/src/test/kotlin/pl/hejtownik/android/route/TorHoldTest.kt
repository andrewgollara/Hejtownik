package pl.hejtownik.android.route

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.koinApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.BuildConfig
import pl.hejtownik.android.di.hejtownikModules
import pl.hejtownik.android.stripKotlinComments
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class TorHoldTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir")))

    private val propertyGiven = System.getProperty("hejtownik.torModulePublished").orEmpty()

    @Test
    fun theConstantFollowsTheGradlePropertyAndIsFalseWithoutIt() {
        assertEquals(propertyGiven == "true", BuildConfig.TOR_MODULE_PUBLISHED, "BuildConfig.TOR_MODULE_PUBLISHED vs -PtorModulePublished='$propertyGiven'")
        if (propertyGiven.isEmpty()) assertFalse(BuildConfig.TOR_MODULE_PUBLISHED, "the default of a build nobody configured is: held")
    }

    @Test
    fun theBuildFileDefaultIsFalseAndTheOnlyOverrideIsTheGradleProperty() {
        val gradle = File(appDir, "build.gradle.kts").readText()
        assertTrue(Regex("""gradleProperty\("torModulePublished"\)""").containsMatchIn(gradle), "the property is read")
        assertTrue(Regex("\"\",\\s*\"false\"\\s*->\\s*false").containsMatchIn(gradle), "absent or false means held")
        assertTrue(Regex("""buildConfigField\("boolean",\s*"TOR_MODULE_PUBLISHED",\s*torModulePublished\.toString\(\)""").containsMatchIn(gradle), "nothing but the property feeds the constant")
    }

    @Test
    fun theOfferIsTheFlavorAndThePublication() {
        assertEquals(BuildConfig.ROUTE_TOR && BuildConfig.TOR_MODULE_PUBLISHED, TorOffer.offered)
        if (!BuildConfig.TOR_MODULE_PUBLISHED) assertFalse(TorOffer.offered, "held: the github build offers no Tor either")
    }

    @Test
    fun aHeldBuildBuildsNeitherTheTorEngineNorTheInstaller() {
        var engines = 0
        var managers = 0
        val engine = torEngineFor(offered = false) { engines++; error("the real Tor engine must not be built while Tor is held") }
        val manager = torModuleManagerFor(offered = false) { managers++; error("the real module manager must not be built while Tor is held") }
        assertEquals(0, engines)
        assertEquals(0, managers)
        assertEquals(RouteMode.Tor, engine.mode)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion), engine.availability)
        assertEquals(TorModuleState.Hidden, manager.state.value)

        manager.download()
        assertEquals(TorModuleState.Hidden, manager.state.value)
    }

    @Test
    fun anOfferingBuildBuildsThem() {
        var engines = 0
        var managers = 0
        val fake = NotYetEngine(RouteMode.Tor)
        val manager = TorModuleManager.none()
        assertEquals(fake, torEngineFor(offered = true) { engines++; fake })
        assertEquals(manager, torModuleManagerFor(offered = true) { managers++; manager })
        assertEquals(1, engines)
        assertEquals(1, managers)
    }

    private class NoSecrets : SecretStore {
        override suspend fun read(key: String): String? = null
        override suspend fun write(key: String, value: String) = Unit
        override suspend fun remove(key: String) = Unit
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun theWiredAppOffersTorExactlyWhenTheBuildDoes() {

        kotlinx.coroutines.Dispatchers.setMain(StandardTestDispatcher())
        try {
            val koin = koinApplication {
                androidContext(ApplicationProvider.getApplicationContext<Application>())
                modules(hejtownikModules(secretStore = NoSecrets(), route = RouteController(RouteMode.Off), userAgent = "Hejtownik/test"))
            }.koin
            val ui = koin.get<RouteSettingsViewModel>().state.value
            assertEquals(TorOffer.offered, ui.offersTor)
            if (!TorOffer.offered) {
                assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion), koin.get<RouteSwitcher>().availability(RouteMode.Tor))
                assertEquals(TorModuleState.Hidden, ui.module, "no module row, no download button")
                assertEquals(TorModuleState.Hidden, koin.get<TorModuleManager>().state.value)
                assertIs<RouteChange.Unavailable>(koin.get<RouteSettingsViewModel>().select(RouteMode.Tor))
            }
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }

    @Test
    fun theApplicationHandsTheOfferToTheStoredModeAndGatesTheStagedImport() {
        val app = stripKotlinComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/HejtownikApp.kt").readText())
        assertTrue(Regex("""routeControllerFor\(RouteModeStore\.of\(this\),\s*torOffered\s*=\s*TorOffer\.offered""").containsMatchIn(app), "the stored mode is read against the offer")
        assertTrue(Regex("""if\s*\(TorOffer\.offered\)\s*importStagedTorModule\(this\)""").containsMatchIn(app), "no module file is imported while Tor is held")
    }

    @Test
    fun theModuleAndTheEngineAreOnlyBuiltBehindTheOffer() {
        val module = stripKotlinComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/di/AppModule.kt").readText())
        assertTrue("torEngineFor(TorOffer.offered)" in module, "the Tor engine of the graph")
        assertTrue("torModuleManagerFor(TorOffer.offered)" in module, "the module manager of the graph")
        assertTrue("offersTor = TorOffer.offered" in module, "the screen")
        assertFalse("offersTor = BuildConfig.ROUTE_TOR" in module)
    }
}
