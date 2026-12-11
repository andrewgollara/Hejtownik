package pl.hejtownik.android.comment

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.editor.InMemoryDraftPersistence
import pl.hejtownik.android.editor.commentDraftKey
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.core.auth.SessionManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CommentQuoteTest {
    private val dispatcher = StandardTestDispatcher()
    private val slug = "ala-ma-kota"
    private val repo = FakeWriteRepository()
    private var loginRequests = 0
    private val requireLogin: () -> Unit = { loginRequests++ }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun composer(session: SessionManager, handle: SavedStateHandle = SavedStateHandle(), commentsEnabled: Boolean = true, persist: InMemoryDraftPersistence? = null): CommentComposerViewModel {
        val harness = InteractionHarness(dispatcher, repo, session)
        harness.store.seed(testPost(slug, commentsEnabled = commentsEnabled), since = harness.store.stamp())
        return CommentComposerViewModel(slug = slug, posts = repo, sessionManager = session, interactions = harness.interactions, savedState = handle, persist = persist)
    }

    private val CommentComposerViewModel.current get() = state.value

    @Test
    fun quotingAPostFillsTheBarWithTheMentionAndTheQuoteAndAsksForTheKeyboard() = runTest(dispatcher) {
        val vm = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        val before = vm.current.focusRequests
        assertTrue(vm.quote("Ala ma kota\nkot ma Ale", "ala", commentId = null, onRequireLogin = requireLogin))
        val state = vm.current
        assertEquals("@ala\n\n> Ala ma kota\n> kot ma Ale\n\n", state.draft)
        assertEquals(before + 1, state.focusRequests)
        assertEquals(1, state.draftLoads)
        assertNull(state.replyTo, "a quote of the post answers the post")
    }

    @Test
    fun quotingATopLevelCommentRepliesToItAndTheDraftCarriesTheMention() = runTest(dispatcher) {
        val vm = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.quote("x", "jan", commentId = "top", onRequireLogin = requireLogin, depth = 0, threadRootId = "top")
        assertEquals(ReplyTarget("top", "jan", parentId = "top", mention = false), vm.current.replyTo)
        assertEquals("@jan\n\n> x\n\n", vm.current.draft)
    }

    @Test
    fun quotingAReplyGoesUnderTheTopLevelCommentAndTheMentionIsNotSentTwice() = runTest(dispatcher) {
        val vm = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.quote("x", "ola", commentId = "r1", onRequireLogin = requireLogin, depth = 1, threadRootId = "top")
        assertEquals(ReplyTarget("r1", "ola", parentId = "top", mention = true), vm.current.replyTo)
        vm.onDraftChange(vm.current.draft + "Zgoda")
        vm.send(requireLogin)
        advanceUntilIdle()
        val call = repo.commentCalls.single()
        assertEquals("top", call.parent)
        assertEquals("@ola\n\n> x\n\nZgoda", call.content)
    }

    @Test
    fun anExistingDraftIsKeptAndTheQuoteComesAfterItWithoutASecondMentionOfAReplyToAReply() = runTest(dispatcher) {
        val vm = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.onDraftChange("Zaczęte")
        vm.quote("x", "ola", commentId = "r1", onRequireLogin = requireLogin, depth = 1, threadRootId = "top")
        assertEquals("Zaczęte\n\n> x\n\n", vm.current.draft)
        vm.onDraftChange(vm.current.draft + "Koniec")
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals("@ola Zaczęte\n\n> x\n\nKoniec", repo.commentCalls.single().content)
    }

    @Test
    fun theQuotedDraftIsSavedForRotationAndProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = composer(loggedInSession(dispatcher), handle)
        advanceUntilIdle()
        vm.quote("x", "ala", commentId = null, onRequireLogin = requireLogin)
        val again = composer(loggedInSession(dispatcher), handle)
        advanceUntilIdle()
        assertEquals("@ala\n\n> x\n\n", again.current.draft)
        assertEquals("@ala\n\n> x\n\n".length to "@ala\n\n> x\n\n".length, again.savedSelection())
    }

    @Test
    fun aGuestGoesToTheLoginAndNothingIsQuoted() = runTest(dispatcher) {
        val vm = composer(guestSession(dispatcher))
        advanceUntilIdle()
        assertTrue(!vm.quote("x", "ala", commentId = null, onRequireLogin = requireLogin))
        assertEquals(1, loginRequests)
        assertEquals("", vm.current.draft)
    }

    @Test
    fun nothingIsQuotedWhileCommentsAreOffOrAnEditIsOpen() = runTest(dispatcher) {
        val off = composer(loggedInSession(dispatcher), commentsEnabled = false)
        advanceUntilIdle()
        assertTrue(!off.quote("x", "ala", commentId = null, onRequireLogin = requireLogin))
        assertEquals("", off.current.draft)

        val editing = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        editing.startEdit("c9", "moj komentarz", null, emptyList(), requireLogin)
        assertTrue(!editing.quote("x", "ala", commentId = null, onRequireLogin = requireLogin))
        assertEquals("moj komentarz", editing.current.draft)
    }

    @Test
    fun anEmptySelectionOrNoRoomChangesNothingAndKeepsTheReplyTarget() = runTest(dispatcher) {
        val vm = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.reply("c1", "jan", requireLogin)
        val focus = vm.current.focusRequests
        assertTrue(!vm.quote("   ", "ala", commentId = "c2", onRequireLogin = requireLogin))
        assertEquals("c1", vm.current.replyTo?.commentId)
        assertEquals(focus, vm.current.focusRequests)
        assertEquals("", vm.current.draft)
    }

    @Test
    fun aHugeSelectionIsCutToWhatFitsTheCommentLimit() = runTest(dispatcher) {
        val vm = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.quote("slowo ".repeat(5_000), "ala", commentId = null, onRequireLogin = requireLogin)
        assertTrue(vm.current.draft.length <= CommentComposerViewModel.MAX_LENGTH - 300)
        assertTrue(!vm.current.budget.isOver)
    }

    @Test
    fun quotingThePostDropsAReplyTargetSetBefore() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = composer(loggedInSession(dispatcher), handle)
        advanceUntilIdle()
        vm.reply("c1", "jan", requireLogin)
        assertEquals("c1", vm.current.replyTo?.commentId)
        assertTrue(vm.quote("x", "ala", commentId = null, onRequireLogin = requireLogin))
        assertNull(vm.current.replyTo, "the quote of the post is a comment on the post, not a reply to c1")
        vm.send(requireLogin)
        advanceUntilIdle()
        assertNull(repo.commentCalls.single().parent)
        val again = composer(loggedInSession(dispatcher), handle)
        advanceUntilIdle()
        assertNull(again.current.replyTo)
    }

    @Test
    fun quotingOnesOwnTextAddsNoMentionOfOneself() = runTest(dispatcher) {
        val vm = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.quote("x", "Kasia", commentId = null, onRequireLogin = requireLogin)
        assertEquals("> x\n\n", vm.current.draft)
        val other = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        other.quote("x", "kasia", commentId = "c5", onRequireLogin = requireLogin)
        assertEquals("> x\n\n", other.current.draft)
    }

    @Test
    fun theQuotedDraftIsPersistedOnThisDevice() = runTest(dispatcher) {
        val store = InMemoryDraftPersistence()
        val vm = composer(loggedInSession(dispatcher), persist = store)
        advanceUntilIdle()
        vm.quote("x", "ala", commentId = null, onRequireLogin = requireLogin)
        assertEquals("@ala\n\n> x\n\n", store.load(commentDraftKey(slug)))
    }

    @Test
    fun quotingTwiceStacksTheQuotesWithoutASecondMentionOfTheSamePerson() = runTest(dispatcher) {
        val vm = composer(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.quote("a", "ala", commentId = null, onRequireLogin = requireLogin)
        vm.quote("b", "ala", commentId = null, onRequireLogin = requireLogin)
        assertEquals("@ala\n\n> a\n\n> b\n\n", vm.current.draft)
        assertEquals(2, vm.current.draftLoads)
        assertEquals(2, vm.current.focusRequests)
    }
}
