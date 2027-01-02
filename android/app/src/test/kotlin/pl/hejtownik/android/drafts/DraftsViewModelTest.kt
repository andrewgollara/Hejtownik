package pl.hejtownik.android.drafts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.editor.DraftKind
import pl.hejtownik.android.editor.InMemoryDraftPersistence
import pl.hejtownik.android.editor.POST_DRAFT_KEY
import pl.hejtownik.android.editor.PostDrafts
import pl.hejtownik.android.editor.postDraftKey
import pl.hejtownik.android.editor.postDraftTitleKey
import pl.hejtownik.android.editor.commentDraftKey
import pl.hejtownik.android.editor.postEditDraftKey
import pl.hejtownik.android.editor.postEditTitleKey
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.core.auth.SessionManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DraftsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var now = 10_000L
    private val store = InMemoryDraftPersistence { now }
    private val messages = SnackbarController()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(session: SessionManager) = DraftsViewModel(store, session, messages) { now }

    private fun seed() {
        now = 1_000L
        store.save(commentDraftKey("stary-wpis"), "Komentarz sprzed dawna")
        now = 2_000L
        store.save(postDraftKey("1"), "Wpis w toku\ndruga linia")
        now = 3_000L
        store.save(postEditDraftKey("moj"), "Edycja")
        store.save(postEditTitleKey("moj"), "Tytuł")
    }

    @Test
    fun itListsTheDraftsNewestFirstForALoggedInPerson() = runTest(dispatcher) {
        seed()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        val state = vm.state.value
        assertTrue(state.loggedIn)
        assertEquals(listOf(DraftKind.PostEdit, DraftKind.NewPost, DraftKind.Comment), state.rows.map { it.kind })
        assertEquals("Wpis w toku", state.rows[1].preview)
        assertEquals(3_000L, state.now, "the clock when the rows were read")
    }

    @Test
    fun aGuestHasNoRowsAndNothingIsRead() = runTest(dispatcher) {
        seed()
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertFalse(vm.state.value.loggedIn)
        assertTrue(vm.state.value.rows.isEmpty())
    }

    @Test
    fun refreshPicksUpWhatWasWrittenOrSentElsewhere() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.state.value.rows.isEmpty())
        store.save(commentDraftKey("a"), "nowy")
        vm.refresh()
        assertEquals(listOf("comment:a"), vm.state.value.rows.map { it.id })
        store.clear(commentDraftKey("a"))
        vm.refresh()
        assertTrue(vm.state.value.rows.isEmpty())
    }

    @Test
    fun deletingARowRemovesItAndOffersUndoThatBringsItBackWithItsOldTime() = runTest(dispatcher) {
        seed()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("comment:stary-wpis")
        assertNull(store.load(commentDraftKey("stary-wpis")))
        assertEquals(listOf("post-edit:moj", "post:1"), vm.state.value.rows.map { it.id })
        val message = assertNotNull(messages.current.value)
        assertEquals(SnackbarText.DraftDeleted("comment:stary-wpis"), message.text)
        assertEquals(SnackbarActionLabel.Undo, message.action?.label)
        message.action?.perform()
        assertEquals("Komentarz sprzed dawna", store.load(commentDraftKey("stary-wpis")))
        assertEquals(1_000L, store.entries().single { it.key == "comment:stary-wpis" }.writtenAt)
        assertEquals(listOf("post-edit:moj", "post:1", "comment:stary-wpis"), vm.state.value.rows.map { it.id }, "back at its old place")
    }

    @Test
    fun undoNeverOverwritesATextWrittenInTheMeantime() = runTest(dispatcher) {
        seed()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("comment:stary-wpis")
        store.save(commentDraftKey("stary-wpis"), "Nowszy tekst")
        messages.current.value?.action?.perform()
        assertEquals("Nowszy tekst", store.load(commentDraftKey("stary-wpis")))
    }

    @Test
    fun undoAfterLoggingOutRestoresNothing() = runTest(dispatcher) {
        seed()
        val session = loggedInSession(dispatcher)
        val vm = viewModel(session)
        advanceUntilIdle()
        vm.delete("comment:stary-wpis")
        val undo = messages.current.value?.action
        session.logout()
        advanceUntilIdle()
        undo?.perform()
        assertNull(store.load(commentDraftKey("stary-wpis")))
        assertTrue(vm.state.value.rows.isEmpty())
    }

    @Test
    fun undoTwiceRestoresOnce() = runTest(dispatcher) {
        seed()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("post:1")
        val action = assertNotNull(messages.current.value?.action)
        assertTrue(action.perform())
        assertFalse(action.perform())
        assertEquals(4, store.entries().size)
    }

    @Test
    fun deletingAnEditRemovesItsTextAndItsTitleAndUndoBringsBothBack() = runTest(dispatcher) {
        seed()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("post-edit:moj")
        assertNull(store.load(postEditDraftKey("moj")))
        assertNull(store.load(postEditTitleKey("moj")))
        messages.current.value?.action?.perform()
        assertEquals("Edycja", store.load(postEditDraftKey("moj")))
        assertEquals("Tytuł", store.load(postEditTitleKey("moj")))
    }

    @Test
    fun deletingARowThatIsNotThereDoesNothing() = runTest(dispatcher) {
        seed()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("comment:nie-ma")
        assertNull(messages.current.value)
        assertEquals(3, vm.state.value.rows.size)
    }

    @Test
    fun deleteAllAsksFirstAndTheConfirmationRemovesEveryRow() = runTest(dispatcher) {
        seed()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.askDeleteAll()
        assertTrue(vm.state.value.confirmDeleteAll)
        assertEquals(4, store.entries().size, "asking removes nothing")
        vm.dismissDeleteAll()
        assertFalse(vm.state.value.confirmDeleteAll)
        assertEquals(4, store.entries().size)
        vm.askDeleteAll()
        vm.confirmDeleteAll()
        assertTrue(store.entries().isEmpty())
        assertTrue(vm.state.value.rows.isEmpty())
        assertFalse(vm.state.value.confirmDeleteAll)
    }

    @Test
    fun withNothingToDeleteTheConfirmationIsNeverAsked() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.askDeleteAll()
        assertFalse(vm.state.value.confirmDeleteAll)
    }

    @Test
    fun theOldSingleDraftBecomesASlotWhenTheListIsRead() = runTest(dispatcher) {
        store.save(POST_DRAFT_KEY, "Stary wpis")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("post:1"), vm.state.value.rows.map { it.id })
        assertEquals("1", vm.state.value.rows.single().postSlot)
        assertNull(store.load(POST_DRAFT_KEY))
        assertEquals("Stary wpis", store.load(postDraftKey("1")))
    }

    @Test
    fun aGuestsListDoesNotTouchTheStoredOldDraft() = runTest(dispatcher) {
        store.save(POST_DRAFT_KEY, "Stary wpis")
        viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals("Stary wpis", store.load(POST_DRAFT_KEY))
    }

    @Test
    fun deletingOneOfSeveralNewPostDraftsRemovesAllItsKeysAndOnlyThose() = runTest(dispatcher) {
        store.save(postDraftKey("1"), "Jeden")
        store.save(postDraftKey("2"), "Dwa")
        store.save(postDraftTitleKey("2"), "Tytuł dwa")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("post:2")
        assertNull(store.load(postDraftKey("2")))
        assertNull(store.load(postDraftTitleKey("2")))
        assertEquals("Jeden", store.load(postDraftKey("1")))
        messages.current.value?.action?.perform()
        assertEquals("Dwa", store.load(postDraftKey("2")))
        assertEquals("Tytuł dwa", store.load(postDraftTitleKey("2")))
    }

    @Test
    fun undoOfADeletedNewPostDraftNeverOverwritesASlotTakenMeanwhile() = runTest(dispatcher) {
        store.save(postDraftKey("1"), "Jeden")
        store.save(postDraftKey("2"), "Dwa")
        store.save(postDraftTitleKey("2"), "Tytuł dwa")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("post:2")
        store.save(postDraftKey("2"), "Nowy w drugim slocie")
        messages.current.value?.action?.perform()
        assertEquals("Nowy w drugim slocie", store.load(postDraftKey("2")))
        assertNull(store.load(postDraftTitleKey("2")), "nothing of the old draft is mixed into the new one")
        assertEquals("Dwa", store.load(postDraftKey("3")))
        assertEquals("Tytuł dwa", store.load(postDraftTitleKey("3")))
        assertEquals("Jeden", store.load(postDraftKey("1")))
    }

    @Test
    fun undoWithNoFreeSlotLeftRestoresNothingAndOverwritesNothing() = runTest(dispatcher) {
        for (id in 1..10) store.save(postDraftKey(id.toString()), "szkic $id")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("post:4")
        store.save(postDraftKey("4"), "zajęty")
        messages.current.value?.action?.perform()
        assertEquals("zajęty", store.load(postDraftKey("4")))
        assertEquals(10, PostDrafts(store).ids().size)
    }

    @Test
    fun undoNeverRestoresIntoASlotAnOpenEditorHolds() = runTest(dispatcher) {
        store.save(postDraftKey("1"), "Jeden")
        store.save(postDraftKey("2"), "Dwa")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("post:2")
        val editor = PostDrafts(store)
        assertTrue(editor.reserve("2"))
        messages.current.value?.action?.perform()
        assertNull(store.load(postDraftKey("2")), "the editor's slot stays free of the old draft")
        assertEquals("Dwa", store.load(postDraftKey("3")))
        assertEquals("Jeden", store.load(postDraftKey("1")))
    }

    @Test
    fun undoWithEveryFreeSlotHeldByEditorsRestoresNothing() = runTest(dispatcher) {
        for (id in 1..9) store.save(postDraftKey(id.toString()), "szkic $id")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("post:9")
        val editor = PostDrafts(store)
        assertTrue(editor.reserve("9"))
        assertTrue(editor.reserve("10"))
        messages.current.value?.action?.perform()
        assertNull(store.load(postDraftKey("9")))
        assertNull(store.load(postDraftKey("10")))
        assertEquals(8, PostDrafts(store).ids().size)
    }
}
