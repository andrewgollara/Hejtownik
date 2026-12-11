package pl.hejtownik.android.editor

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.comment.CommentComposerUiState
import pl.hejtownik.android.feed.FakeTagRepository
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.ui.detail.CommentBar
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class EmptySearch(private val rest: FakeUserRepository = FakeUserRepository()) : UserRepository by rest {
    override suspend fun search(query: String, page: Int, pageSize: Int): ApiResult<Page<UserProfile>> =
        ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1, total = 0, embedded = Embedded(emptyList())))
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class CompletionUiTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val known = KnownPeople().apply {
        note(KnownPerson("Alina", rank = "Tytan"))
        note(KnownPerson("Alan", rank = "Lider"))
    }
    private val drafts = mutableListOf<String>()

    private fun host() {
        val controller = CompletionController(CoroutineScope(Dispatchers.Unconfined), EmptySearch(), FakeTagRepository(), known)
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                CommentBar(
                    state = CommentComposerUiState(),
                    onDraftChange = { drafts += it },
                    onSend = {},
                    onClearReply = {},
                    onRequireLogin = {},
                    completion = controller,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun type(text: String) {
        compose.onNode(hasSetTextAction()).performClick()
        compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.waitForIdle()
    }

    @Test
    fun theListAppearsForAWordAndIsAnnouncedAsALiveRegion() {
        host()
        type("Hej @al")
        compose.onNodeWithContentDescription("Alina, Tytan").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("Alan, Lider").assertExists()
        val list = compose.onNode(hasContentDescription("Podpowiedzi użytkowników: 2")).fetchSemanticsNode()
        assertEquals(LiveRegionMode.Polite, list.config.getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test
    fun aRowIsAButtonThatSaysWhatItInserts() {
        host()
        type("@al")
        val row = compose.onNodeWithContentDescription("Alina, Tytan").fetchSemanticsNode()
        assertEquals("Wstaw @Alina", row.config.getOrNull(SemanticsActions.OnClick)?.label)
    }

    @Test
    fun aTapWritesTheMentionWithATrailingSpaceAndTheFieldKeepsTheFocus() {
        host()
        type("Hej @al")
        compose.onNodeWithContentDescription("Alina, Tytan").performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertTextEquals("Hej @Alina ").assertIsFocused()
        assertEquals("Hej @Alina ", drafts.last())
        compose.onNodeWithContentDescription("Alina, Tytan").assertDoesNotExist()
    }

    @Test
    fun nothingShowsInsideCodeOrForAnAddress() {
        host()
        type("`x @al")
        compose.onNodeWithContentDescription("Alina, Tytan").assertDoesNotExist()
    }

    @Test
    fun anAddressOnlyOpensNoList() {
        host()
        type("a@al")
        compose.onNodeWithContentDescription("Alina, Tytan").assertDoesNotExist()
    }

    @Test
    fun arrowsMoveTheHighlightAndEnterPicksIt() {
        host()
        type("@al")
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()
        assertEquals("@Alina ", drafts.last())
    }

    @Test
    fun tabPicksTheHighlightedRow() {
        host()
        type("@al")
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Tab) }
        compose.waitForIdle()
        assertEquals("@Alan ", drafts.last())
    }

    @Test
    fun aPlainEnterPicksNothingAndMakesANewLine() {
        host()
        type("@al")
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()
        assertEquals("@al\n", drafts.last(), "the text stays as typed, with the line break")
    }

    @Test
    fun anUpKeyWithNothingHighlightedPicksNothingAndIsLeftToTheField() {
        host()
        type("@al")
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertTextEquals("@al")
        assertTrue(drafts.none { it.contains("@Alina") || it.contains("@Alan") })
    }

    @Test
    fun escapeClosesTheList() {
        host()
        type("@al")
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Escape) }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Alina, Tytan").assertDoesNotExist()
    }
}
