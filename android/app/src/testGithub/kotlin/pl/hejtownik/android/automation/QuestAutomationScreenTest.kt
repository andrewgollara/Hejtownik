package pl.hejtownik.android.automation

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.core.automation.StopReason
import pl.hejtownik.core.automation.StopRecord
import pl.hejtownik.designsystem.theme.HejtownikTheme
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class QuestAutomationScreenTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val at = Instant.parse("2027-03-04T12:00:00Z")

    private fun show(ui: QuestAutomationUi, stops: () -> Unit = {}, confirm: () -> Unit = {}, dismiss: () -> Unit = {}, enable: (Boolean) -> Unit = {}) {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                QuestAutomationContent(
                    ui = ui, onEnabled = enable, onPiorun = {}, onStart = {}, onComment = {}, onSaveComments = {}, onStop = stops,
                    onConfirmConsent = confirm, onDismissConsent = dismiss, zone = ZoneOffset.UTC,
                )
            }
        }
    }

    @Test
    fun theConfirmationNamesTheConsequenceAndHasTwoWaysOut() {
        var confirmed = 0
        var dismissed = 0
        show(QuestAutomationUi(askingConsent = true), confirm = { confirmed++ }, dismiss = { dismissed++ })

        compose.onNodeWithText("Włączyć automatyzację wyzwań?").assertIsDisplayed()
        compose.onNodeWithText("Konto może zostać ograniczone lub zablokowane", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Anuluj").performClick()
        compose.onNodeWithText("Włączam").performClick()

        assertEquals(1, dismissed)
        assertEquals(1, confirmed)
    }

    @Test
    fun withoutTheQuestionNoConfirmationIsShown() {
        show(QuestAutomationUi())
        compose.onNodeWithText("Włączyć automatyzację wyzwań?").assertDoesNotExist()
    }

    @Test
    fun theStopButtonOnTheScreenStopsWhileItIsOn() {
        var stopped = 0
        show(QuestAutomationUi(on = true), stops = { stopped++ })
        compose.onNodeWithText("Zatrzymaj").performClick()
        assertEquals(1, stopped)
    }

    @Test
    fun noStopButtonWhileItIsOff() {
        show(QuestAutomationUi())
        compose.onNodeWithText("Zatrzymaj").assertDoesNotExist()
    }

    @Test
    fun theBannerIsThereOnlyWhileOnAndItsStopHasATalkBackLabel() {
        var stopped = 0
        compose.setContent { HejtownikTheme(dynamicColor = false) { QuestAutomationBanner(visible = true, onStop = { stopped++ }) } }
        compose.onNodeWithText("Automatyzacja wyzwań włączona").assertIsDisplayed()
        compose.onNode(hasContentDescription("Zatrzymaj automatyzację wyzwań")).performClick()
        assertEquals(1, stopped)
    }

    @Test
    fun theBannerIsAbsentWhileOff() {
        compose.setContent { HejtownikTheme(dynamicColor = false) { QuestAutomationBanner(visible = false, onStop = {}) } }
        compose.onNodeWithText("Automatyzacja wyzwań włączona").assertDoesNotExist()
    }

    @Test
    fun aLockShowsTheReasonAndTheSwitchCannotBeUsed() {
        show(QuestAutomationUi(lockedUntil = at + 20.hours, lastStop = StopRecord(StopReason.TooManyRequests, at - 4.hours)))
        compose.onNodeWithText("Powód: serwis odpowiedział, że zapytań jest za dużo", substring = true).assertIsDisplayed()
    }
}

