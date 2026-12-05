package pl.hejtownik.android.editor

import android.app.Application
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.comment.CommentComposerUiState
import pl.hejtownik.android.ui.detail.CommentBar
import pl.hejtownik.core.markup.MarkupLimits
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class CommentBarEditorTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val state = mutableStateOf(CommentComposerUiState(draft = "szkic"))
    private val previewChanges = mutableListOf<Boolean>()

    private fun host(initialPreviewing: Boolean) {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                CommentBar(
                    state = state.value,
                    onDraftChange = {},
                    onSend = {},
                    onClearReply = {},
                    onRequireLogin = {},
                    initialPreviewing = initialPreviewing,
                    onPreviewingChange = { previewChanges += it },
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun aReplyWhileThePreviewIsOpenLeavesThePreviewAndFocusesTheFieldWithoutCrashing() {
        host(initialPreviewing = true)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        state.value = state.value.copy(focusRequests = state.value.focusRequests + 1)
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertExists()
        assertEquals(listOf(false), previewChanges)
    }

    @Test
    fun aReplyWithTheFieldShownJustFocusesIt() {
        host(initialPreviewing = false)
        state.value = state.value.copy(focusRequests = state.value.focusRequests + 1)
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertExists()
        assertEquals(emptyList(), previewChanges)
    }

    @Test
    fun anEditStartedWhileThePreviewIsOpenLeavesThePreview() {
        host(initialPreviewing = true)
        state.value = state.value.copy(draft = "stary komentarz", draftLoads = 1, focusRequests = 1)
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertExists()
        assertEquals(listOf(false), previewChanges)
    }

    @Test
    fun undoNeverBringsBackTheTextBeforeAnEditStartedOrASendEmptiedTheField() {
        host(initialPreviewing = false)
        compose.onNode(hasSetTextAction()).performClick()
        state.value = state.value.copy(draft = "stary komentarz", draftLoads = 1)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Cofnij").assertIsNotEnabled()
        state.value = state.value.copy(draft = "", draftResets = 1)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Cofnij").assertIsNotEnabled()
    }
}

class MarkupEditorStateTest {
    @Test
    fun resetHistoryForgetsEveryStepAndTheNotice() {
        val field = TextFieldState("abc")
        val editor = MarkupEditorState(field)
        field.edit { append("d") }
        editor.onTextChanged()
        assertTrue(editor.canUndo)
        field.edit { replace(0, length, "zupełnie inny") }
        editor.resetHistory()
        assertFalse(editor.canUndo)
        assertFalse(editor.canRedo)
        assertNull(editor.undo())
        assertEquals("zupełnie inny", field.text.toString())
        editor.onTextChanged()
        assertFalse(editor.canUndo, "the load itself is not a step")
    }

    @Test
    fun aCleanTextNeedsNoChange() {
        assertNull(MarkupEditorState.cleanInput("zwykły tekst\nz linią", 3))
    }

    @Test
    fun aPasteIsCleanedAndTheCaretFollows() {
        val cleaned = MarkupEditorState.cleanInput("a​b\r\nc", 4)!!
        assertEquals("ab\nc", cleaned.text)
        assertEquals(3, cleaned.caret)
        assertFalse(cleaned.truncated)
    }

    @Test
    fun aPasteOverTheCapIsCutAndSaysSo() {
        val cleaned = MarkupEditorState.cleanInput("x".repeat(MarkupLimits.HARD_CAP + 500), MarkupLimits.HARD_CAP + 500)!!
        assertEquals(MarkupLimits.HARD_CAP, cleaned.text.length)
        assertEquals(MarkupLimits.HARD_CAP, cleaned.caret)
        assertTrue(cleaned.truncated)
    }

    @Test
    fun theOldestDraftsAreDroppedAboveTheCap() {
        val stamps = (1..55).associate { "k$it" to it.toLong() }
        assertEquals((1..5).map { "k$it" }, draftsToDrop(stamps, MAX_DRAFTS).sortedBy { it.removePrefix("k").toInt() })
        assertEquals(emptyList(), draftsToDrop(stamps.filterKeys { it.removePrefix("k").toInt() <= 50 }, MAX_DRAFTS))
    }
}
