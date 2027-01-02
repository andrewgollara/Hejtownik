package pl.hejtownik.android.newpost

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.editor.InMemoryDraftPersistence
import pl.hejtownik.android.editor.postDraftKey
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ComposePostDraftPersistenceTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeWriteRepository()
    private val store = InMemoryDraftPersistence()
    private val hydepark = CommunityPick("hydepark", "Hydepark", listOf("discussion", "link", "article"))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun viewModel(handle: SavedStateHandle = SavedStateHandle(), draft: String? = null): ComposePostViewModel {
        val session = loggedInSession(dispatcher)
        return ComposePostViewModel(
            posts = repo,
            sessionManager = session,
            interactions = InteractionHarness(dispatcher, repo, session).interactions,
            reader = object : PickedImageReader {
                override suspend fun read(uri: String): ImageReadResult = error("no pictures in this test")
            },
            savedState = handle,
            localSettings = InMemoryLocalSettings(LocalSettings(defaultCommunity = hydepark)),
            persist = store,
            draft = draft,
        )
    }

    @Test
    fun theDraftComesBackAfterTheAppWasClosed() = runTest(dispatcher) {
        viewModel().apply {
            onTextChange("**mocny** wpis\n\n- jeden\n- dwa")
            onTitleChange("Tytuł")
        }
        assertEquals("**mocny** wpis\n\n- jeden\n- dwa", store.load(postDraftKey("1")))
        val reopened = viewModel(SavedStateHandle(), draft = "1")
        assertEquals("**mocny** wpis\n\n- jeden\n- dwa", reopened.state.value.text)
        assertEquals("Tytuł", reopened.state.value.title)
    }

    @Test
    fun discardingForgetsTheDeviceCopyToo() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onTextChange("coś")
        viewModel.requestClose()
        viewModel.discard()
        advanceUntilIdle()
        assertNull(store.load(postDraftKey("1")))
    }

    @Test
    fun theLimitIsThePostLimitOfTheEditor() {
        assertEquals(10_000, ComposePostViewModel.MAX_LENGTH)
    }

    @Test
    fun theCaretAndThePreviewSurviveProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        viewModel(handle).apply {
            onTextChange("abcdef")
            onSelectionChange(1, 5)
            onPreviewingChange(true)
        }
        val restored = viewModel(handle)
        assertEquals(1 to 5, restored.savedSelection())
        assertEquals(true, restored.savedPreviewing())
    }
}
