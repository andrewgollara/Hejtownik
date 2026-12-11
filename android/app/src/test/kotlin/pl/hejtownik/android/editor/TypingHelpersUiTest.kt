package pl.hejtownik.android.editor

import android.app.Application
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class TypingHelpersUiTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private lateinit var field: TextFieldState
    private lateinit var editor: MarkupEditorState

    private fun host(text: String, selection: TextRange) {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                field = remember { TextFieldState(text, selection) }
                editor = rememberMarkupEditor(field)
                BasicTextField(state = field, inputTransformation = editor.inputTransformation, modifier = Modifier.testTag("field"))
            }
        }
        compose.waitForIdle()
    }

    private fun type(text: String) {
        compose.onNodeWithTag("field").performTextInput(text)
        compose.waitForIdle()
    }

    private fun shown(): String = field.text.toString().let { it.substring(0, field.selection.start) + "¦" + it.substring(field.selection.start) }

    @Test
    fun enterAfterABulletStartsTheNextOne() {
        host("- ala", TextRange(5))
        type("\n")
        assertEquals("- ala\n- ¦", shown())
    }

    @Test
    fun enterAfterANumberCountsOn() {
        host("1. ala", TextRange(6))
        type("\n")
        assertEquals("1. ala\n2. ¦", shown())
    }

    @Test
    fun enterOnAnEmptyItemLeavesTheList() {
        host("- ala\n- ", TextRange(8))
        type("\n")
        assertEquals("- ala\n¦", shown())
    }

    @Test
    fun enterInAPlainLineJustBreaksIt() {
        host("ala", TextRange(3))
        type("\n")
        assertEquals("ala\n¦", shown())
    }

    @Test
    fun enterInTheMiddleOfAnItemSplitsIt() {
        host("- alama", TextRange(5))
        type("\n")
        assertEquals("- ala\n- ¦ma", shown())
    }

    @Test
    fun undoTakesBackTheContinuedItemInOneStep() {
        host("- ala", TextRange(5))
        type("\n")
        editor.undo()
        compose.waitForIdle()
        assertEquals("- ala", field.text.toString())
    }

    @Test
    fun aPastedAddressOverASelectionMakesALink() {
        host("zobacz ten wpis teraz", TextRange(7, 15))
        type("https://example.com/a")
        assertEquals("zobacz [ten wpis](https://example.com/a)¦ teraz", shown())
    }

    @Test
    fun aPastedAddressWithNothingSelectedStaysPlain() {
        host("zobacz ", TextRange(7))
        type("https://example.com/a")
        assertEquals("zobacz https://example.com/a¦", shown())
    }

    @Test
    fun otherTextOverASelectionReplacesItPlainly() {
        host("zobacz ten wpis teraz", TextRange(7, 15))
        type("tamten")
        assertEquals("zobacz tamten¦ teraz", shown())
    }

    @Test
    fun aHostileAddressOverASelectionIsNotMadeALink() {
        host("zobacz ten wpis", TextRange(7, 15))
        type("javascript:alert(1)")
        assertEquals("zobacz javascript:alert(1)¦", shown())
    }
}
