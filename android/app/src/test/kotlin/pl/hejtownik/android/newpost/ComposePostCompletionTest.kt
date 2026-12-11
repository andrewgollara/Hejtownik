package pl.hejtownik.android.newpost

import android.app.Application
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.editor.CompletionController
import pl.hejtownik.android.editor.KnownPeople
import pl.hejtownik.android.editor.KnownPerson
import pl.hejtownik.android.feed.FakeTagRepository
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.ui.newpost.ComposePostContent
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ComposePostCompletionTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private class EmptySearch(private val rest: FakeUserRepository = FakeUserRepository()) : UserRepository by rest {
        override suspend fun search(query: String, page: Int, pageSize: Int): ApiResult<Page<UserProfile>> =
            ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1, total = 0, embedded = Embedded(emptyList())))
    }

    private val typed = mutableListOf<String>()

    private fun host(state: ComposePostUiState = ComposePostUiState()) {
        val known = KnownPeople().apply { note(KnownPerson("Alina", rank = "Tytan")) }
        val controller = CompletionController(CoroutineScope(Dispatchers.Unconfined), EmptySearch(), FakeTagRepository(), known)
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ComposePostContent(
                    state = state,
                    pickedImageLoader = null,
                    onKindChange = {},
                    onOpenCommunityPicker = {},
                    onForgetCommunity = {},
                    onTitleChange = {},
                    onLinkChange = {},
                    onTextChange = { typed += it },
                    onNsfwChange = {},
                    onPickImages = {},
                    onRemoveImage = {},
                    onPublish = {},
                    onClose = {},
                    onDiscard = {},
                    onKeepEditing = {},
                    completion = controller,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun aWordOpensTheListAndATapWritesTheMention() {
        host()
        compose.onNode(hasSetTextAction()).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Czesc @al")
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Alina, Tytan").performClick()
        compose.waitForIdle()
        assertEquals("Czesc @Alina ", typed.last())
        compose.onNodeWithContentDescription("Alina, Tytan").assertDoesNotExist()
    }

    @Test
    fun theServerTagChipsStayAndStillWork() {
        host(ComposePostUiState(text = "Dlugi wpis o kotach i psach", tagSuggestions = listOf("koty")))
        compose.onNodeWithText("#koty").performClick()
        compose.waitForIdle()
        assertEquals("Dlugi wpis o kotach i psach #koty ", typed.last())
    }

    @Test
    fun theListShowsOnlyWhileTheBodyIsTheFocusedField() {
        host(ComposePostUiState(kind = PostKind.Link))
        val fields = compose.onAllNodes(hasSetTextAction())
        val body = fields[2]
        body.performClick()
        body.performTextInput("Czesc @al")
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Alina, Tytan").assertExists()
        compose.onAllNodes(hasSetTextAction())[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Alina, Tytan").assertDoesNotExist()
        compose.onAllNodes(hasSetTextAction())[2].performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Alina, Tytan").assertExists()
    }
}
