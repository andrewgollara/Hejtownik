package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.designsystem.theme.HejtownikTheme

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsSearchScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private fun show() = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            SettingsContent(state = SettingsUiState(), version = AppVersion(name = "0.1.0", code = 1), actions = SettingsActions())
        }
    }

    private fun type(text: String) = compose.onNodeWithText("Szukaj w ustawieniach").performTextInput(text)

    @Test
    fun withoutAQueryTheWholeListIsThere() {
        show()
        compose.onNodeWithText("Motyw").assertIsDisplayed()
        compose.onNodeWithText("Czarne tło (AMOLED)").assertIsDisplayed()
        compose.onNodeWithText("Nic nie znaleziono").assertDoesNotExist()
    }

    @Test
    fun aWordWithoutAccentsFindsTheRowAndItsGroupAndHidesTheOthers() {
        show()
        type("czarne")
        compose.onNodeWithText("Czarne tło (AMOLED)").assertIsDisplayed()
        compose.onNodeWithText("Wygląd").assertIsDisplayed()
        compose.onNodeWithText("Gęstość kart").assertDoesNotExist()
        compose.onNodeWithText("Nic nie znaleziono").assertDoesNotExist()
    }

    @Test
    fun theThemeIsFoundByItsDescription() {
        show()
        type("CIEMNY")
        compose.onNodeWithText("Motyw").assertIsDisplayed()
    }

    @Test
    fun aQueryThatMatchesNothingSaysSoAndClearingBringsTheListBack() {
        show()
        type("zzzzzz")
        compose.onNodeWithText("Nic nie znaleziono").assertIsDisplayed()
        compose.onNodeWithText("Gęstość kart").assertDoesNotExist()
        compose.onNodeWithContentDescription("Wyczyść wyszukiwanie").performClick()
        compose.onNodeWithText("Nic nie znaleziono").assertDoesNotExist()
        compose.onNodeWithText("Motyw").assertIsDisplayed()
    }
}
