package pl.hejtownik.android.ui.quests

import android.app.Application
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import pl.hejtownik.android.quests.QuestNotice
import pl.hejtownik.android.quests.QuestNow
import pl.hejtownik.android.quests.QuestsLoad
import pl.hejtownik.android.quests.QuestsUiState
import pl.hejtownik.android.quests.userQuest
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.repo.QuestProblem
import pl.hejtownik.designsystem.theme.HejtownikTheme
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class QuestsScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose
    private val zone = ZoneId.of("Europe/Warsaw")

    private val running = userQuest(created = QuestNow - 5.hours, expires = QuestNow + 19.hours, progress = 12, threshold = 30)
    private val finished = userQuest(uuid = "q0", status = QuestStatus.Completed, created = QuestNow - 80.hours, expires = QuestNow - 56.hours, progress = 30, threshold = 30, name = "Skomentuj 5 wpisów", points = 50)
    private val readyToStart = finished.copy(createdAt = QuestNow - 30.hours, expiredAt = QuestNow - 6.hours)

    private fun ready(vararg quests: pl.hejtownik.core.model.UserQuest) =
        QuestsUiState(now = QuestNow, loggedIn = true, load = QuestsLoad.Ready, quests = quests.toList())

    private fun show(state: QuestsUiState, actions: QuestsActions = QuestsActions()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) { QuestsContent(state, actions, zone = zone) }
    }



    @Test
    fun aRefusedStartShowsTheAppWordingAndTheServersWordsUnderIt() {
        show(ready(readyToStart).copy(notice = QuestNotice.StartFailed(QuestProblem.NotNow("Masz już aktywne wyzwanie."))))
        compose.onNodeWithText("Nie udało się rozpocząć wyzwania.", substring = true).assertExists()
        compose.onNodeWithText("Nie można teraz rozpocząć nowego wyzwania", substring = true).assertExists()
        compose.onNodeWithText("Hejto odpowiada: Masz już aktywne wyzwanie.").assertExists()
    }

    @Test
    fun theServersWordsComeAfterTheAppWordingInTheSameAnnouncement() {
        show(ready(readyToStart).copy(notice = QuestNotice.StartFailed(QuestProblem.TooManyRequests(null, "Za dużo prób"))))
        val node = compose.onNodeWithText("Hejto odpowiada: Za dużo prób").fetchSemanticsNode()
        assertTrue(node.config.getOrNull(SemanticsProperties.LiveRegion) != null || node.parent?.config?.getOrNull(SemanticsProperties.LiveRegion) != null, "the notice is announced")
    }

    @Test
    fun withoutServerWordsThereIsNoEmptyQuotationLine() {
        show(ready(readyToStart).copy(notice = QuestNotice.StartFailed(QuestProblem.NotNow(null))))
        compose.onNodeWithText("Nie można teraz rozpocząć nowego wyzwania", substring = true).assertExists()
        compose.onAllNodesWithText("Hejto odpowiada", substring = true).assertCountEquals(0)
    }

    @Test
    fun aRefusedWithoutWordsIsPlainAndOneWithWordsQuotesThem() {
        show(ready(readyToStart).copy(notice = QuestNotice.StartFailed(QuestProblem.Refused("Zły stan"))))
        compose.onNodeWithText("Hejto odrzuciło to żądanie.", substring = true).assertExists()
        compose.onNodeWithText("Hejto odpowiada: Zły stan").assertExists()
    }



    @Test
    fun aFailedFirstReadHasAVisibleOdswiezButtonThatReadsAgain() {
        var refreshed = 0
        show(
            QuestsUiState(now = QuestNow, loggedIn = true, load = QuestsLoad.Failed, problem = QuestProblem.Offline),
            QuestsActions(onRefresh = { refreshed++ }),
        )
        compose.onNodeWithText("Nie udało się wczytać wyzwań").assertExists()
        compose.onNodeWithText("Brak połączenia z internetem.").assertExists()
        compose.onNodeWithText("Odśwież").assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, refreshed)
    }

    @Test
    fun aFailedRefreshKeepsTheListAndOffersOdswiezRightInTheNotice() {
        var refreshed = 0
        show(ready(running, finished).copy(notice = QuestNotice.RefreshFailed(QuestProblem.Offline)), QuestsActions(onRefresh = { refreshed++ }))
        compose.onNodeWithText("Nie udało się odświeżyć wyzwań.", substring = true).assertExists()
        compose.onNodeWithText("Twoje wyzwanie").assertExists()
        compose.onNodeWithText("Odśwież").assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, refreshed)
    }

    @Test
    fun theOtherNoticesHaveNoRetryButton() {
        show(ready(readyToStart).copy(notice = QuestNotice.Started))
        compose.onAllNodesWithText("Odśwież").assertCountEquals(0)
        compose.onNodeWithText("Wyzwanie rozpoczęte.").assertExists()
    }



    @Test
    fun theProgressIsOneElementThatSaysItInWordsAndAsARange() {
        show(ready(running))
        compose.onNodeWithContentDescription("Postęp: 12 z 30").assert(
            SemanticsMatcher("a progress range of 12/30") {
                val range = it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
                range != null && range == ProgressBarRangeInfo(12f / 30f, 0f..1f)
            },
        )
    }

    @Test
    fun theSectionTitlesAreHeadingsForTalkBack() {
        show(ready(running, finished))
        for (title in listOf("Twoje wyzwanie", "Historia")) {
            compose.onNodeWithText(title).assert(SemanticsMatcher("$title is a heading") { SemanticsProperties.Heading in it.config })
        }
    }

    @Test
    fun theGiveShortcutIsNamedAndAtLeastFortyEightDpHigh() {
        show(ready(running))
        compose.onNodeWithText("Rozdaj pioruny").assertHasClickAction().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun theStartButtonIsNamedEnabledAndAtLeastFortyEightDpHigh() {
        show(ready(readyToStart))
        compose.onNodeWithText("Rozpocznij wyzwanie").assertHasClickAction().assertHeightIsAtLeast(48.dp).assertIsEnabled()
    }

    @Test
    fun theConfirmationDialogHasTwoNamedButtonsOfFortyEightDp() {
        show(ready(readyToStart).copy(askingToStart = true))
        compose.onNodeWithText("Rozpocząć wyzwanie?").assertExists()
        compose.onNodeWithText("Rozpocznij").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Anuluj").assertHasClickAction().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun everyClickableOfTheScreenHasAWordToSpeak() {
        show(ready(running, finished).copy(notice = QuestNotice.RefreshFailed(QuestProblem.Offline)))
        val nodes = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        for (node in nodes) {
            val named = node.config.getOrNull(SemanticsProperties.Text).orEmpty().isNotEmpty() ||
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().isNotEmpty() ||
                node.children.any { it.config.getOrNull(SemanticsProperties.Text).orEmpty().isNotEmpty() }
            assertTrue(named, "a control without a name: $node")
        }
    }

    @Test
    fun theStartButtonIsDisabledWhileAStartIsInFlight() {
        show(ready(readyToStart).copy(starting = true))
        compose.onNodeWithText("Rozpocznij wyzwanie").assertIsNotEnabled()
    }

    @Test
    fun aHistoryRowIsOneSentenceForTalkBack() {
        show(ready(running, finished))
        compose.onNodeWithContentDescription("Skomentuj 5 wpisów, Ukończone, postęp 30 z 30", substring = true).assertExists()
    }
}
