package pl.hejtownik.android.a11y

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.rules.RuleChain
import pl.hejtownik.android.ComposeTestRules
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.screenshots.Drawer
import pl.hejtownik.android.screenshots.FeedCards
import pl.hejtownik.android.screenshots.Login
import pl.hejtownik.android.screenshots.PostScreen
import pl.hejtownik.android.screenshots.Settings
import pl.hejtownik.designsystem.component.HejtoBottomBar
import pl.hejtownik.designsystem.component.NavBarItem
import pl.hejtownik.designsystem.component.rememberBottomBarScroll
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h4000dp-xxhdpi")
class AccessibilityAuditTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val minTarget = 48.dp

    private fun show(fontScale: Float, content: @Composable () -> Unit) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                HejtownikTheme { Surface(Modifier.fillMaxSize(), content = content) }
            }
        }
        compose.waitForIdle()
    }

    private fun clickables(): List<SemanticsNode> =
        compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()

    private fun describe(node: SemanticsNode): String {
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
        val description = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
        val parent = node.parent?.config?.let { "parent[text=${it.getOrNull(SemanticsProperties.Text)?.joinToString { t -> t.text.take(30) }} role=${it.getOrNull(SemanticsProperties.Role)}]" }
        return "node ${node.id} text=$text description=$description size=${node.size} role=${node.config.getOrNull(SemanticsProperties.Role)} $parent"
    }

    private fun auditScreen(label: String, fontScale: Float, content: @Composable () -> Unit) {
        show(fontScale, content)
        val density = compose.density
        val minPx = with(density) { minTarget.toPx() }
        val rootWidth = compose.onRoot().fetchSemanticsNode().size.width
        val problems = mutableListOf<String>()
        var audited = 0
        for (node in clickables()) {

            if (node.parent?.config?.getOrNull(SemanticsProperties.Text) != null) continue

            val touch = node.touchBoundsInRoot

            if (touch.isEmpty) continue
            audited++
            if (touch.width < minPx - 1 || touch.height < minPx - 1) problems += "too small (touch ${touch.width} x ${touch.height} px, need $minPx): ${describe(node)}"
            val named = node.config.getOrNull(SemanticsProperties.Text).orEmpty().isNotEmpty() ||
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().isNotEmpty() ||

                node.config.getOrNull(SemanticsProperties.EditableText) != null
            if (!named) problems += "no spoken name: ${describe(node)}"
            val right = node.boundsInRoot.right
            if (right > rootWidth + 1) problems += "wider than the screen (right edge $right of $rootWidth): ${describe(node)}"
        }
        assertEquals(emptyList(), problems, "$label at font scale $fontScale")
        assertTrue(audited > 0, "$label at font scale $fontScale: no control was on screen, the audit would prove nothing")
    }



    @Test fun feedCardNormal() = auditScreen("feed card", 1f) { FeedCards() }
    @Test fun feedCardLargest() = auditScreen("feed card", 2f) { FeedCards() }
    @Test fun postScreenNormal() = auditScreen("post screen", 1f) { PostScreen() }
    @Test fun postScreenLargest() = auditScreen("post screen", 2f) { PostScreen() }
    @Test fun loginNormal() = auditScreen("login", 1f) { Login() }
    @Test fun loginLargest() = auditScreen("login", 2f) { Login() }
    @Test fun settingsNormal() = auditScreen("settings", 1f) { Settings() }
    @Test fun settingsLargest() = auditScreen("settings", 2f) { Settings() }
    @Test fun drawerNormal() = auditScreen("drawer", 1f) { Drawer() }
    @Test fun drawerLargest() = auditScreen("drawer", 2f) { Drawer() }




    private val questZone = java.time.ZoneId.of("Europe/Warsaw")
    private val questRunning = pl.hejtownik.android.quests.userQuest(
        created = pl.hejtownik.android.quests.QuestNow - 5.hours, expires = pl.hejtownik.android.quests.QuestNow + 19.hours, progress = 12, threshold = 30,
    )
    private val questDone = pl.hejtownik.android.quests.userQuest(
        uuid = "q0", status = pl.hejtownik.core.model.QuestStatus.Completed, created = pl.hejtownik.android.quests.QuestNow - 30.hours,
        expires = pl.hejtownik.android.quests.QuestNow - 6.hours, progress = 30, threshold = 30, name = "Skomentuj 5 wpisów", points = 50,
    )

    private fun questsState(vararg quests: pl.hejtownik.core.model.UserQuest, notice: pl.hejtownik.android.quests.QuestNotice? = null) =
        pl.hejtownik.android.quests.QuestsUiState(
            now = pl.hejtownik.android.quests.QuestNow, loggedIn = true, load = pl.hejtownik.android.quests.QuestsLoad.Ready, quests = quests.toList(), notice = notice,
        )

    @Composable
    private fun Quests(state: pl.hejtownik.android.quests.QuestsUiState) =
        pl.hejtownik.android.ui.quests.QuestsContent(state, pl.hejtownik.android.ui.quests.QuestsActions(), zone = questZone)

    @Test fun questsRunningNormal() = auditScreen("quests running", 1f) { Quests(questsState(questRunning, questDone)) }
    @Test fun questsRunningLargest() = auditScreen("quests running", 2f) { Quests(questsState(questRunning, questDone)) }
    @Test fun questsOfferNormal() = auditScreen("quests offer", 1f) { Quests(questsState(questDone)) }
    @Test fun questsOfferLargest() = auditScreen("quests offer", 2f) { Quests(questsState(questDone)) }
    @Test fun questsFailedNormal() = auditScreen("quests failed", 1f) {
        Quests(pl.hejtownik.android.quests.QuestsUiState(now = pl.hejtownik.android.quests.QuestNow, loggedIn = true, load = pl.hejtownik.android.quests.QuestsLoad.Failed, problem = pl.hejtownik.core.repo.QuestProblem.Offline))
    }
    @Test fun questsFailedLargest() = auditScreen("quests failed", 2f) {
        Quests(pl.hejtownik.android.quests.QuestsUiState(now = pl.hejtownik.android.quests.QuestNow, loggedIn = true, load = pl.hejtownik.android.quests.QuestsLoad.Failed, problem = pl.hejtownik.core.repo.QuestProblem.Offline))
    }
    @Test fun questsRefreshFailedNormal() = auditScreen("quests refresh failed", 1f) {
        Quests(questsState(questRunning, notice = pl.hejtownik.android.quests.QuestNotice.RefreshFailed(pl.hejtownik.core.repo.QuestProblem.NotAllowed("Brak dostępu"))))
    }
    @Test fun questsRefreshFailedLargest() = auditScreen("quests refresh failed", 2f) {
        Quests(questsState(questRunning, notice = pl.hejtownik.android.quests.QuestNotice.RefreshFailed(pl.hejtownik.core.repo.QuestProblem.NotAllowed("Brak dostępu"))))
    }
    @Test fun giveHeaderNormal() = auditScreen("give header", 1f) {
        pl.hejtownik.android.ui.quests.GivePiorunyHeader(pl.hejtownik.android.quests.GivePiorunyUiState(loggedIn = true, quest = questRunning), onMode = {})
    }
    @Test fun giveHeaderLargest() = auditScreen("give header", 2f) {
        pl.hejtownik.android.ui.quests.GivePiorunyHeader(pl.hejtownik.android.quests.GivePiorunyUiState(loggedIn = true, quest = questRunning), onMode = {})
    }

    @Composable
    private fun BottomBar(fontScale: Float = 1f) {
        val (state, _) = rememberBottomBarScroll()
        Box(Modifier.fillMaxSize()) {
            HejtoBottomBar(
                items = listOf(
                    NavBarItem(HejtoIcons.Home, "Główna"),
                    NavBarItem(HejtoIcons.Notifications, "Powiadomienia", badgeCount = 120, badgeDescription = "ponad 99 nieprzeczytanych"),
                    NavBarItem(HejtoIcons.Person, "Profil"),
                ),
                selectedIndex = 1,
                onSelect = {},
                onSearch = {},
                onCompose = {},
                searchDescription = "Szukaj",
                composeDescription = "Napisz wpis",
                state = state,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    @Test fun bottomBarNormal() = auditScreen("bottom bar", 1f) { BottomBar() }
    @Test fun bottomBarLargest() = auditScreen("bottom bar", 2f) { BottomBar() }

    @Test
    fun theBottomBarTabsAreSelectableTabsAndExactlyOneIsSelected() {
        show(1f) { BottomBar() }
        val tabs = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Główna") or
            androidx.compose.ui.test.hasContentDescription("Powiadomienia", substring = true) or
            androidx.compose.ui.test.hasContentDescription("Profil"))
        val nodes = tabs.fetchSemanticsNodes()
        assertEquals(3, nodes.size, "three tabs")
        for (node in nodes) {
            assertEquals(Role.Tab, node.config.getOrNull(SemanticsProperties.Role), "tab role: ${describe(node)}")
            assertTrue(SemanticsProperties.Selected in node.config, "a tab reports whether it is selected: ${describe(node)}")
        }
        assertEquals(1, nodes.count { it.config.getOrNull(SemanticsProperties.Selected) == true }, "exactly one selected tab")

        assertTrue(SemanticsActions.OnClick in nodes.first().config)
    }
}
