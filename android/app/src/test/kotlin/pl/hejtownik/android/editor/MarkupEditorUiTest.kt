package pl.hejtownik.android.editor

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.input.key.Key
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class MarkupEditorUiTest {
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
                Column {
                    MarkupToolbar(editor)
                    BasicTextField(state = field, inputTransformation = editor.inputTransformation, modifier = Modifier.markupShortcuts(editor))
                    MarkupLinkDialog(editor)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tap(description: String) {
        compose.onNodeWithContentDescription(description).performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun everyActionHasAPolishName() {
        host("ala", TextRange(0, 3))
        for (name in listOf("Pogrubienie", "Kursywa", "Przekreślenie", "Spoiler", "Kod", "Cytat", "Lista punktowana", "Lista numerowana", "Blok kodu", "Link", "Cofnij", "Ponów")) {
            compose.onNodeWithContentDescription(name).assertExists()
        }
    }

    @Test
    fun theButtonsApplyTheirActionToTheSelection() {
        val cases = listOf(
            "Pogrubienie" to "**ala**",
            "Kursywa" to "*ala*",
            "Przekreślenie" to "~~ala~~",
            "Spoiler" to "||ala||",
            "Kod" to "`ala`",
            "Cytat" to "> ala",
            "Lista punktowana" to "- ala",
            "Lista numerowana" to "1. ala",
            "Blok kodu" to "```\nala\n```",
        )
        host("ala", TextRange(0, 3))
        for ((name, expected) in cases) {
            compose.runOnIdle { field.edit { replace(0, length, "ala"); selection = TextRange(0, 3) } }
            compose.waitForIdle()
            tap(name)
            assertEquals(expected, field.text.toString(), name)
        }
    }

    @Test
    fun aToggleReportsItsStateAndTurnsOff() {
        host("**ala**", TextRange(3, 3))
        compose.onNodeWithContentDescription("Pogrubienie").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "włączone"))
        compose.onNodeWithContentDescription("Kursywa").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "wyłączone"))
        tap("Pogrubienie")
        assertEquals("ala", field.text.toString())
    }

    @Test
    fun undoAndRedoRestoreTextAndSelection() {
        host("ala ma", TextRange(0, 3))
        compose.onNodeWithContentDescription("Cofnij").assertIsNotEnabled()
        tap("Pogrubienie")
        assertEquals("**ala** ma", field.text.toString())
        tap("Kursywa")
        assertEquals("***ala*** ma", field.text.toString())
        tap("Cofnij")
        assertEquals("**ala** ma", field.text.toString())
        assertEquals(TextRange(2, 5), field.selection)
        tap("Cofnij")
        assertEquals("ala ma", field.text.toString())
        assertEquals(TextRange(0, 3), field.selection)
        tap("Ponów")
        assertEquals("**ala** ma", field.text.toString())
    }

    @Test
    fun aSpoilerOverTwoLinesSaysSo() {
        host("a\nb", TextRange(0, 3))
        tap("Spoiler")
        assertEquals("||a||\n||b||", field.text.toString())
        compose.onNodeWithText("Spoiler działa w jednej linii: każda linia dostała własny.").assertIsDisplayed()
    }

    @Test
    fun aSpoilerThatIsTooLongIsNotWrittenAndSaysSo() {
        host("a".repeat(501), TextRange(0, 501))
        tap("Spoiler")
        assertEquals("a".repeat(501), field.text.toString())
        compose.onNodeWithText("Spoiler może mieć do 500 znaków.").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun hardwareShortcutsFormatAndUndo() {
        host("ala", TextRange(0, 3))
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).requestFocus()
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.B)
            keyUp(Key.CtrlLeft)
        }
        compose.waitForIdle()
        assertEquals("**ala**", field.text.toString())
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Z)
            keyUp(Key.CtrlLeft)
        }
        compose.waitForIdle()
        assertEquals("ala", field.text.toString())
    }

    @Test
    fun theLinkDialogIsAskedForAndRefusesWhatIsHostile() {
        host("zobacz tutaj", TextRange(7, 12))
        tap("Link")
        compose.runOnIdle {
            assertEquals("tutaj", editor.linkDialog!!.label)
            assertFalse(editor.confirmLink("javascript:alert(1)", "tutaj"))
            assertEquals("zobacz tutaj", field.text.toString())
            assertTrue(editor.confirmLink("example.com/a b", "tutaj"))
            assertEquals("zobacz [tutaj](https://example.com/a%20b)", field.text.toString())
            assertEquals(null, editor.linkDialog)
        }
    }

    @Test
    fun theLinkProblemsAreTold() {
        val problems = LinkProblems("e", "t", "s", "h", "u", "c")
        assertEquals("s", problems.of(pl.hejtownik.core.markup.LinkTarget.validate("javascript:alert(1)")))
        assertEquals("e", problems.of(pl.hejtownik.core.markup.LinkTarget.validate("")))
        assertEquals(null, problems.of(pl.hejtownik.core.markup.LinkTarget.validate("https://example.com")))
    }
}
