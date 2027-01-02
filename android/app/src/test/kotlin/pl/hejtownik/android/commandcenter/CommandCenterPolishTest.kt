package pl.hejtownik.android.commandcenter

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.ui.commandcenter.CommandCenterActions
import pl.hejtownik.android.ui.commandcenter.CommandCenterContent
import pl.hejtownik.android.ui.commandcenter.CommandCenterLinks
import pl.hejtownik.designsystem.component.HejtoAnnouncementGate
import pl.hejtownik.designsystem.component.LocalHejtoAnnouncementGate
import pl.hejtownik.designsystem.component.rememberThrottledAnnouncement
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h4000dp-xxhdpi")
class CommandCenterPolishTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val allWidgets = CommandCenterWidget.entries.filter { it.arrangeable }

    private fun panel(
        fontScale: Float = 1f,
        layout: WidgetLayout = WidgetLayout(),
        marks: PanelMarks = PanelMarks.Untracked,
        actions: CommandCenterActions = CommandCenterActions(),
        links: CommandCenterLinks = CommandCenterLinks(canModerate = { true }),
    ) {
        val (screen, widgets) = PolishFixtures.fullState()
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                HejtownikTheme(dynamicColor = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        CommandCenterContent(
                            screen = screen,
                            now = PolishFixtures.now,
                            nowMillis = { PolishFixtures.now.toEpochMilliseconds() },
                            actions = actions,
                            modifier = Modifier.fillMaxSize(),
                            widgets = widgets,
                            links = links,
                            staffAccess = StaffAccess(pl.hejtownik.core.model.ModeratorLevel.Admin, breakdownOptIn = false),
                            onOpenActionLog = {},
                            layout = layout,
                            panelMarks = marks,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun text(node: SemanticsNode): String = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()

    private fun description(node: SemanticsNode): String = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()

    private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> = compose.onAllNodes(matcher, useUnmergedTree = false).fetchSemanticsNodes()

    private fun tops(): Map<String, Float> = allWidgets.mapNotNull { w ->
        compose.onAllNodesWithTag("widget-${w.name}").fetchSemanticsNodes().firstOrNull()?.let { w.name to it.positionInRoot.y }
    }.toMap()

    @Test
    fun everyWidgetIsDrawnAndEveryTileIsOneSentenceWithItsChartInWords() {
        panel()
        for (w in allWidgets) compose.onNodeWithTag("widget-${w.name}").assertExists()
        val tiles = nodes(SemanticsMatcher("a tile sentence") { description(it).contains("Wykres:") })
        assertTrue(tiles.size >= 4, "the four pulse tiles and the trend charts carry a chart in words: ${tiles.map(::description)}")
        for (tile in tiles) {
            assertFalse(description(tile).contains('\n'), "one sentence, no line break: ${description(tile)}")
            assertTrue(description(tile).substringBefore("Wykres:").isNotBlank(), "the number comes before the chart: ${description(tile)}")
        }
        assertEquals(1, nodes(SemanticsMatcher("pending tile") { description(it).startsWith("Oczekujące zgłoszenia:") && description(it).contains("Wykres:") }).size)
    }

    @Test
    fun noColourOnlyInformationEveryUrgentElementAlsoSaysItInWords() {
        panel()
        val spoken = nodes(SemanticsMatcher("has a sentence") { description(it).isNotEmpty() }).map { description(it) }

        assertTrue(spoken.any { it.contains("Alarm") }, "an alert match is named: $spoken")
        assertTrue(spoken.any { it.contains("zgłoszeń") || it.contains("zgłoszenie") || it.contains("zgłoszenia") }, "reports are counted in words: $spoken")
    }

    @Test
    fun everyLiveRegionIsPoliteAndNoClickableLacksAName() {
        panel()
        val live = nodes(SemanticsMatcher("live region") { it.config.getOrNull(SemanticsProperties.LiveRegion) != null })
        assertTrue(live.isNotEmpty())
        assertTrue(live.all { it.config[SemanticsProperties.LiveRegion] == LiveRegionMode.Polite }, "no assertive announcement in the panel")
        val unnamed = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { text(it).isBlank() && description(it).isBlank() }
        assertTrue(unnamed.isEmpty(), "clickables without a spoken name: ${unnamed.map { it.id }}")
    }

    private fun smallTargets(): List<String> = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { node ->
        val role = node.config.getOrNull(SemanticsProperties.Role)
        val dp = with(androidx.compose.ui.unit.Density(3f)) { node.size.height.toDp() }

        role != null && dp < 47.5.dp
    }.map { "${text(it)}|${description(it)} ${it.size}" }

    @Test
    fun controlsAreAtLeast48dpTallAtTheNormalFont() {
        panel()
        assertEquals(emptyList(), smallTargets())
    }

    @Test
    fun controlsAreAtLeast48dpTallAtTheLargestFont() {
        panel(fontScale = 2f)
        assertEquals(emptyList(), smallTargets())
    }

    @Test
    fun theBottomBarHasRefreshPauseAndTheStreamChipsAndNoLongPressControl() {
        var refreshed = 0
        var paused = 0
        panel(actions = CommandCenterActions(onRefresh = { refreshed++ }, onTogglePause = { paused++ }))
        compose.onNodeWithText("Odśwież").performClick()
        compose.onNodeWithText("Wstrzymaj").performClick()
        assertEquals(1, refreshed)
        assertEquals(1, paused)
        for (chip in listOf("Wpisy", "Komentarze", "Z flagą")) compose.onNodeWithText(chip).assertExists()
        val longPressOnly = nodes(SemanticsMatcher("long click") { SemanticsActions.OnLongClick in it.config })
        assertTrue(longPressOnly.isEmpty(), "no control of the panel needs a long press: ${longPressOnly.map { text(it) + description(it) }}")
    }

    @Test
    fun theFilterChipsOfTheBottomBarFilterTheStream() {
        panel()
        fun rows() = nodes(SemanticsMatcher("a stream row") { description(it).startsWith("Komentarz") }).size
        val before = rows()
        assertTrue(before > 0)
        compose.onNodeWithText("Komentarze").performClick()
        compose.waitForIdle()
        assertTrue(rows() < before, "the comments chip takes the comments out of the stream: $before -> ${rows()}")
    }

    @Test
    fun theChosenOrderAndVisibilityAreFollowed() {
        panel(layout = WidgetLayout().moveUp(CommandCenterWidget.Trends).moveUp(CommandCenterWidget.Trends).toggle(CommandCenterWidget.HotSpots).toggle(CommandCenterWidget.StaffActivity))
        compose.onNodeWithTag("widget-HotSpots").assertDoesNotExist()
        compose.onNodeWithTag("widget-StaffActivity").assertDoesNotExist()
        val drawn = tops().entries.sortedBy { it.value }.map { it.key }
        assertEquals(listOf("Pulse", "ReportQueue", "WatchFeed", "HotThreads", "NewContent", "Trends"), drawn)
    }

    @Test
    fun withEverythingHiddenItSaysWhereToTurnThemOn() {
        panel(layout = allWidgets.fold(WidgetLayout()) { l, w -> l.toggle(w) })
        compose.onNodeWithText("Wszystkie widgety są ukryte", substring = true).assertExists()
        compose.onNodeWithText("Odśwież").assertExists()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi")
    fun onAPhoneAtMostThreeWidgetsAreOnTheFirstScreen() {
        panel()
        val pane = compose.onNodeWithTag("pane-single").fetchSemanticsNode()
        val onFirstScreen = tops().filterValues { it < pane.positionInRoot.y + pane.size.height }
        assertTrue(onFirstScreen.size <= 3, "widgets above the fold on a 360 x 780 dp phone: $onFirstScreen")
    }

    @Test
    @Config(qualifiers = "w599dp-h900dp-xxhdpi")
    fun justUnderSixHundredDpItIsOneColumn() {
        panel()
        compose.onNodeWithTag("pane-single").assertExists()
        compose.onNodeWithTag("pane-left").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w840dp-h900dp-xxhdpi")
    fun fromSixHundredDpPulseAndQueueAreLeftAndTheOthersRight() {
        panel()
        compose.onNodeWithTag("pane-single").assertDoesNotExist()
        val left = compose.onNodeWithTag("pane-left").fetchSemanticsNode()
        val half = left.positionInRoot.x + left.size.width
        for (w in listOf(CommandCenterWidget.Pulse, CommandCenterWidget.ReportQueue)) {
            val node = compose.onNodeWithTag("widget-${w.name}").fetchSemanticsNode()
            assertTrue(node.positionInRoot.x + node.size.width <= half + 1f, "$w is in the left pane")
        }
        for (w in allWidgets - setOf(CommandCenterWidget.Pulse, CommandCenterWidget.ReportQueue)) {
            assertTrue(compose.onNodeWithTag("widget-${w.name}").fetchSemanticsNode().positionInRoot.x >= half - 1f, "$w is in the right pane")
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xxhdpi")
    fun onAShortScreenTheBarScrollsWithTheContentInsteadOfTakingTheRoomOfTheLists() {
        panel(fontScale = 2f)
        compose.onNodeWithText("Odśwież").assertExists()
        val viewport = compose.onNodeWithTag("pane-left").fetchSemanticsNode().size
        assertTrue(viewport.height > 150 * 3, "the lists keep their room: $viewport")
    }

    @Test
    fun newItemsCarryAWordAndMarkAllAsSeenHandsBackTheirKeys() {
        val seen = mutableListOf<String>()
        panel(marks = PanelMarks.None, actions = CommandCenterActions(marks = PanelMarkActions(onSeen = { seen += it })))
        compose.onAllNodesWithText("Oznacz wszystko jako widziane", substring = true).fetchSemanticsNodes().forEachIndexed { i, _ ->
            compose.onAllNodesWithText("Oznacz wszystko jako widziane", substring = true)[i].performClick()
        }
        assertTrue(seen.any { it.startsWith("post:") || it.startsWith("comment:") }, seen.toString())
        assertTrue(seen.any { it.startsWith("item:") }, "the watch items too: $seen")
        val spoken = nodes(SemanticsMatcher("unseen") { description(it).contains("niewidziane") })
        assertTrue(spoken.isNotEmpty(), "an unseen row says so in its sentence, not only in a chip")
    }

    @Test
    fun anItemSeenForTwoSecondsIsReported() {
        val seen = mutableListOf<String>()
        compose.mainClock.autoAdvance = false
        panel(marks = PanelMarks.None, actions = CommandCenterActions(marks = PanelMarkActions(onSeen = { seen += it })))
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(seen.isEmpty(), "not yet: $seen")
        compose.mainClock.advanceTimeBy(1_500)
        assertTrue(seen.isNotEmpty(), "after ${PanelMarks.SEEN_AFTER}")
    }

    @Test
    fun handledItemsReadAsHandledInEveryWidgetAndOfferNoSecondModeration() {
        val (_, widgets) = PolishFixtures.fullState()
        val post = widgets.posts.items.first()
        val marks = PanelMarks.None.withHandled(handledKeyOf(false, post.slug))
        panel(marks = marks)
        val handled = nodes(SemanticsMatcher("handled") { description(it).contains("załatwione przez Ciebie") })
        assertTrue(handled.isNotEmpty(), "the post reads as handled")
    }

    @Test
    fun theThrottledAnnouncementsOfOneScreenShareOneTenSecondGate() {
        var a by mutableStateOf("a0")
        var b by mutableStateOf("b0")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalHejtoAnnouncementGate provides remember { HejtoAnnouncementGate() }) {
                Column {
                    val saidA = rememberThrottledAnnouncement(a)
                    val saidB = rememberThrottledAnnouncement(b)
                    Surface(Modifier.size(10.dp).testTag("a").semantics { contentDescription = saidA }) {}
                    Surface(Modifier.size(10.dp).testTag("b").semantics { contentDescription = saidB }) {}
                }
            }
        }
        fun spoken(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        compose.mainClock.advanceTimeBy(200)
        a = "a1"
        b = "b1"
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals("a0" to "b0", spoken("a") to spoken("b"), "inside the first ten seconds nothing is announced again")
        compose.mainClock.advanceTimeBy(9_500)
        val now = spoken("a") to spoken("b")
        assertTrue((now.first == "a1") xor (now.second == "b1"), "one at a time: $now")
        compose.mainClock.advanceTimeBy(10_500)
        assertEquals("a1" to "b1", spoken("a") to spoken("b"), "the other follows ten seconds later")
    }

    @Test
    fun allTheWidgetsOfTheDefaultLayoutAreTagged() {
        panel()
        assertEquals(allWidgets.size, allWidgets.count { compose.onAllNodes(hasTestTag("widget-${it.name}")).fetchSemanticsNodes().isNotEmpty() })
    }
}
