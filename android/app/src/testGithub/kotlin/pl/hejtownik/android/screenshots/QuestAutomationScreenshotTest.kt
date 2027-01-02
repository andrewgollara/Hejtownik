package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.automation.AutomationPrefs
import pl.hejtownik.android.automation.QuestAutomationContent
import pl.hejtownik.android.automation.QuestAutomationEliteRowContent
import pl.hejtownik.android.automation.QuestAutomationStatusLineContent
import pl.hejtownik.android.automation.QuestAutomationUi
import pl.hejtownik.core.automation.AutomationCounters
import pl.hejtownik.core.automation.AutomationKind
import pl.hejtownik.core.automation.DryRunEntry
import pl.hejtownik.core.automation.NoteCode
import pl.hejtownik.core.automation.QuestTask
import pl.hejtownik.core.automation.StatusLine
import pl.hejtownik.core.automation.StopReason
import pl.hejtownik.core.automation.StopRecord
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class QuestAutomationScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val at = Instant.parse("2027-03-04T12:00:00Z")
    private val off = QuestAutomationUi()
    private val on = QuestAutomationUi(
        prefs = AutomationPrefs(enabled = true, consented = true, piorun = true, start = true, comment = true, comments = listOf("Ciekawe!", "Dzięki za wpis.")),
        on = true,
        counters = AutomationCounters(lastHour = 3, lastDay = 11),
    )
    private val locked = QuestAutomationUi(
        prefs = AutomationPrefs(consented = true, piorun = true),
        lockedUntil = at + 20.hours,
        lastStop = StopRecord(StopReason.TooManyRequests, at - 4.hours),
        counters = AutomationCounters(lastHour = 0, lastDay = 12),
    )

    @Composable
    private fun Screen(ui: QuestAutomationUi) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Scaffold(
                    modifier = Modifier.fillMaxWidth(),
                    topBar = { HejtoDetailTopBar(title = "Automatyzacja wyzwań", onBack = {}) },
                ) { padding ->
                    QuestAutomationContent(
                        ui = ui, onEnabled = {}, onPiorun = {}, onStart = {}, onComment = {}, onDryRun = {}, onQuiet = {}, onSaveComments = {}, onStop = {},
                        onConfirmConsent = {}, onDismissConsent = {}, modifier = Modifier.padding(padding), zone = ZoneOffset.UTC,
                    )
                }
            }
        }
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { content() } }
        for (each in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = each
            compose.waitForIdle()
            compose.onRoot().shoot("quest-automation-$name-${if (each == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun screenOff() = capture("off") { Screen(off) }

    @Test
    fun screenOnWithTheBanner() = capture("on") { Screen(on) }

    @Test
    fun screenLockedAfterAStop() = capture("locked") { Screen(locked) }

    @Test
    fun theOneTimeConfirmation() = capture("consent") { Screen(off.copy(askingConsent = true)) }

    @Test
    fun theRehearsalListAndTheNewChoices() = capture("dry-run") {
        Screen(
            on.copy(
                prefs = on.prefs.copy(dryRun = true),
                dryLog = listOf(
                    DryRunEntry(at, AutomationKind.CommentLike, "kot-na-dachu", "c1", "ola", "Dobre jest", "q1"),
                    DryRunEntry(at, AutomationKind.Piorun, "wpis-o-herbacie", questKey = "q1"),
                ),
            ),
        )
    }

    @Test
    fun theStatusLines() = capture("status") {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                for (line in listOf(
                    StatusLine(NoteCode.Working, QuestTask.GivePiorunyToComments, nextIn = 42.seconds),
                    StatusLine(NoteCode.QuietHours, until = at),
                    StatusLine(NoteCode.NeedsOthers),
                    StatusLine(stop = StopReason.NoProgress),
                )) QuestAutomationStatusLineContent(line, onOpen = {}, zone = ZoneOffset.UTC)
            }
        }
    }

    @Test
    fun theEliteRow() = capture("row") {
        Surface { Column { QuestAutomationEliteRowContent(on = false, onOpen = {}); QuestAutomationEliteRowContent(on = true, onOpen = {}) } }
    }
}
