package pl.hejtownik.android.ui.route

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.RouteView
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class RouteBannerTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private fun show(view: RouteView, onRetry: () -> Unit = {}, onDisable: () -> Unit = {}) = compose.setContent {
        HejtownikTheme(dynamicColor = false) { RouteBanner(view = view, onRetry = onRetry, onDisable = onDisable) }
    }

    private fun blocked(mode: RouteMode, reason: RouteBlock) = RouteView(mode, RouteState.Blocked(reason))

    @Test
    fun aClosedGateShowsTheReasonTheFactThatTrafficIsHeldAndBothActions() {
        show(blocked(RouteMode.Tor, RouteBlock.Failed("x")))
        compose.onNodeWithText("Tor nie działa").assertIsDisplayed()
        compose.onNodeWithText("Ruch aplikacji jest wstrzymany. Nic nie idzie bezpośrednio.").assertIsDisplayed()
        compose.onNodeWithText("Spróbuj ponownie").assertIsDisplayed()
        compose.onNodeWithText("Wyłącz").assertIsDisplayed()
    }

    @Test
    fun anEngineThatIsNotThereYetIsSaidSo() {
        show(blocked(RouteMode.Tor, RouteBlock.Failed(RouteFailure.NotAvailable)))
        compose.onNodeWithText("Tor nie jest jeszcze dostępny w tej wersji aplikacji").assertIsDisplayed()
    }

    @Test
    fun progressIsShownWhileStarting() {
        show(blocked(RouteMode.Tor, RouteBlock.Starting(45)))
        compose.onNodeWithText("Tor: uruchamianie 45%").assertIsDisplayed()
    }

    @Test
    fun everyKindOfReasonHasABannerWithBothActions() {
        val reasons = listOf(
            RouteMode.Tor to RouteBlock.ModuleMissing, RouteMode.Tor to RouteBlock.ModuleInvalid, RouteMode.Tor to RouteBlock.Starting(null),
            RouteMode.WireGuard to RouteBlock.TunnelDown, RouteMode.WireGuard to RouteBlock.ConsentNeeded, RouteMode.Tor to RouteBlock.Switching,
            RouteMode.Tor to RouteBlock.WebViewUnsupported,
        )
        var current by androidx.compose.runtime.mutableStateOf(blocked(reasons.first().first, reasons.first().second))
        compose.setContent { HejtownikTheme(dynamicColor = false) { RouteBanner(current, onRetry = {}, onDisable = {}) } }
        for ((mode, reason) in reasons) {
            current = blocked(mode, reason)
            compose.waitForIdle()
            compose.onNodeWithText("Spróbuj ponownie").assertIsDisplayed()
            compose.onNodeWithText("Wyłącz").assertIsDisplayed()
        }
    }

    @Test
    fun theActionsCallBack() {
        val calls = mutableListOf<String>()
        show(blocked(RouteMode.WireGuard, RouteBlock.TunnelDown), onRetry = { calls += "retry" }, onDisable = { calls += "off" })
        compose.onNodeWithText("Tunel WireGuard nie działa").assertIsDisplayed()
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        compose.onNodeWithText("Wyłącz").performClick()
        assertEquals(listOf("retry", "off"), calls)
    }

    @Test
    fun anOpenGateShowsNothing() {
        var current by androidx.compose.runtime.mutableStateOf(RouteView(RouteMode.Off, RouteState.Off))
        compose.setContent { HejtownikTheme(dynamicColor = false) { RouteBanner(current, onRetry = {}, onDisable = {}) } }
        for (view in listOf(RouteView(RouteMode.Off, RouteState.Off), RouteView(RouteMode.Tor, RouteState.Ready))) {
            current = view
            compose.waitForIdle()
            compose.onNodeWithText("Wyłącz").assertDoesNotExist()
            compose.onNodeWithText("Spróbuj ponownie").assertDoesNotExist()
        }
    }

    @Test
    fun theReasonIsAnnouncedWhenItChanges() {
        show(blocked(RouteMode.Tor, RouteBlock.Failed("x")))
        val node = compose.onNode(hasText("Tor nie działa"), useUnmergedTree = true).fetchSemanticsNode()

        var found = false
        var n: androidx.compose.ui.semantics.SemanticsNode? = node
        while (n != null) {
            if (n.config.contains(SemanticsProperties.LiveRegion) && n.config[SemanticsProperties.LiveRegion] == LiveRegionMode.Polite) found = true
            n = n.parent
        }
        assertTrue(found, "TalkBack must read the banner when it appears")
    }
}
