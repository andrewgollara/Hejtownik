package pl.hejtownik.android.ui.route

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.route.NotYetEngine
import pl.hejtownik.android.route.RouteSwitcher
import pl.hejtownik.android.route.WebViewGate
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class RouteBannerHostTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun tearDown() = scope.cancel()

    private fun show(controller: RouteController) {
        val switcher = RouteSwitcher(controller, listOf(NotYetEngine(RouteMode.Tor), NotYetEngine(RouteMode.WireGuard)), scope)
        compose.setContent {
            HejtownikTheme(dynamicColor = false) { RouteBannerHost(switcher = switcher, webViewGate = WebViewGate.Open) { Text("ekran logowania") } }
        }
    }

    @Test
    fun aClosedGateShowsTheBannerOverTheScreenAndOffTakesItAway() {
        val controller = RouteController(RouteMode.Tor)
        controller.report(RouteMode.Tor, RouteBlock.Failed("x"))
        show(controller)
        compose.onNodeWithText("ekran logowania").assertIsDisplayed()
        compose.onNodeWithText("Tor nie działa").assertIsDisplayed()

        compose.onNodeWithText("Wyłącz").performClick()
        compose.waitUntil(5_000) { controller.state.value == RouteState.Off }
        compose.waitForIdle()

        assertEquals(RouteMode.Off, controller.mode)
        compose.onNodeWithText("Tor nie działa").assertDoesNotExist()
        compose.onNodeWithText("ekran logowania").assertIsDisplayed()
    }

    @Test
    fun theBannerFollowsTheRouteWhileItIsShown() {
        val controller = RouteController(RouteMode.Tor)
        show(controller)
        compose.onNodeWithText("Tor: uruchamianie").assertIsDisplayed()
        controller.report(RouteMode.Tor, RouteBlock.Starting(60))
        compose.waitForIdle()
        compose.onNodeWithText("Tor: uruchamianie 60%").assertIsDisplayed()
        controller.reportReady(RouteMode.Tor, 9050)
        compose.waitForIdle()
        compose.onNodeWithText("Wyłącz").assertDoesNotExist()
    }

    @Test
    fun retryReachesTheEngineOfTheSwitcher() {
        val controller = RouteController(RouteMode.Tor)
        controller.report(RouteMode.Tor, RouteBlock.Failed("x"))
        show(controller)
        compose.onNodeWithText("Spróbuj ponownie").performClick()

        compose.waitUntil(5_000) { controller.state.value == RouteState.Blocked(RouteBlock.Failed(pl.hejtownik.android.route.RouteFailure.NotAvailable)) }
        compose.waitForIdle()
        compose.onNodeWithText("Tor nie jest jeszcze dostępny w tej wersji aplikacji").assertIsDisplayed()
    }
}
