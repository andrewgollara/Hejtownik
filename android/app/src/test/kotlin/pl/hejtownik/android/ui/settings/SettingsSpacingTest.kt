package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.EliteSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.MessagingPanel
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.component.HejtoSettingsChevron
import pl.hejtownik.designsystem.component.HejtoSettingsControlRow
import pl.hejtownik.designsystem.component.HejtoSettingsGroupSurface
import pl.hejtownik.designsystem.component.HejtoSettingsHeader
import pl.hejtownik.designsystem.component.HejtoSettingsNote
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.component.HejtoSettingsSubheading
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.component.InfoNoteCardTag
import pl.hejtownik.designsystem.component.SettingsControlRowTag
import pl.hejtownik.designsystem.component.SettingsCaptionTag
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSettingsMetrics
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsSpacingTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private var density = Density(1f)
    private var rowMin = 0.dp

    private fun show(fontScale: Float = 1f, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            val phone = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(phone.density, fontScale)) {
                HejtownikTheme(dynamicColor = false) {
                    density = LocalDensity.current
                    rowMin = HejtoSettingsMetrics.rowMinHeight
                    content()
                }
            }
        }
    }

    private fun px(dp: androidx.compose.ui.unit.Dp): Float = dp.value * density.density

    private fun heightOf(tag: String): Float = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height

    private fun topOf(tag: String): Float = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top

    private fun bottomOf(tag: String): Float = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.bottom

    private fun assertPx(expected: Float, actual: Float, what: String) =
        assertTrue(abs(expected - actual) <= 1.5f, "$what: expected ${expected}px (${expected / density.density}dp), was ${actual}px (${actual / density.density}dp)")

    private val note = "Notatka, której osoba nie odgadnie."

    @androidx.compose.runtime.Composable
    private fun RowsOfEveryKind() {
        HejtoSettingsRow(title = "Zwykły wiersz", modifier = Modifier.testTag("plain"))
        HejtoSwitchRow(label = "Przełącznik", checked = true, onCheckedChange = {}, modifier = Modifier.testTag("switch"), icon = HejtoIcons.Star)
        HejtoSettingsRow(title = "Wiersz z wartością", value = "Ciemny", onClick = {}, modifier = Modifier.testTag("value"), icon = HejtoIcons.Home)
        HejtoSettingsRow(title = "Wiersz do otwarcia", onClick = {}, trailing = { HejtoSettingsChevron() }, modifier = Modifier.testTag("chevron"), icon = HejtoIcons.Person)
        HejtoSwitchRow(label = "Przełącznik z notatką", checked = false, onCheckedChange = {}, infoNote = note, modifier = Modifier.testTag("switch-note"), icon = HejtoIcons.Lock)
        HejtoSettingsRow(title = "Wiersz z notatką", onClick = {}, infoNote = note, modifier = Modifier.testTag("row-note"), icon = HejtoIcons.Info)
        HejtoSettingsRow(
            title = "Wszystko naraz", value = "Tak", onClick = {}, infoNote = note, trailing = { HejtoSettingsChevron() },
            modifier = Modifier.testTag("everything"),
        )
    }

    private val kinds = listOf("plain", "switch", "value", "chevron", "switch-note", "row-note", "everything")

    @Test
    fun rowsOfDifferentKindsAreTheSameHeightWithOrWithoutAnInfoIcon() {
        show { Column(Modifier.fillMaxWidth()) { RowsOfEveryKind() } }
        for (kind in kinds) assertPx(px(rowMin), heightOf(kind), "the row '$kind'")
        assertEquals(48.dp, rowMin, "a row is a 48 dp touch target")
    }

    @Test
    fun rowsTouchEachOtherSoTheOnlyRoomBetweenTwoTextsIsTheRowsOwn() {
        show { Column(Modifier.fillMaxWidth()) { RowsOfEveryKind() } }
        for ((upper, lower) in kinds.zipWithNext()) assertPx(bottomOf(upper) + px(HejtoSettingsMetrics.rowGap), topOf(lower), "the gap between '$upper' and '$lower'")
    }

    @Test
    fun theGroupSurfaceAddsOnlyItsOwnPaddingAroundTheRows() {
        show { HejtoSettingsGroupSurface(Modifier.testTag("surface")) { RowsOfEveryKind() } }
        val expected = kinds.size * px(rowMin) + 2 * px(HejtoSettingsMetrics.groupPaddingVertical)
        assertPx(expected, heightOf("surface"), "the container of ${kinds.size} rows")
        assertPx(topOf("surface") + px(HejtoSettingsMetrics.groupPaddingVertical), topOf("plain"), "the first row's distance from the container's top")
        assertPx(bottomOf("everything") + px(HejtoSettingsMetrics.groupPaddingVertical), bottomOf("surface"), "the last row's distance from the container's bottom")
    }

    @Test
    fun aCaptionAddsExactlyItsOwnLineToARowAndNothingElse() {
        show {
            Column(Modifier.fillMaxWidth()) {
                HejtoSettingsRow(title = "Z podpisem", supportingText = "Pierwsza linia", onClick = {}, modifier = Modifier.testTag("captioned"))
                HejtoSwitchRow(label = "Przełącznik z podpisem", supportingText = "Druga linia", checked = true, onCheckedChange = {}, modifier = Modifier.testTag("captioned-switch"))
            }
        }
        val title = compose.onNodeWithText("Z podpisem", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
        val caption = compose.onNode(hasTestTag(SettingsCaptionTag).and(androidx.compose.ui.test.hasText("Pierwsza linia")), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height
        val expected = maxOf(px(rowMin), title + caption + 2 * px(HejtoSettingsMetrics.rowTextPadding))
        assertPx(expected, heightOf("captioned"), "a row with a caption")
        assertPx(expected, heightOf("captioned-switch"), "a switch row with a caption")
    }

    @Test
    fun theHeadingOfAGroupAndThePlainRowsAreTheSameHeight() {
        show {
            Column(Modifier.fillMaxWidth()) {
                HejtoSettingsHeader("Grupa", Modifier.testTag("header"))
                HejtoSettingsHeader("Grupa z notatką", Modifier.testTag("header-note"), infoNote = note)
                HejtoSettingsHeader(
                    "Grupa do zwinięcia", Modifier.testTag("header-fold"), infoNote = note,
                    fold = pl.hejtownik.designsystem.component.HejtoSettingsFold(open = true, label = "Zwiń", onToggle = {}),
                )
            }
        }
        for (tag in listOf("header", "header-note", "header-fold")) assertPx(px(rowMin), heightOf(tag), "the heading '$tag'")
    }

    @Test
    fun aSubheadingAndANoteTakeOnlyTheirTextAndTheirOwnPadding() {
        show {
            Column(Modifier.fillMaxWidth()) {
                HejtoSettingsSubheading("Podtytuł", Modifier.testTag("sub"))
                HejtoSettingsNote("Jedna linia wyjaśnienia.", Modifier.testTag("note"))
            }
        }
        val subText = compose.onNodeWithText("Podtytuł", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
        assertPx(subText + px(HejtoSettingsMetrics.subheadingTop) + px(HejtoSettingsMetrics.subheadingBottom), heightOf("sub"), "a sub-heading")
        val noteText = textHeightOf("Jedna linia wyjaśnienia.")
        assertPx(noteText + 2 * px(HejtoSettingsMetrics.noteVerticalPadding), heightOf("note"), "a note")
    }

    private fun textHeightOf(text: String): Float {
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        checkNotNull(node.config[SemanticsActions.GetTextLayoutResult].action) { "no layout for $text" }(results)
        return results.single().size.height.toFloat()
    }

    private val themeLabels = listOf("Jak w telefonie", "Jasny", "Ciemny")

    @Test
    fun aSegmentedControlIsFortyDpTallAndTheControlRowAddsOnlyItsTitleAndTwoPaddings() {
        show {
            Column(Modifier.fillMaxWidth()) {
                HejtoSettingsControlRow(title = "Motyw", modifier = Modifier.testTag("control-row")) {
                    HejtoSegmentedControl(themeLabels, selectedIndex = 1, onSelect = {}, modifier = Modifier.testTag("segmented"))
                }
            }
        }
        assertPx(px(HejtoSettingsMetrics.segmentedHeight), heightOf("segmented"), "the segmented control")
        assertEquals(40.dp, HejtoSettingsMetrics.segmentedHeight)
        val title = compose.onNodeWithText("Motyw", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
        val expected = title + px(HejtoSettingsMetrics.controlGap) + px(HejtoSettingsMetrics.segmentedHeight) + 2 * px(HejtoSettingsMetrics.controlRowPadding)
        assertPx(expected, heightOf("control-row"), "a control row without a note or a caption")
        assertTrue(heightOf("control-row") < 2 * px(rowMin), "a control row is under two plain rows")
    }

    @Test
    fun aControlRowWithANoteIsExactlyAsTallAsTheSameRowWithout() {
        show {
            Column(Modifier.fillMaxWidth()) {
                HejtoSettingsControlRow(title = "Motyw", modifier = Modifier.testTag("without")) {
                    HejtoSegmentedControl(themeLabels, selectedIndex = 1, onSelect = {})
                }
                HejtoSettingsControlRow(title = "Motyw", infoNote = note, modifier = Modifier.testTag("with")) {
                    HejtoSegmentedControl(themeLabels, selectedIndex = 1, onSelect = {})
                }
            }
        }
        assertPx(heightOf("without"), heightOf("with"), "a control row with an info icon")
    }

    @Test
    fun theControlSitsCloserToItsOwnTitleThanToTheTitleOfTheNextRow() {
        show {
            Column(Modifier.fillMaxWidth()) {
                HejtoSettingsControlRow(title = "Motyw", icon = HejtoIcons.Home) {
                    HejtoSegmentedControl(themeLabels, selectedIndex = 1, onSelect = {}, modifier = Modifier.testTag("segmented"))
                }
                HejtoSettingsRow(title = "Następny wiersz", icon = HejtoIcons.Star)
            }
        }
        val titleBottom = compose.onNodeWithText("Motyw", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.bottom
        val nextTitleTop = compose.onNodeWithText("Następny wiersz", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        val above = topOf("segmented") - titleBottom
        val below = nextTitleTop - bottomOf("segmented")
        assertTrue(above < below, "the pill is ${above / density.density} dp under its title and ${below / density.density} dp above the next title")
    }

    @Test
    fun theInfoIconAndEverySegmentKeepAFortyEightDpHitAreaWhileTheyAreDrawnSmaller() {
        show {
            Column(Modifier.fillMaxWidth()) {
                HejtoSettingsRow(title = "Wiersz", infoNote = note)
                HejtoSettingsControlRow(title = "Motyw") { HejtoSegmentedControl(themeLabels, selectedIndex = 1, onSelect = {}) }
            }
        }
        val icon = compose.onNode(hasContentDescription("Informacje: Wiersz"), useUnmergedTree = true).fetchSemanticsNode()
        assertPx(px(HejtoSettingsMetrics.infoIcon), icon.size.height.toFloat(), "the laid-out info icon")
        assertTrue(icon.touchBoundsInRoot.height >= px(48.dp) - 1.5f, "the info icon's hit area is ${icon.touchBoundsInRoot.height / density.density} dp tall")
        assertTrue(icon.touchBoundsInRoot.width >= px(48.dp) - 1.5f, "the info icon's hit area is ${icon.touchBoundsInRoot.width / density.density} dp wide")
        val segments = compose.onAllNodes(isSelectable(), useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(themeLabels.size, segments.size)
        for (segment in segments) {
            assertPx(px(HejtoSettingsMetrics.segmentedHeight), segment.size.height.toFloat(), "a drawn segment")
            assertTrue(segment.touchBoundsInRoot.height >= px(48.dp) - 1.5f, "a segment's hit area is ${segment.touchBoundsInRoot.height / density.density} dp tall")
        }
    }

    @Test
    fun aTapJustOutsideTheDrawnInfoIconStillOpensItsNote() {
        show { HejtoSettingsRow(title = "Wiersz", infoNote = note) }
        compose.onNode(hasContentDescription("Informacje: Wiersz"), useUnmergedTree = true).performTouchInput {
            click(Offset(center.x, center.y + px(HejtoSettingsMetrics.infoIcon) / 2 + px(8.dp)))
        }
        compose.onNodeWithTag(InfoNoteCardTag, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aTapJustOutsideTheDrawnSegmentStillSelectsIt() {
        var chosen = -1
        show { Column(Modifier.fillMaxWidth()) { HejtoSegmentedControl(themeLabels, selectedIndex = 0, onSelect = { chosen = it }, modifier = Modifier.testTag("segmented")) } }
        compose.onNode(isSelectable() and hasText("Ciemny")).performClick()
        assertEquals(2, chosen, "a click on the third segment")
        chosen = -1
        compose.onNode(isSelectable() and hasText("Jasny")).performTouchInput { click(Offset(center.x, height.toFloat() + px(3.dp))) }
        assertEquals(1, chosen, "a tap 3 dp under the drawn segment")
    }

    private fun labelResults(): List<TextLayoutResult> = themeLabels.map { label ->
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
        checkNotNull(node.config[SemanticsActions.GetTextLayoutResult].action) { "no layout for $label" }(results)
        results.single()
    }

    private fun assertNoLabelIsCut(scale: Float) {
        show(fontScale = scale) {
            Column(Modifier.fillMaxWidth()) {
                HejtoSegmentedControl(themeLabels, selectedIndex = 0, onSelect = {}, modifier = Modifier.testTag("segmented"))
            }
        }
        for ((i, result) in labelResults().withIndex()) {
            assertTrue((0 until result.lineCount).none { result.isLineEllipsized(it) }, "'${themeLabels[i]}' is cut at font scale $scale")
            assertTrue(result.lineCount <= 2, "'${themeLabels[i]}' takes ${result.lineCount} lines at font scale $scale")
        }
    }

    @Test
    fun noLabelOfASegmentedControlIsCutAtANormalFont() = assertNoLabelIsCut(1f)

    @Test
    fun noLabelOfASegmentedControlIsCutAtALargeFont() = assertNoLabelIsCut(1.3f)

    @Test
    fun noLabelOfASegmentedControlIsCutAtDoubleFont() = assertNoLabelIsCut(2f)

    private val longWord = listOf("Niesamowicie", "Jasny", "Ciemny")

    @Test
    fun whenAWordDoesNotFitItsSegmentTheOptionsAreStackedAndEachIsAtLeastATouchTarget() {
        show(fontScale = 2f) {
            HejtoSegmentedControl(longWord, selectedIndex = 0, onSelect = {}, modifier = Modifier.testTag("segmented"))
        }
        val heights = longWord.map { compose.onNodeWithText(it, useUnmergedTree = false).fetchSemanticsNode().boundsInRoot.height }
        assertTrue(heights.all { it >= px(rowMin) - 1.5f }, "every stacked option is a 48 dp target: $heights")
        val boxes = longWord.map { compose.onNodeWithText(it, useUnmergedTree = false).fetchSemanticsNode().boundsInRoot }
        assertTrue(boxes.zipWithNext().all { (a, b) -> a.top < b.top }, "the options are one under the other: $boxes")
    }

    @Test
    fun aWordThatFitsKeepsTheOptionsInOneRowEvenAtDoubleFont() {
        show(fontScale = 2f) { HejtoSegmentedControl(themeLabels, selectedIndex = 0, onSelect = {}, modifier = Modifier.testTag("segmented")) }
        val lefts = themeLabels.map { compose.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left }
        assertTrue(lefts.zipWithNext().all { (a, b) -> a < b }, "the options are side by side: $lefts")
    }

    @Test
    fun atANormalFontTheOptionsShareOneRow() {
        show { HejtoSegmentedControl(themeLabels, selectedIndex = 0, onSelect = {}, modifier = Modifier.testTag("segmented")) }
        val tops = themeLabels.map { compose.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top }
        assertTrue(tops.distinct().size <= 2, "the options are side by side: $tops")
    }

    private val member = SettingsUiState(
        local = LocalSettings(elite = EliteSettings(unlocked = true), hejtoTinder = true),
        accountName = "kasia",
        account = AccountPanel.Ready(AccountSettings()),
        passwordStored = true,
        messaging = MessagingPanel(bubblesAvailable = true),
    )

    private fun showScreen(fontScale: Float = 1f) {
        val groups = settingsGroups(SettingsGroupScope(member, AppVersion(name = "0.1.0", code = 1), SettingsActions()))
        show(fontScale) {
            KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (group in groups) HejtoSettingsGroupSurface(content = group.content)
                }
            }
        }
    }

    private fun SemanticsNode.descendants(): List<SemanticsNode> = children + children.flatMap { it.descendants() }

    @Test
    fun everySwitchOfTheWholeSettingsScreenIsOneRowHighUnlessItHasACaption() {
        showScreen()
        val switches = compose.onAllNodes(isToggleable(), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.config.contains(SemanticsProperties.Role) && it.descendants().any { child -> child.config.contains(SemanticsProperties.Text) } }
        assertTrue(switches.size > 20, "the switches were not found: ${switches.size}")
        var measured = 0
        for (node in switches) {
            val captioned = node.descendants().any { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag] == SettingsCaptionTag }
            if (!captioned) {
                measured++
                val texts = node.descendants().filter { it.config.contains(SemanticsProperties.Text) }.map { it.config[SemanticsProperties.Text].joinToString { t -> t.text } }

                val titleLines = node.descendants().firstNotNullOf { child ->
                    val read = child.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action
                    if (child.config.contains(SemanticsProperties.Text) && read != null) mutableListOf<TextLayoutResult>().also { read(it) }.single() else null
                }
                val expected = maxOf(px(rowMin), titleLines.size.height + 2 * px(HejtoSettingsMetrics.rowTextPadding))
                assertPx(expected, node.size.height.toFloat(), "a switch row without a caption ($texts)")
            }
        }
        assertTrue(measured > 15, "too few switch rows were measured: $measured")
    }

    @Test
    fun theTitleLineOfEveryRealControlRowIsOneTextLineWhateverItHoldsAndTheRowAddsOnlyTheControlAndItsGap() {
        showScreen()
        val rows = compose.onAllNodes(hasTestTag(SettingsControlRowTag), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(rows.size >= 8, "the control rows were not found: ${rows.size}")
        val lineHeights = mutableListOf<Float>()
        var withInfo = 0
        var withoutInfo = 0
        for (row in rows) {
            val frame = row.children.first()
            val texts = frame.descendants().filter { it.config.contains(SemanticsProperties.Text) && it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }
            val title = texts.first().let { node -> mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single() }
            val captioned = frame.descendants().any { it.config.getOrNull(SemanticsProperties.TestTag) == SettingsCaptionTag }
            val hasInfo = frame.descendants().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d.startsWith("Informacje: ") } == true }
            if (hasInfo) withInfo++ else withoutInfo++
            if (!captioned && title.lineCount == 1) {
                lineHeights += frame.size.height.toFloat()
                assertPx(title.size.height.toFloat(), frame.size.height.toFloat(), "the title line of '${title.layoutInput.text.text}' (info icon: $hasInfo)")
            }
            val segments = row.descendants().filter { it.config.contains(SemanticsProperties.Selected) }
            if (segments.size in 2..3) {
                for (segment in segments) assertPx(px(HejtoSettingsMetrics.segmentedHeight), segment.size.height.toFloat(), "a segment of '${title.layoutInput.text.text}'")
                assertPx(frame.positionInRoot.y + frame.size.height + px(HejtoSettingsMetrics.controlGap), segments.minOf { it.positionInRoot.y }, "the segments' distance from the title line of '${title.layoutInput.text.text}'")
            }
        }
        assertTrue(withInfo > 0 && withoutInfo > 0, "the screen needs control rows with and without an info icon: $withInfo / $withoutInfo")
        assertTrue(lineHeights.size >= 5, "too few title lines were measured: ${lineHeights.size}")
        assertTrue(lineHeights.all { abs(it - lineHeights.first()) <= 1.5f }, "the title lines are not one height: ${lineHeights.map { it / density.density }}")
    }

    @Test
    fun atDoubleFontNoLineOfTheSettingsScreenEndsInTheMiddleOfAWord() {
        showScreen(fontScale = 2f)
        val broken = mutableListOf<String>()
        for (node in compose.onAllNodes(SemanticsMatcher("text") { it.config.contains(SemanticsProperties.Text) }, useUnmergedTree = true).fetchSemanticsNodes()) {
            val read = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: continue
            val result = mutableListOf<TextLayoutResult>().also { read(it) }.singleOrNull() ?: continue
            val text = result.layoutInput.text.text
            for (line in 0 until result.lineCount - 1) {
                val last = text[result.getLineEnd(line) - 1]
                if (!(last.isWhitespace() || last == '\u200B' || last == '-' || last == '/')) broken += "'$text' line ${line + 1}"
            }
        }
        assertTrue(broken.isEmpty(), "words are broken in the middle: $broken")
    }
}
