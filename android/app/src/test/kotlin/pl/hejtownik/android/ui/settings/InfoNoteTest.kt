package pl.hejtownik.android.ui.settings

import android.app.Application
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import kotlin.test.assertTrue
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.isPopup
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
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
import pl.hejtownik.designsystem.component.HejtoInfoNote
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.component.InfoNoteCardTag
import pl.hejtownik.designsystem.component.InfoNoteScrimTag
import pl.hejtownik.designsystem.theme.HejtownikTheme

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class InfoNoteTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent {
        HejtownikTheme(dynamicColor = false) { content() }
    }

    private fun pressBackInPopup() {
        val popupView = (compose.onNode(isPopup()).fetchSemanticsNode().root as ViewRootForTest).view
        val layer = popupView.parent as View
        compose.runOnUiThread {
            layer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            layer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        compose.waitForIdle()
    }

    private val button get() = compose.onNodeWithContentDescription("Informacje: Dymki")

    @Test
    fun theButtonIsNamedAfterItsTitleAndIsAFortyEightDpButtonWithAClickLabelForTalkBack() {
        show { HejtoInfoNote(title = "Dymki", note = "Nowa rozmowa unosi się nad aplikacjami.") }

        button.assertHasClickAction().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        button.assert(SemanticsMatcher("click action is labelled") { it.config[SemanticsActions.OnClick].label == "Pokaż informacje" })
    }

    @Test
    fun theNoteIsNotThereUntilTheButtonIsTappedAndIsAnnouncedWhenItAppears() {
        show { HejtoInfoNote(title = "Dymki", note = "Nowa rozmowa unosi się nad aplikacjami.") }
        compose.onNodeWithText("Nowa rozmowa unosi się nad aplikacjami.").assertDoesNotExist()

        button.performClick()

        compose.onNodeWithText("Nowa rozmowa unosi się nad aplikacjami.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test
    fun aTapOutsideTheNoteClosesItAndItOpensAgain() {
        show { HejtoInfoNote(title = "Dymki", note = "Nowa rozmowa unosi się nad aplikacjami.") }
        button.performClick()
        compose.onNodeWithText("Nowa rozmowa unosi się nad aplikacjami.").assertExists()

        compose.onNodeWithTag(InfoNoteScrimTag).performClick()
        compose.onNodeWithText("Nowa rozmowa unosi się nad aplikacjami.").assertDoesNotExist()

        button.performClick()
        compose.onNodeWithText("Nowa rozmowa unosi się nad aplikacjami.").assertExists()
    }

    @Test
    fun backClosesTheNote() {
        show { HejtoInfoNote(title = "Dymki", note = "Nowa rozmowa unosi się nad aplikacjami.") }
        button.performClick()
        compose.onNodeWithText("Nowa rozmowa unosi się nad aplikacjami.").assertExists()

        pressBackInPopup()

        compose.onNodeWithText("Nowa rozmowa unosi się nad aplikacjami.").assertDoesNotExist()
    }

    @Test
    fun theInfoButtonOfASwitchRowOpensTheNoteAndDoesNotFlipTheSwitch() {
        var checked by mutableStateOf(false)
        show { HejtoSwitchRow(label = "Dymki", checked = checked, onCheckedChange = { checked = it }, infoNote = "Nowa rozmowa unosi się nad aplikacjami.") }

        button.performClick()
        compose.onNodeWithText("Nowa rozmowa unosi się nad aplikacjami.").assertExists()
        compose.onNodeWithTag(InfoNoteScrimTag).performClick()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Switch)).assertIsOff()

        compose.onNodeWithText("Dymki").performClick()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Switch)).assertIsOn()
    }

    @Test
    fun theInfoButtonOfAClickableRowDoesNotActivateTheRow() {
        var clicks = 0
        show { HejtoSettingsRow(title = "Dymki", onClick = { clicks++ }, infoNote = "Nowa rozmowa unosi się nad aplikacjami.") }

        button.performClick()
        compose.onNodeWithText("Nowa rozmowa unosi się nad aplikacjami.").assertExists()
        kotlin.test.assertEquals(0, clicks)
    }

    @Test
    fun aRowWithoutANoteHasNoInfoButton() {
        show { HejtoSettingsRow(title = "Dymki", onClick = {}) }
        button.assertDoesNotExist()
    }

    private val longNote = "Ta notatka jest długa, żeby sprawdzić, że karta nie wychodzi poza okno. ".repeat(7).trim()

    private fun assertCardInsideTheWindowAndReadableToTheEnd(fontScale: Float, anchorAlignment: Alignment) {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = anchorAlignment) { HejtoInfoNote(title = "Dymki", note = longNote) }
                }
            }
        }
        button.performClick()
        val card = compose.onNodeWithTag(InfoNoteCardTag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        val window = compose.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().boundsInWindow
        assertTrue(card.top >= window.top && card.bottom <= window.bottom, "the card $card is taller than the window $window")
        assertTrue(card.left >= window.left && card.right <= window.right, "the card $card leaves the window $window sideways")

        val text = compose.onNodeWithText(longNote)
        text.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        compose.waitForIdle()
        val range = text.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(range.value() >= range.maxValue() - 1f, "the last line cannot be reached: ${range.value()} of ${range.maxValue()}")
    }

    @Test
    fun aLongNoteFromTheMiddleOfTheScreenAtDoubleFontSizeStaysInTheWindowAndScrollsToItsEnd() =
        assertCardInsideTheWindowAndReadableToTheEnd(2f, Alignment.Center)

    @Test
    fun aLongNoteNearTheTopAndTheBottomEdgeStaysInTheWindow() {
        assertCardInsideTheWindowAndReadableToTheEnd(1f, Alignment.TopCenter)
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp-xhdpi")
    fun aLongNoteOnASmallScreenStaysInTheWindowAndScrollsToItsEnd() =
        assertCardInsideTheWindowAndReadableToTheEnd(2f, Alignment.Center)

    @Test
    @Config(qualifiers = "w320dp-h480dp-xhdpi")
    fun aLongNoteAtTheBottomOfASmallScreenOpensAboveTheIcon() =
        assertCardInsideTheWindowAndReadableToTheEnd(1.3f, Alignment.BottomCenter)
}
