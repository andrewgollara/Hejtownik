package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.EliteSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class EliteOptionsScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private fun show(
        unlocked: Boolean,
        actions: SettingsActions = SettingsActions(),
        routeRows: Boolean = true,
        routeMode: RouteMode = RouteMode.Off,
    ) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            SettingsContent(
                state = SettingsUiState(local = LocalSettings(elite = EliteSettings(unlocked = unlocked)), routeMode = routeMode),
                version = AppVersion(name = "0.1.0", code = 1),
                actions = actions,
                routeRows = routeRows,
            )
        }
    }

    private fun type(text: String) = compose.onNodeWithText("Szukaj w ustawieniach").performTextInput(text)

    @Test
    fun whileLockedTheSearchForTheLoreFindsNothing() {
        show(unlocked = false)
        type("lore")
        compose.onNodeWithText("Nic nie znaleziono").assertIsDisplayed()
        compose.onNodeWithText("Biblioteka lore").assertDoesNotExist()
        compose.onNodeWithText("Opcje elitarne").assertDoesNotExist()
    }

    @Test
    fun whileLockedTheSearchForTheMemorialTextsFindsNothing() {
        show(unlocked = false)
        type("pamiatkowe")
        compose.onNodeWithText("Nic nie znaleziono").assertIsDisplayed()
        compose.onNodeWithText("Teksty pamiątkowe").assertDoesNotExist()
    }

    @Test
    fun whileLockedTheSearchForTheGroupItselfFindsNothing() {
        show(unlocked = false)
        type("elitarne")
        compose.onNodeWithText("Nic nie znaleziono").assertIsDisplayed()
    }

    @Test
    fun onceUnlockedTheSearchFindsTheEliteRows() {
        show(unlocked = true)
        type("lore")
        compose.onNodeWithText("Biblioteka lore").assertIsDisplayed()
        compose.onNodeWithText("Opcje elitarne").assertIsDisplayed()
        compose.onNodeWithText("Teksty pamiątkowe").assertDoesNotExist()
    }

    @Test
    fun unlockedTheGroupHasTheEditorTheLoreAndTheLockAndEachCallsItsAction() {
        val calls = mutableListOf<String>()
        show(
            unlocked = true,
            actions = SettingsActions(
                onOpenMemorialTexts = { calls += "memorial" },
                onOpenLoreLibrary = { calls += "lore" },
                onLockElite = { calls += "lock" },
            ),
        )
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Teksty pamiątkowe"))
        compose.onNodeWithText("Teksty pamiątkowe", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Biblioteka lore", useUnmergedTree = true).performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Zablokuj opcje elitarne"))
        compose.onNodeWithText("Zablokuj opcje elitarne", useUnmergedTree = true).performClick()
        assertEquals(listOf("memorial", "lore", "lock"), calls)
    }

    @Test
    fun theLoreIsNotInTheAboutGroupWhileTheOptionsAreLocked() {
        show(unlocked = false)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("O aplikacji"))
        compose.onNodeWithText("Biblioteka lore").assertDoesNotExist()
    }



    @Test
    fun theGithubFlavorShowsTheRouteRowInTheEliteGroupAndItOpensTheScreen() {
        val calls = mutableListOf<String>()
        show(unlocked = true, actions = SettingsActions(onOpenRouteSettings = { calls += "route" }), routeRows = true)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Kierowanie ruchu"))
        compose.onNodeWithText("Kierowanie ruchu", useUnmergedTree = true).assertIsDisplayed().performClick()
        assertEquals(listOf("route"), calls)
    }

    @Test
    fun theRowShowsTheModeInForce() {
        show(unlocked = true, routeMode = RouteMode.WireGuard)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Kierowanie ruchu"))
        compose.onNodeWithText("WireGuard", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun thePlayFlavorShowsNoRouteRowAndTheSearchFindsNone() {
        show(unlocked = true, routeRows = false)
        compose.onNodeWithText("Kierowanie ruchu").assertDoesNotExist()
        type("kierowanie")
        compose.onNodeWithText("Nic nie znaleziono").assertIsDisplayed()
    }

    @Test
    fun whileLockedTheRouteRowIsNotFoundBySearch() {
        show(unlocked = false, routeRows = true)
        type("kierowanie")
        compose.onNodeWithText("Nic nie znaleziono").assertIsDisplayed()
        compose.onNodeWithText("Kierowanie ruchu").assertDoesNotExist()
    }

    @Test
    fun withoutSayingSoTheRowFollowsTheDistributionOfThisBuild() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                SettingsContent(
                    state = SettingsUiState(local = LocalSettings(elite = EliteSettings(unlocked = true))),
                    version = AppVersion(name = "0.1.0", code = 1),
                    actions = SettingsActions(),
                )
            }
        }
        type("kierowanie")

        compose.onNodeWithText("Kierowanie ruchu").assertIsDisplayed()
    }
}
