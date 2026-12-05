package pl.hejtownik.android.comment

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.editor.InMemoryDraftPersistence
import pl.hejtownik.android.editor.commentDraftKey
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.core.repo.EditableText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class CommentDraftPersistenceTest {
    private val dispatcher = StandardTestDispatcher()
    private val slug = "ala-ma-kota"
    private val repo = FakeWriteRepository()
    private val store = InMemoryDraftPersistence()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun viewModel(handle: SavedStateHandle = SavedStateHandle()): CommentComposerViewModel {
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        harness.store.seed(testPost(slug, commentsEnabled = true), since = harness.store.stamp())
        return CommentComposerViewModel(slug, repo, session, harness.interactions, handle, persist = store)
    }

    @Test
    fun aDraftComesBackAfterTheAppWasClosed() = runTest(dispatcher) {
        viewModel().onDraftChange("**zaczęty** komentarz")
        advanceUntilIdle()
        assertEquals("**zaczęty** komentarz", store.load(commentDraftKey(slug)))

        val reopened = viewModel(SavedStateHandle())
        assertEquals("**zaczęty** komentarz", reopened.state.value.draft)
    }

    @Test
    fun aSuccessfulSendForgetsTheDraftEverywhere() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.onDraftChange("gotowe")
        viewModel.onSelectionChange(1, 3)
        viewModel.send {}
        advanceUntilIdle()
        assertNull(store.load(commentDraftKey(slug)))
        assertEquals("", viewModel.state.value.draft)
        assertEquals(0 to 0, viewModel.savedSelection())
    }

    @Test
    fun anEditIsNeverWrittenToTheDevice() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.startEdit("c1", "stary tekst", null, emptyList(), {}, EditableText.of("stary tekst"))
        viewModel.onDraftChange("zmieniony tekst")
        assertNull(store.load(commentDraftKey(slug)))
    }

    @Test
    fun theCaretAndThePreviewSurviveProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = viewModel(handle)
        first.onDraftChange("abcdef")
        first.onSelectionChange(2, 4)
        first.onPreviewingChange(true)
        val restored = viewModel(handle)
        assertEquals(2 to 4, restored.savedSelection())
        assertEquals(true, restored.savedPreviewing())
        assertFalse(viewModel().savedPreviewing())
    }

    @Test
    fun theSelectionIsClampedToTheDraft() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        viewModel(handle).apply {
            onDraftChange("abc")
            onSelectionChange(2, 90)
        }
        assertEquals(2 to 3, viewModel(handle).savedSelection())
    }

    @Test
    fun whatIsSentHasNoInvisibleCharactersOrCarriageReturns() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.onDraftChange("  a\u200B\r\nb\uFEFF  ")
        viewModel.send {}
        advanceUntilIdle()
        assertEquals("a\nb", repo.commentCalls.single().content)
    }
}
