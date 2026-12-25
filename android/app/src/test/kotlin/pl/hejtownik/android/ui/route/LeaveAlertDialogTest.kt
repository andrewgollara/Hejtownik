package pl.hejtownik.android.ui.route

import android.app.Application
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class LeaveAlertDialogTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    @Test
    fun showsTitleEveryLineAndBothButtonsAndRoutesTheClicks() {
        var confirmed = 0
        var dismissed = 0
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                LeaveAlertDialog(
                    title = "Tytuł",
                    lines = listOf("pierwsza", "druga"),
                    confirmLabel = "Tak",
                    cancelLabel = "Nie",
                    onConfirm = { confirmed++ },
                    onDismiss = { dismissed++ },
                )
            }
        }
        compose.onNodeWithText("Tytuł").assertExists()
        compose.onNodeWithText("pierwsza").assertExists()
        compose.onNodeWithText("druga").assertExists()
        compose.onNodeWithText("Nie").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(0 to 1, confirmed to dismissed)
        compose.onNodeWithText("Tak").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1 to 1, confirmed to dismissed)
    }

    @Test
    fun withoutACancelLabelThereIsOnlyTheConfirmButton() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                LeaveAlertDialog(title = "T", lines = listOf("x"), confirmLabel = "Zamknij", cancelLabel = null, onConfirm = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText("Zamknij").assertExists()
        compose.onNodeWithText("Anuluj").assertDoesNotExist()
    }
}
