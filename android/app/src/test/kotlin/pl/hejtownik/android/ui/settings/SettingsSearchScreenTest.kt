package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.settings.MessagingPanel
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.koin.compose.KoinApplication
import org.koin.dsl.module
import pl.hejtownik.android.account.ViewerStore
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
    fun aWordThatIsOnlyInTheNoteOfARowFindsTheRow() {
        show()
        type("limitu")
        compose.onNodeWithText("Ruchome obrazki (GIF)").assertIsDisplayed()
        compose.onNodeWithText("Gęstość kart").assertDoesNotExist()
    }

    @Test
    fun theThemeIsFoundByItsDescription() {
        show()
        type("CIEMNY")
        compose.onNodeWithText("Motyw").assertIsDisplayed()
    }

    @Test
    fun theWordVersionFindsTheVersionRowAndTheRowThatOpensTheAboutScreen() {
        show()
        type("wersja")
        compose.onNodeWithText("Wersja", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("0.1.0 (1)", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Wersja i informacje", useUnmergedTree = true).assertIsDisplayed()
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

    private val member = SettingsUiState(accountName = "kasia", messaging = MessagingPanel(bubblesAvailable = true))

    private fun showMember() = compose.setContent {
        KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
            HejtownikTheme(dynamicColor = false) {
                SettingsContent(state = member, version = AppVersion(name = "0.1.0", code = 1), actions = SettingsActions())
            }
        }
    }

    private fun scrollToMessages() {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Wiadomości") and hasClickAction())

        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Dymki jak w Messengerze"))
    }

    @Test
    fun theMessagesGroupOfAMemberIsOpenAtFirstAndTheBubblesSwitchIsOnTheList() {
        showMember()
        scrollToMessages()
        compose.onNodeWithText("Dymki jak w Messengerze").assertExists()
    }

    @Test
    fun theFoldButtonOfTheMessagesGroupIsLabelledBigEnoughAndFoldsAndUnfoldsTheGroup() {
        showMember()
        scrollToMessages()
        val fold = compose.onNode(groupIsOpen and hasClickAction() and hasText("Wiadomości"), useUnmergedTree = false)
        fold.assertHasClickAction().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Dymki jak w Messengerze").assertExists()
        fold.performClick()
        compose.onNodeWithText("Dymki jak w Messengerze").assertDoesNotExist()
        compose.onNode(groupIsFolded and hasClickAction() and hasText("Wiadomości")).performClick()
        compose.onNodeWithText("Dymki jak w Messengerze").assertExists()
    }

    @Test
    fun theAboutGroupStaysFoldedAtFirst() {
        showMember()
        compose.onNodeWithText("Wersja i informacje").assertDoesNotExist()
    }

    @Test
    fun searchingForBubblesFindsTheRowEvenAfterTheGroupWasFolded() {
        showMember()
        scrollToMessages()
        compose.onNode(groupIsOpen and hasClickAction() and hasText("Wiadomości")).performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Szukaj w ustawieniach"))
        type("dymki")
        compose.onNodeWithText("Dymki jak w Messengerze").assertIsDisplayed()
        compose.onNodeWithText("Wiadomości").assertIsDisplayed()
    }
}

private val groupIsOpen = androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Rozwinięte")
private val groupIsFolded = androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Zwinięte")
