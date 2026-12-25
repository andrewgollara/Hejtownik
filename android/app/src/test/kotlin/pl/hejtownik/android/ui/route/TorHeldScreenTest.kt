package pl.hejtownik.android.ui.route

import android.app.Application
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
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteSettingsUi
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.android.route.RouteView
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class TorHeldScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val notThere = RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion)

    private fun held(notice: Boolean) = RouteSettingsUi(
        view = RouteView(RouteMode.Off, RouteState.Off),
        tor = notThere,
        wireGuard = RouteAvailability.Available,
        offersTor = false,
        torHeldNotice = notice,
    )

    private fun show(state: RouteSettingsUi, calls: MutableList<String> = mutableListOf()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            RouteSettingsContent(
                state = state,
                onSelect = { calls += "select:$it" },
                onDisable = {},
                onRetry = {},
                onCheck = {},
                onDismissTorHeldNotice = { calls += "dismiss" },
            )
        }
    }

    @Test
    fun aHeldBuildHasNoTorRowNoModuleAndNoDownload() {
        show(held(notice = false))
        compose.onNodeWithText("Wyłączone").assertIsDisplayed()
        compose.onNodeWithText("WireGuard").assertIsDisplayed()
        assertEquals(0, compose.onAllNodes(hasText("Tor")).fetchSemanticsNodes().size, "no Tor row")
        for (text in listOf("Pobierz Tora", "moduł Tora", "Moduł Tora", "przez sieć Tor")) {
            assertEquals(0, compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size, text)
        }
    }

    @Test
    fun theNoticeSaysTorWasTurnedOffAndItsButtonDismissesIt() {
        val calls = mutableListOf<String>()
        show(held(notice = true), calls)
        compose.onNodeWithText("Tor jest w tej wersji niedostępny", substring = true).assertIsDisplayed()
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf("dismiss"), calls)
    }

    @Test
    fun withoutTheNoticeNothingIsSaidAboutIt() {
        show(held(notice = false))
        assertEquals(0, compose.onAllNodes(hasText("niedostępny", substring = true)).fetchSemanticsNodes().size)
    }
}
