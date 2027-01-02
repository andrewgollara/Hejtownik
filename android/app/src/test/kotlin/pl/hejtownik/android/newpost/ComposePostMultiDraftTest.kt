package pl.hejtownik.android.newpost

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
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
import pl.hejtownik.android.editor.MAX_POST_DRAFTS
import pl.hejtownik.android.editor.POST_DRAFT_KEY
import pl.hejtownik.android.editor.postDraftFlagsKey
import pl.hejtownik.android.editor.postDraftKey
import pl.hejtownik.android.editor.postDraftLinkKey
import pl.hejtownik.android.editor.postDraftTitleKey
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposePostMultiDraftTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeWriteRepository()
    private val store = InMemoryDraftPersistence()
    private val messages = SnackbarController()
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
            messages = messages,
        )
    }

    private fun fill(count: Int) {
        for (id in 1..count) store.save(postDraftKey(id.toString()), "szkic $id")
    }

    @Test
    fun aNewPostTakesTheFirstFreeSlotAndASecondOneTheNext() = runTest(dispatcher) {
        viewModel().onTextChange("pierwszy")
        viewModel().onTextChange("drugi")
        assertEquals("pierwszy", store.load(postDraftKey("1")))
        assertEquals("drugi", store.load(postDraftKey("2")), "the second post does not overwrite the first")
    }

    @Test
    fun resumingOpensTheChosenDraftWithItsTitleAddressAndFlags() = runTest(dispatcher) {
        fill(3)
        store.save(postDraftTitleKey("3"), "Tytuł znaleziska")
        store.save(postDraftLinkKey("3"), "https://example.org/a")
        store.save(postDraftFlagsKey("3"), "link,nsfw")
        val state = viewModel(draft = "3").state.value
        assertEquals("szkic 3", state.text)
        assertEquals("Tytuł znaleziska", state.title)
        assertEquals("https://example.org/a", state.link)
        assertEquals(PostKind.Link, state.kind)
        assertTrue(state.nsfw)
        assertEquals("szkic 2", viewModel(draft = "2").state.value.text)
    }

    @Test
    fun editingAResumedDraftWritesBackToItsOwnSlot() = runTest(dispatcher) {
        fill(2)
        viewModel(draft = "2").onTextChange("zmieniony")
        assertEquals("szkic 1", store.load(postDraftKey("1")))
        assertEquals("zmieniony", store.load(postDraftKey("2")))
    }

    @Test
    fun theSingleOldDraftIsTheFirstSlotOnFirstOpen() = runTest(dispatcher) {
        store.save(POST_DRAFT_KEY, "stary wpis")
        store.save("post:title", "Stary tytuł")
        val fresh = viewModel()
        assertEquals("", fresh.state.value.text, "a new post starts blank")
        assertEquals("stary wpis", store.load(postDraftKey("1")))
        assertEquals("Stary tytuł", store.load(postDraftTitleKey("1")))
        assertNull(store.load(POST_DRAFT_KEY))
        assertEquals("stary wpis", viewModel(draft = "1").state.value.text, "no draft is lost")
    }

    @Test
    fun theEleventhDraftIsRefusedAndTheTextStaysOnTheScreen() = runTest(dispatcher) {
        fill(MAX_POST_DRAFTS)
        val before = store.entries().map { it.key to it.text }
        val viewModel = viewModel()
        assertTrue(viewModel.state.value.draftsFull)
        viewModel.onTextChange("jedenasty")
        viewModel.onTitleChange("tytuł")
        assertEquals("jedenasty", viewModel.state.value.text, "nothing is dropped from the screen")
        assertEquals(before, store.entries().map { it.key to it.text }, "no draft was overwritten and none was added")
        assertFalse(viewModel.state.value.canSaveDraft)
        viewModel.events.test {
            viewModel.saveDraftAndClose()
            expectNoEvents()
        }
        assertNull(messages.current.value)
    }

    @Test
    fun whenAllSlotsAreTakenAnExistingDraftCanStillBeResumed() = runTest(dispatcher) {
        fill(MAX_POST_DRAFTS)
        val viewModel = viewModel(draft = "4")
        assertFalse(viewModel.state.value.draftsFull)
        viewModel.onTextChange("poprawiony")
        assertEquals("poprawiony", store.load(postDraftKey("4")))
    }

    @Test
    fun sendingRemovesExactlyTheDraftItCameFrom() = runTest(dispatcher) {
        fill(3)
        store.save(postDraftTitleKey("2"), "tytuł dwa")
        store.save(postDraftKey("other"), "nie moje")
        val viewModel = viewModel(draft = "2")
        viewModel.onCommunityPicked(hydepark)
        viewModel.publish {}
        advanceUntilIdle()
        assertIs<pl.hejtownik.core.repo.NewPost.Discussion>(repo.postCalls.single())
        assertNull(store.load(postDraftKey("2")))
        assertNull(store.load(postDraftTitleKey("2")))
        assertEquals("szkic 1", store.load(postDraftKey("1")))
        assertEquals("szkic 3", store.load(postDraftKey("3")))
        assertEquals("nie moje", store.load(postDraftKey("other")))
    }

    @Test
    fun discardingRemovesOnlyItsOwnDraft() = runTest(dispatcher) {
        fill(2)
        val viewModel = viewModel(draft = "1")
        viewModel.requestClose()
        viewModel.discard()
        assertNull(store.load(postDraftKey("1")))
        assertEquals("szkic 2", store.load(postDraftKey("2")))
    }

    @Test
    fun rotationAndProcessDeathKeepTheSlotInsteadOfTakingAnotherOne() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        viewModel(handle).onTextChange("w toku")
        val reborn = viewModel(handle)
        assertEquals("w toku", reborn.state.value.text)
        reborn.onTextChange("w toku dalej")
        assertEquals(listOf("post:1"), store.entries().map { it.key })
        assertEquals("w toku dalej", store.load(postDraftKey("1")))
    }

    @Test
    fun aRestoredScreenKeepsTheResumedSlotToo() = runTest(dispatcher) {
        fill(3)
        val handle = SavedStateHandle()
        viewModel(handle, draft = "3")
        val reborn = viewModel(handle)
        assertEquals("szkic 3", reborn.state.value.text)
        reborn.onTextChange("nowy tekst")
        assertEquals("nowy tekst", store.load(postDraftKey("3")))
        assertEquals(3, store.entries().size)
    }

    @Test
    fun savingAsADraftKeepsTheTextAndFlagsAndClosesWithAMessage() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertFalse(viewModel.state.value.canSaveDraft, "nothing written")
        viewModel.onKindChange(PostKind.Link)
        viewModel.onTitleChange("Tytuł")
        viewModel.onLinkChange("https://example.org/x")
        viewModel.onTextChange("Opis")
        viewModel.onNsfwChange(true)
        assertTrue(viewModel.state.value.canSaveDraft)
        viewModel.events.test {
            viewModel.saveDraftAndClose()
            assertEquals(ComposePostEvent.Close, awaitItem())
        }
        assertEquals("Opis", store.load(postDraftKey("1")))
        assertEquals("Tytuł", store.load(postDraftTitleKey("1")))
        assertEquals("https://example.org/x", store.load(postDraftLinkKey("1")))
        assertEquals("link,nsfw", store.load(postDraftFlagsKey("1")))
        assertEquals(SnackbarText.DraftSaved(withPictures = false), messages.current.value?.text)
        assertTrue(repo.postCalls.isEmpty(), "nothing is published")
    }

    @Test
    fun theMessageSaysThatPicturesAreNotKept() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onTextChange("Z obrazkiem")
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.saveDraftAndClose()
        assertEquals(SnackbarText.DraftSaved(withPictures = true), messages.current.value?.text)
        assertEquals(listOf("post:1"), store.entries().map { it.key }, "no picture is stored")
    }

    @Test
    fun picturesAloneAreNoDraftAndASwitchAloneLeavesNothingBehind() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.addImages(listOf("content://picker/1"))
        assertFalse(viewModel.state.value.canSaveDraft)
        viewModel.onNsfwChange(true)
        assertTrue(store.entries().isEmpty())
    }

    @Test
    fun aDraftIsNeverPublishedByItself() = runTest(dispatcher) {
        fill(2)
        viewModel(draft = "1")
        viewModel()
        advanceUntilIdle()
        assertTrue(repo.postCalls.isEmpty())
    }

    @Test
    fun twoOpenEditorsNeverTakeTheSameSlot() = runTest(dispatcher) {
        val first = viewModel()
        val second = viewModel()
        first.onTextChange("pierwszy")
        second.onTextChange("drugi")
        assertEquals("pierwszy", store.load(postDraftKey("1")))
        assertEquals("drugi", store.load(postDraftKey("2")))
    }

    @Test
    fun anEditorWithNothingWrittenYetStillHoldsItsSlot() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        viewModel(handle)
        val other = viewModel()
        other.onTextChange("inny")
        assertEquals("inny", store.load(postDraftKey("2")))
    }
}
