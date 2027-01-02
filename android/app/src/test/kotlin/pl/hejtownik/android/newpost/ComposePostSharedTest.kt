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
import pl.hejtownik.android.editor.MAX_POST_DRAFTS
import pl.hejtownik.android.editor.PostDrafts
import pl.hejtownik.android.editor.postDraftFlagsKey
import pl.hejtownik.android.editor.postDraftKey
import pl.hejtownik.android.editor.postDraftLinkKey
import pl.hejtownik.android.editor.postDraftTitleKey
import pl.hejtownik.android.feed.FakeTagRepository
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.core.share.SharedPost
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposePostSharedTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeWriteRepository()
    private val store = InMemoryDraftPersistence()
    private val tags = FakeTagRepository().apply { suggestions = listOf("android") }
    private val hydepark = CommunityPick("hydepark", "Hydepark", listOf("discussion", "link", "article"))
    private val onlyDiscussions = CommunityPick("rozmowy", "Rozmowy", listOf("discussion"))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private var settled = 0

    private suspend fun viewModel(shared: SharedPost?, handle: SavedStateHandle = SavedStateHandle(), default: CommunityPick = hydepark, fromShare: Boolean = shared != null): ComposePostViewModel {
        val session = loggedInSession(dispatcher)
        return ComposePostViewModel(
            posts = repo,
            sessionManager = session,
            interactions = InteractionHarness(dispatcher, repo, session).interactions,
            reader = object : PickedImageReader {
                override suspend fun read(uri: String): ImageReadResult = error("no pictures in this test")
            },
            savedState = handle,
            localSettings = InMemoryLocalSettings(LocalSettings(defaultCommunity = default)),
            tags = tags,
            persist = store,
            shared = shared,
            fromShare = fromShare,
            onSharedSettled = { settled++ },
        )
    }

    @Test
    fun aSharedTextFillsTheEditorButTakesNoDraftSlotUntilTheFirstEdit() = runTest(dispatcher) {
        val viewModel = viewModel(SharedPost.Text("Ala ma kota"))
        val state = viewModel.state.value
        assertEquals("Ala ma kota", state.text)
        assertEquals(PostKind.Discussion, state.kind)
        assertTrue(state.canPublish, "the person presses Opublikuj themselves")
        assertTrue(store.entries().isEmpty(), "an app in the foreground cannot fill the draft slots")
        viewModel.onTextChange("Ala ma kota i psa")
        assertEquals("Ala ma kota i psa", store.load(postDraftKey("1")))
    }

    @Test
    fun theFirstEditOfASharedAddressKeepsTheWholeDraft() = runTest(dispatcher) {
        val viewModel = viewModel(SharedPost.Link("https://example.org/a", "Tytuł strony"))
        assertTrue(store.entries().isEmpty())
        viewModel.onTextChange("Opis")
        assertEquals("Opis", store.load(postDraftKey("1")))
        assertEquals("https://example.org/a", store.load(postDraftLinkKey("1")))
        assertEquals("Tytuł strony", store.load(postDraftTitleKey("1")))
        assertEquals("link", store.load(postDraftFlagsKey("1")))
    }

    @Test
    fun aSharedDraftThatWasNeverEditedLeavesNothingBehindWhenTheEditorCloses() = runTest(dispatcher) {
        val viewModel = viewModel(SharedPost.Text("Ala ma kota"))
        viewModel.requestClose()
        viewModel.discard()
        assertTrue(store.entries().isEmpty())
    }

    @Test
    fun manySharesWithTheirEditorsStillOpenHoldNoSlot() = runTest(dispatcher) {
        repeat(MAX_POST_DRAFTS + 5) { viewModel(SharedPost.Text("reklama $it")) }
        assertTrue(store.entries().isEmpty())
        assertEquals("1", PostDrafts(store).freeId(), "no slot is held by an unedited share")
        val mine = viewModel(null)
        assertFalse(mine.state.value.draftsFull, "the person can still write drafts of their own")
        mine.onTextChange("moje")
        assertEquals("moje", store.load(postDraftKey("1")))
    }

    @Test
    fun aSharedEditorTakesASlotOnlyAtTheFirstEditAndHoldsOnlyThatOne() = runTest(dispatcher) {
        val shared = viewModel(SharedPost.Text("Ala ma kota"))
        assertEquals("1", PostDrafts(store).freeId())
        shared.onTextChange("Ala ma kota i psa")
        assertEquals("2", PostDrafts(store).freeId().also { assertEquals("Ala ma kota i psa", store.load(postDraftKey("1"))) })
    }

    @Test
    fun withNoFreeSlotAtTheFirstEditTheSharedTextStaysOnTheScreenOnly() = runTest(dispatcher) {
        val shared = viewModel(SharedPost.Text("Ala ma kota"))
        for (id in 1..MAX_POST_DRAFTS) store.save(postDraftKey(id.toString()), "szkic $id")
        val before = store.entries().map { it.key to it.text }
        shared.onTextChange("Ala ma kota i psa")
        assertEquals("Ala ma kota i psa", shared.state.value.text)
        assertTrue(shared.state.value.draftsFull)
        assertEquals(before, store.entries().map { it.key to it.text })
    }

    @Test
    fun theEditorIsToldOnceThatItsShareIsSettledAndAnUntouchedOneWhenItIsLeft() = runTest(dispatcher) {
        val edited = viewModel(SharedPost.Text("Ala ma kota"))
        edited.onTextChange("Ala ma kota i psa")
        edited.onTextChange("Ala ma kota i dwa psy")
        assertEquals(1, settled)
        val untouched = viewModel(SharedPost.Text("Inny"))
        untouched.releaseSlot()
        assertEquals(2, settled)
        untouched.releaseSlot()
        assertEquals(2, settled)
    }

    @Test
    fun aRestoredSharedEditorTakesANewSlotWhenTheOldOneWasTakenMeanwhile() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        viewModel(SharedPost.Text("Ala ma kota"), handle)
        val other = viewModel(null)
        other.onTextChange("cudzy szkic")
        val reborn = viewModel(null, handle, fromShare = true)
        assertEquals("Ala ma kota", reborn.state.value.text)
        reborn.onTextChange("Ala ma kota i psa")
        assertEquals("cudzy szkic", store.load(postDraftKey("1")))
        assertEquals("Ala ma kota i psa", store.load(postDraftKey("2")))
        reborn.requestClose()
        reborn.discard()
        assertEquals("cudzy szkic", store.load(postDraftKey("1")), "only its own slot is deleted")
        assertNull(store.load(postDraftKey("2")))
    }

    @Test
    fun aRestoredEditorWhoseSlotNowHoldsAnotherDraftTakesANewOneAndLeavesTheOtherAlone() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = viewModel(null, handle)
        first.releaseSlot()
        val other = viewModel(null)
        other.onTextChange("cudzy szkic")
        val reborn = viewModel(null, handle)
        reborn.onTextChange("moje")
        assertEquals("cudzy szkic", store.load(postDraftKey("1")))
        assertEquals("moje", store.load(postDraftKey("2")))
        reborn.requestClose()
        reborn.discard()
        assertEquals("cudzy szkic", store.load(postDraftKey("1")))
    }

    @Test
    fun aRestoredEditorWhoseSlotIsHeldByAnotherOpenEditorTakesANewOne() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = viewModel(null, handle)
        first.releaseSlot()
        val holder = viewModel(null)
        val reborn = viewModel(null, handle)
        reborn.onTextChange("moje")
        holder.onTextChange("jego")
        assertEquals("jego", store.load(postDraftKey("1")))
        assertEquals("moje", store.load(postDraftKey("2")))
    }

    @Test
    fun aRestoredEditorKeepsItsOwnWrittenSlot() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = viewModel(null, handle)
        first.onTextChange("moje")
        first.releaseSlot()
        val reborn = viewModel(null, handle)
        reborn.onTextChange("moje dalej")
        assertEquals("moje dalej", store.load(postDraftKey("1")))
        assertEquals(listOf("post:1"), store.entries().map { it.key })
    }

    @Test
    fun aClosedEditorGivesItsSlotBack() = runTest(dispatcher) {
        val first = viewModel(null)
        first.releaseSlot()
        val second = viewModel(null)
        second.onTextChange("drugi")
        assertEquals("drugi", store.load(postDraftKey("1")))
    }

    @Test
    fun savingAnUntouchedSharedDraftOnPurposeKeepsItInItsSlot() = runTest(dispatcher) {
        val viewModel = viewModel(SharedPost.Text("Ala ma kota"))
        viewModel.saveDraftAndClose()
        assertEquals("Ala ma kota", store.load(postDraftKey("1")))
    }

    @Test
    fun aSharedTextGoesIntoANewSlotAndTheOldDraftIsUntouched() = runTest(dispatcher) {
        store.save(postDraftKey("1"), "stary szkic")
        store.save(postDraftTitleKey("1"), "Stary tytuł")
        store.save(postDraftFlagsKey("1"), "link,nsfw")
        val before = store.entries().filter { it.key.startsWith("post:1") }.map { it.key to it.text }
        viewModel(SharedPost.Text("Nowy tekst")).onNsfwChange(true)
        assertEquals("Nowy tekst", store.load(postDraftKey("2")))
        assertEquals(before, store.entries().filter { it.key.startsWith("post:1") }.map { it.key to it.text })
    }

    @Test
    fun anEditorOpenWhileAShareArrivesAndTheShareKeepTheirOwnSlots() = runTest(dispatcher) {
        val open = viewModel(null)
        val shared = viewModel(SharedPost.Text("Z zewnątrz"))
        shared.onTextChange("Z zewnątrz, poprawione")
        open.onTextChange("Moje")
        assertEquals("Moje", store.load(postDraftKey("1")))
        assertEquals("Z zewnątrz, poprawione", store.load(postDraftKey("2")))
    }

    @Test
    fun aSharedAddressOpensALinkPostWithItsTitle() = runTest(dispatcher) {
        val state = viewModel(SharedPost.Link("https://example.org/a", "Tytuł strony")).state.value
        assertEquals(PostKind.Link, state.kind)
        assertEquals("https://example.org/a", state.link)
        assertEquals("Tytuł strony", state.title)
        assertEquals("", state.text)
        assertEquals(hydepark, state.community)
    }

    @Test
    fun aLinkPostDropsACommunityThatTakesNoLinksAndSaysSo() = runTest(dispatcher) {
        val state = viewModel(SharedPost.Link("https://example.org/a", ""), default = onlyDiscussions).state.value
        assertEquals(PostKind.Link, state.kind)
        assertNull(state.community)
        assertEquals(onlyDiscussions, state.droppedCommunity)
    }

    @Test
    fun nothingIsPublishedByTheShareItself() = runTest(dispatcher) {
        viewModel(SharedPost.Text("Ala ma kota"))
        viewModel(SharedPost.Link("https://example.org/a", "Tytuł"))
        advanceUntilIdle()
        assertTrue(repo.postCalls.isEmpty())
    }

    @Test
    fun theSharedTextIsNotSentToTheTagSuggestionsUntilThePersonTypes() = runTest(dispatcher) {
        val viewModel = viewModel(SharedPost.Text("Kupilem nowy telefon z Androidem i jestem zadowolony"))
        advanceUntilIdle()
        assertTrue(tags.suggestionCalls.isEmpty(), "shared content is not sent anywhere by itself")
        viewModel.onTextChange("Kupilem nowy telefon z Androidem i jestem zadowolony!")
        advanceUntilIdle()
        assertEquals(1, tags.suggestionCalls.size)
    }

    @Test
    fun withNoFreeSlotTheSharedTextStaysOnTheScreenOnly() = runTest(dispatcher) {
        for (id in 1..MAX_POST_DRAFTS) store.save(postDraftKey(id.toString()), "szkic $id")
        val before = store.entries().map { it.key to it.text }
        val state = viewModel(SharedPost.Text("Nowy tekst")).state.value
        assertEquals("Nowy tekst", state.text)
        assertTrue(state.draftsFull)
        assertFalse(state.canSaveDraft)
        assertEquals(before, store.entries().map { it.key to it.text })
    }

    @Test
    fun aRebuiltScreenKeepsTheSharedTextAndTheFirstEditStillKeepsTheDraft() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        viewModel(SharedPost.Text("Ala ma kota"), handle)
        val reborn = viewModel(null, handle, fromShare = true)
        assertEquals("Ala ma kota", reborn.state.value.text)
        assertTrue(store.entries().isEmpty())
        reborn.onTextChange("Ala ma kota i psa")
        assertEquals(listOf("post:1"), store.entries().map { it.key })
        assertEquals("Ala ma kota i psa", store.load(postDraftKey("1")))
    }

    @Test
    fun aShareThatWasAlreadyTakenOpensNothingToShow() = runTest(dispatcher) {
        assertTrue(viewModel(null, fromShare = true).emptyShare)
        assertFalse(viewModel(SharedPost.Text("Ala")).emptyShare)
        assertFalse(viewModel(null).emptyShare, "a plain editor is never dismissed")
    }

    @Test
    fun aRestoredSharedEditorWithTextIsNotEmpty() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        viewModel(SharedPost.Text("Ala ma kota"), handle)
        assertFalse(viewModel(null, handle, fromShare = true).emptyShare)
    }

    @Test
    fun withNothingSharedTheEditorStartsBlank() = runTest(dispatcher) {
        val state = viewModel(null).state.value
        assertEquals("", state.text)
        assertTrue(store.entries().isEmpty())
    }

    @Test
    fun theSharedTextIsTheBoundedOneTheParserGave() {
        assertEquals(ComposePostViewModel.MAX_TITLE_LENGTH, pl.hejtownik.core.share.SharedPostParser.MAX_TITLE)
        assertEquals(ComposePostViewModel.MAX_SAVED_FIELD, pl.hejtownik.core.share.SharedPostParser.MAX_LINK)
        assertEquals(ComposePostViewModel.MAX_LENGTH, pl.hejtownik.core.share.SharedPostParser.MAX_TEXT)
    }
}
