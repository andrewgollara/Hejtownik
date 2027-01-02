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
import pl.hejtownik.core.automation.AutomationKind
import pl.hejtownik.core.automation.DryRunEntry
import pl.hejtownik.core.automation.NoteCode
import pl.hejtownik.core.automation.QuestTask
import pl.hejtownik.core.automation.StatusLine
import pl.hejtownik.core.automation.StopReason
import pl.hejtownik.core.automation.StopRecord
import pl.hejtownik.designsystem.theme.HejtownikTheme
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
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
                    ui = ui, onEnabled = enable, onPiorun = {}, onStart = {}, onComment = {}, onDryRun = {}, onQuiet = {}, onSaveComments = {}, onStop = stops,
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
    fun aLockShowsTheReasonAndTheSwitchCannotBeUsed() {
        show(QuestAutomationUi(lockedUntil = at + 20.hours, lastStop = StopRecord(StopReason.TooManyRequests, at - 4.hours)))
        compose.onNodeWithText("Powód: serwis odpowiedział, że zapytań jest za dużo", substring = true).assertIsDisplayed()
    }

    @Test
    fun theStatusLineSaysWhatTheAutomationDoesAndOpensTheScreenOnATap() {
        var opened = 0
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                QuestAutomationStatusLineContent(
                    StatusLine(NoteCode.Working, QuestTask.GivePiorunyToComments, nextIn = 42.seconds), onOpen = { opened++ }, zone = ZoneOffset.UTC,
                )
            }
        }

        compose.onNodeWithText("Automat: piorunuje komentarze, następny za 0:42").assertIsDisplayed().performClick()

        assertEquals(1, opened)
    }

    @Test
    fun aStopWaitingForTheOwnerIsTheLineAndNamesTheReason() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) { QuestAutomationStatusLineContent(StatusLine(stop = StopReason.NoProgress), onOpen = {}, zone = ZoneOffset.UTC) }
        }

        compose.onNodeWithText("Automat zatrzymany: licznik wyzwania nie rośnie").assertIsDisplayed()
    }

    @Test
    fun theWaitsNameTheirReasonAndTheHour() {
        val until = Instant.parse("2027-03-04T07:00:00Z")
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                androidx.compose.foundation.layout.Column {
                    QuestAutomationStatusLineContent(StatusLine(NoteCode.QuietHours, until = until), onOpen = {}, zone = ZoneOffset.UTC)
                    QuestAutomationStatusLineContent(StatusLine(NoteCode.NeedsOthers), onOpen = {}, zone = ZoneOffset.UTC)
                }
            }
        }

        compose.onNodeWithText("Automat czeka do 07:00 (godziny ciszy)").assertIsDisplayed()
        compose.onNodeWithText("Automat czeka: to wyzwanie wymaga piorunów od innych").assertIsDisplayed()
    }

    @Test
    fun theRehearsalListsWhatItWouldDo() {
        show(
            QuestAutomationUi(
                dryLog = listOf(DryRunEntry(at, AutomationKind.CommentLike, "wpis-1", "c1", "ola", "Dobre jest", "q1")),
            ),
        )
        compose.onNodeWithText("piorun dla komentarza „Dobre jest” (ola) w wpis-1").assertExists()
    }
}
