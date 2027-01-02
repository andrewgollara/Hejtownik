package pl.hejtownik.android.comment

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CommentComposerViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val slug = "ala-ma-kota"
    private val repo = FakeWriteRepository()
    private var loginRequests = 0
    private val requireLogin: () -> Unit = { loginRequests++ }

    private class Fixture(val viewModel: CommentComposerViewModel, val harness: InteractionHarness, val handle: SavedStateHandle)

    private fun fixture(
        session: SessionManager,
        handle: SavedStateHandle = SavedStateHandle(),
        commentsEnabled: Boolean? = true,
        harness: InteractionHarness = InteractionHarness(dispatcher, repo, session),
    ): Fixture {
        if (commentsEnabled != null) {
            harness.store.seed(testPost(slug, commentsEnabled = commentsEnabled), since = harness.store.stamp())
        }
        val viewModel = CommentComposerViewModel(
            slug = slug,
            posts = repo,
            sessionManager = session,
            interactions = harness.interactions,
            savedState = handle,
        )
        return Fixture(viewModel, harness, handle)
    }

    private val CommentComposerViewModel.current get() = state.value



    @Test
    fun aMemberStartsWithAnEmptyBarThatCannotSendYet() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        advanceUntilIdle()
        val state = viewModel.current
        assertEquals(ComposerMode.Writing, state.mode)
        assertEquals("", state.draft)
        assertNull(state.replyTo)
        assertFalse(state.sending)
        assertFalse(state.canSend)
    }

    @Test
    fun aGuestGetsTheLoginPromptAndTappingSendOrReplyGoesToTheLogin() = runTest(dispatcher) {
        val viewModel = fixture(guestSession(dispatcher)).viewModel
        advanceUntilIdle()
        assertEquals(ComposerMode.LoginRequired, viewModel.current.mode)
        viewModel.send(requireLogin)
        viewModel.reply("c1", "jan", requireLogin)
        advanceUntilIdle()
        assertEquals(2, loginRequests)
        assertEquals(emptyList(), repo.commentCalls)
        assertNull(viewModel.current.replyTo, "a guest picks no reply target")
    }

    @Test
    fun logginInTurnsThePromptIntoTheBarAndKeepsWhatWasTyped() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        val viewModel = fixture(session).viewModel
        advanceUntilIdle()
        viewModel.onDraftChange("zaczęty komentarz")
        session.login(FakeCredentials)
        advanceUntilIdle()
        assertEquals(ComposerMode.Writing, viewModel.current.mode)
        assertEquals("zaczęty komentarz", viewModel.current.draft)
    }

    @Test
    fun aPostWithCommentsSwitchedOffHasABarThatExplainsAndNeverSends() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher), commentsEnabled = false).viewModel
        advanceUntilIdle()
        assertEquals(ComposerMode.CommentsDisabled, viewModel.current.mode)
        viewModel.onDraftChange("próbuję")
        viewModel.send(requireLogin)
        viewModel.reply("c1", "jan", requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.commentCalls)
        assertFalse(viewModel.current.canSend)
        assertNull(viewModel.current.replyTo)
    }

    @Test
    fun theBarFollowsTheAuthorsSwitchWhenThePostIsFetchedAgain() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher), commentsEnabled = true)
        advanceUntilIdle()
        assertEquals(ComposerMode.Writing, fixture.viewModel.current.mode)
        fixture.harness.store.seed(testPost(slug, commentsEnabled = false), since = fixture.harness.store.stamp())
        advanceUntilIdle()
        assertEquals(ComposerMode.CommentsDisabled, fixture.viewModel.current.mode)
    }

    @Test
    fun beforeThePostIsKnownTheBarIsOpenAndTheServerHasTheLastWord() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher), commentsEnabled = null).viewModel
        advanceUntilIdle()
        assertEquals(ComposerMode.Writing, viewModel.current.mode)
    }



    @Test
    fun theDraftSurvivesRotationProcessDeathAndTheLoginRoundTrip() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = fixture(loggedInSession(dispatcher), handle).viewModel
        first.onDraftChange("Coś ważnego do dodania")
        first.reply("c7", "kasia", requireLogin)
        advanceUntilIdle()


        val reborn = fixture(loggedInSession(dispatcher), handle).viewModel
        advanceUntilIdle()
        assertEquals("Coś ważnego do dodania", reborn.current.draft)
        assertEquals(ReplyTarget(commentId = "c7", authorName = "kasia"), reborn.current.replyTo)
    }

    @Test
    fun theDraftIsKeptEvenWhenTheViewModelIsGoneMidSend() = runTest(dispatcher) {
        repo.gates["createComment"] = CompletableDeferred()
        val handle = SavedStateHandle()
        val first = fixture(loggedInSession(dispatcher), handle).viewModel
        first.onDraftChange("wysyłany komentarz")
        first.send(requireLogin)
        runCurrent()
        assertTrue(first.current.sending)

        val reborn = fixture(loggedInSession(dispatcher), handle).viewModel
        assertEquals("wysyłany komentarz", reborn.current.draft)
        assertFalse(reborn.current.sending)
    }

    @Test
    fun aHugeDraftIsKeptWholeOnScreenButOnlyABoundedPartIsSaved() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val viewModel = fixture(loggedInSession(dispatcher), handle).viewModel
        val huge = "x".repeat(CommentComposerViewModel.MAX_SAVED_DRAFT * 3)
        viewModel.onDraftChange(huge)
        assertEquals(huge.length, viewModel.current.draft.length)
        val saved = handle.get<String>(CommentComposerViewModel.KEY_DRAFT)!!
        assertEquals(CommentComposerViewModel.MAX_SAVED_DRAFT, saved.length, "a saved state is a Binder transaction: it has a size limit")
    }



    @Test
    fun blankTextCannotBeSent() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        for (blank in listOf("", "   ", "\n\n  \n")) {
            viewModel.onDraftChange(blank)
            assertFalse(viewModel.current.canSend, "'$blank'")
        }
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.commentCalls)
    }

    @Test
    fun theLimitIsFourThousandCharactersOfTheTrimmedText() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.onDraftChange("  " + "a".repeat(4000) + "  ")
        assertTrue(viewModel.current.canSend, "the blanks around the text do not count")
        assertFalse(viewModel.current.budget.isOver)
        viewModel.onDraftChange("a".repeat(4001))
        assertFalse(viewModel.current.canSend)
        assertTrue(viewModel.current.budget.isOver)
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.commentCalls)
    }



    @Test
    fun aTrimmedCommentIsSentToThePostAndClearsTheBarOnSuccess() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        val viewModel = fixture.viewModel
        fixture.harness.store.update(slug) { it.copy(commentCount = 2) }
        viewModel.onDraftChange("  Dobry wpis!  \n")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf(FakeWriteRepository.CommentCall(slug, "Dobry wpis!", null, emptyList())), repo.commentCalls)
        assertEquals("", viewModel.current.draft)
        assertNull(fixture.handle.get<String>(CommentComposerViewModel.KEY_DRAFT)?.takeIf { it.isNotEmpty() })
        assertFalse(viewModel.current.sending)
        assertEquals(1, viewModel.current.draftResets, "the field is told to empty itself")
        assertEquals(3, fixture.harness.store.get(slug)!!.commentCount, "the counter of the post goes up")
    }

    @Test
    fun theBarIsBusyWhileSendingAndASecondSendOrAnEditIsIgnored() = runTest(dispatcher) {
        repo.gates["createComment"] = CompletableDeferred()
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.onDraftChange("raz")
        viewModel.send(requireLogin)
        runCurrent()
        assertTrue(viewModel.current.sending)
        assertFalse(viewModel.current.canSend)
        viewModel.send(requireLogin)
        viewModel.onDraftChange("dwa")
        runCurrent()
        assertEquals(1, repo.commentCalls.size)
        assertEquals("raz", viewModel.current.draft, "the text does not change under the request")
        repo.gates["createComment"]!!.complete(Unit)
        advanceUntilIdle()
        assertEquals("", viewModel.current.draft)
    }

    @Test
    fun aFailureKeepsTheDraftAndOffersToTryAgain() = runTest(dispatcher) {
        repo.results["createComment"] = ApiResult.Err(ApiError.Server(503))
        val fixture = fixture(loggedInSession(dispatcher))
        fixture.viewModel.onDraftChange("zostaje")
        fixture.viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals("zostaje", fixture.viewModel.current.draft)
        assertFalse(fixture.viewModel.current.sending)
        assertEquals(2, fixture.harness.store.get(slug)!!.commentCount, "no comment was counted")
        val shown = fixture.harness.messages.current.value!!
        assertEquals(SnackbarText.WriteFailed(WriteKind.Comment, FailureReason.Server, slug), shown.text)
        assertEquals(SnackbarActionLabel.Retry, shown.action!!.label)

        repo.results.clear()
        fixture.harness.messages.performAction(shown)
        advanceUntilIdle()
        assertEquals(2, repo.commentCalls.size)
        assertEquals("", fixture.viewModel.current.draft)
    }

    @Test
    fun aLostConnectionKeepsTheDraftButNeverOffersToSendAgain() = runTest(dispatcher) {


        repo.results["createComment"] = ApiResult.Err(ApiError.Network(IOException("timeout")))
        val fixture = fixture(loggedInSession(dispatcher))
        fixture.viewModel.onDraftChange("może już jest")
        fixture.viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals("może już jest", fixture.viewModel.current.draft, "the draft stays")
        assertFalse(fixture.viewModel.current.sending)
        assertEquals(2, fixture.harness.store.get(slug)!!.commentCount, "nothing was counted: nobody knows")
        val shown = fixture.harness.messages.current.value!!
        assertEquals(SnackbarText.WriteFailed(WriteKind.Comment, FailureReason.Network, slug), shown.text)
        assertNull(shown.action, "no Ponów")
        assertFalse(fixture.harness.messages.performAction(shown))
        advanceUntilIdle()
        assertEquals(1, repo.commentCalls.size, "nothing was sent behind the person's back")

        repo.results.clear()
        fixture.viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals(2, repo.commentCalls.size)
        assertEquals("", fixture.viewModel.current.draft)
    }

    @Test
    fun aRefusedSessionKeepsTheDraftAndGoesToTheLogin() = runTest(dispatcher) {
        repo.results["createComment"] = ApiResult.Err(ApiError.Unauthorized)
        val fixture = fixture(loggedInSession(dispatcher))
        fixture.viewModel.onDraftChange("mój komentarz")
        fixture.viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals("mój komentarz", fixture.viewModel.current.draft)
        assertEquals("mój komentarz", fixture.handle.get<String>(CommentComposerViewModel.KEY_DRAFT))
        assertFalse(fixture.viewModel.current.sending)
        assertNull(fixture.harness.messages.current.value)
    }

    @Test
    fun anAnswerThatSaysAlreadyDoneIsNotASuccessForANewComment() = runTest(dispatcher) {

        repo.results["createComment"] = ApiResult.Err(ApiError.Conflict)
        val fixture = fixture(loggedInSession(dispatcher))
        fixture.viewModel.onDraftChange("tekst")
        fixture.viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals("tekst", fixture.viewModel.current.draft)
        assertTrue(fixture.harness.messages.current.value != null)
    }



    @Test
    fun aReplyIsSentWithTheUuidOfTheCommentItAnswersAndTheTargetIsClearedAfterwards() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.reply("c42", "jan_kowalski", requireLogin)
        assertEquals(ReplyTarget("c42", "jan_kowalski"), viewModel.current.replyTo)
        viewModel.onDraftChange("Odpowiedź")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals("c42", repo.commentCalls.single().parent)
        assertNull(viewModel.current.replyTo)
    }

    @Test
    fun theMentionOfAReplyToAReplyCountsInTheCharacterLimit() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.reply("r1", "kasia", requireLogin, depth = 1, threadRootId = "top")
        val room = CommentComposerViewModel.MAX_LENGTH - "@kasia ".length
        viewModel.onDraftChange("a".repeat(room))
        assertTrue(viewModel.current.canSend, "exactly at the limit with the mention")
        assertEquals(CommentComposerViewModel.MAX_LENGTH, viewModel.current.budget.length)
        viewModel.onDraftChange("a".repeat(room + 1))
        assertFalse(viewModel.current.canSend, "one over with the mention")
        assertTrue(viewModel.current.budget.isOver)
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertTrue(repo.commentCalls.isEmpty())
    }

    @Test
    fun aReplyToATopLevelCommentHasTheWholeLimit() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.reply("top", "kasia", requireLogin, depth = 0, threadRootId = "top")
        viewModel.onDraftChange("a".repeat(CommentComposerViewModel.MAX_LENGTH))
        assertTrue(viewModel.current.canSend)
    }

    @Test
    fun editingAReplyToAReplyKeepsItsParentAndAddsNoMention() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.reply("r1", "kasia", requireLogin, depth = 1, threadRootId = "top")
        viewModel.startEdit("c9", "@kasia stary", parent = "top", imageUuids = emptyList(), onRequireLogin = requireLogin)
        viewModel.onDraftChange("poprawiony")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        val edit = repo.editCalls.single()
        assertEquals("top", edit.parent)
        assertEquals("poprawiony", edit.content)
        assertEquals(ReplyTarget("r1", "kasia", parentId = "top", mention = true), viewModel.current.replyTo, "the reply target comes back after the edit")
    }

    @Test
    fun dismissingAReplyAndASuccessfulSendClearTheSavedParentAndMention() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        val viewModel = f.viewModel
        viewModel.reply("r1", "kasia", requireLogin, depth = 1, threadRootId = "top")
        assertEquals("top", f.handle.get<String>(CommentComposerViewModel.KEY_REPLY_PARENT))
        assertEquals(true, f.handle.get<Boolean>(CommentComposerViewModel.KEY_REPLY_MENTION))
        viewModel.clearReply()
        assertNull(f.handle.get<String>(CommentComposerViewModel.KEY_REPLY_PARENT))
        assertNull(f.handle.get<Boolean>(CommentComposerViewModel.KEY_REPLY_MENTION))

        viewModel.reply("r1", "kasia", requireLogin, depth = 1, threadRootId = "top")
        viewModel.onDraftChange("Tak")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertNull(viewModel.current.replyTo)
        assertNull(f.handle.get<String>(CommentComposerViewModel.KEY_REPLY_ID))
        assertNull(f.handle.get<String>(CommentComposerViewModel.KEY_REPLY_PARENT))
        assertNull(f.handle.get<Boolean>(CommentComposerViewModel.KEY_REPLY_MENTION))
    }

    @Test
    fun aReplyToATopLevelCommentStaysUnderItAndCarriesNoMention() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.reply("top", "jan", requireLogin, depth = 0, threadRootId = "top")
        viewModel.onDraftChange("Odpowiedź")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals("top", repo.commentCalls.single().parent)
        assertEquals("Odpowiedź", repo.commentCalls.single().content)
    }

    @Test
    fun aReplyToAReplyGoesUnderTheTopLevelCommentWithTheMention() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.reply("r1", "kasia", requireLogin, depth = 1, threadRootId = "top")
        assertEquals(ReplyTarget("r1", "kasia", parentId = "top", mention = true), viewModel.current.replyTo)
        viewModel.onDraftChange("Odpowiedź")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals("top", repo.commentCalls.single().parent)
        assertEquals("@kasia Odpowiedź", repo.commentCalls.single().content)
    }

    @Test
    fun aReplyBelowTheSecondLevelGoesUnderTheTopLevelCommentToo() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.reply("deep", "ola_k", requireLogin, depth = 3, threadRootId = "top")
        viewModel.onDraftChange("Odpowiedź")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals("top", repo.commentCalls.single().parent)
        assertEquals("@ola_k Odpowiedź", repo.commentCalls.single().content)
    }

    @Test
    fun aMentionTheWriterAlreadyTypedIsNotAddedTwice() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.reply("r1", "kasia", requireLogin, depth = 1, threadRootId = "top")
        viewModel.onDraftChange("@kasia Odpowiedź")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals("@kasia Odpowiedź", repo.commentCalls.single().content)
    }

    @Test
    fun theParentAndTheMentionOfAReplySurviveARestart() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = fixture(loggedInSession(dispatcher), handle).viewModel
        first.reply("r1", "kasia", requireLogin, depth = 1, threadRootId = "top")
        advanceUntilIdle()

        val reborn = fixture(loggedInSession(dispatcher), handle).viewModel
        advanceUntilIdle()
        assertEquals(ReplyTarget("r1", "kasia", parentId = "top", mention = true), reborn.current.replyTo)
        reborn.onDraftChange("Tak")
        reborn.send(requireLogin)
        advanceUntilIdle()
        assertEquals("top", repo.commentCalls.single().parent)
        assertEquals("@kasia Tak", repo.commentCalls.single().content)
    }

    @Test
    fun theReplyTargetCanBeDismissedAndTheCommentIsThenTopLevel() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        val viewModel = fixture.viewModel
        viewModel.reply("c42", "jan", requireLogin)
        viewModel.clearReply()
        assertNull(viewModel.current.replyTo)
        assertNull(fixture.handle.get<String>(CommentComposerViewModel.KEY_REPLY_ID))
        viewModel.onDraftChange("Na górze")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertNull(repo.commentCalls.single().parent)
    }

    @Test
    fun everyReplyTapAsksTheFieldForTheKeyboardAgain() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        assertEquals(0, viewModel.current.focusRequests)
        viewModel.reply("c1", "a", requireLogin)
        viewModel.reply("c1", "a", requireLogin)
        assertEquals(2, viewModel.current.focusRequests)
    }

    @Test
    fun aFailedReplyKeepsItsTarget() = runTest(dispatcher) {
        repo.results["createComment"] = ApiResult.Err(ApiError.Server(500))
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.reply("c42", "jan", requireLogin)
        viewModel.onDraftChange("Odpowiedź")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals(ReplyTarget("c42", "jan"), viewModel.current.replyTo)
        assertEquals("Odpowiedź", viewModel.current.draft)
    }



    @Test
    fun editingPutsTheCommentInTheBarAndSavesItWithItsParentAndPicturesOnce() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        val viewModel = f.viewModel
        advanceUntilIdle()
        viewModel.onDraftChange("zaczęty nowy")
        viewModel.startEdit("c9", "stary tekst", parent = "c1", imageUuids = listOf("i-1"), onRequireLogin = requireLogin)
        assertEquals("stary tekst", viewModel.current.draft)
        assertEquals(EditTarget("c9", "c1", listOf("i-1"), pl.hejtownik.core.repo.EditableText.of("stary tekst")), viewModel.current.editing)
        viewModel.onDraftChange("poprawiony tekst")
        assertEquals("zaczęty nowy", f.handle.get<String>(CommentComposerViewModel.KEY_DRAFT), "the edit is never saved as a draft")
        viewModel.send(requireLogin)
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf(FakeWriteRepository.EditCall("ala-ma-kota", "c9", "poprawiony tekst", "c1", listOf("i-1"), replaceImages = true)), repo.editCalls, "one request")
        assertEquals(emptyList(), repo.commentCalls, "an edit is not a new comment")
        assertNull(viewModel.current.editing)
        assertEquals("zaczęty nowy", viewModel.current.draft, "the draft of the new comment comes back")
    }

    @Test
    fun cancellingAnEditBringsBackTheDraftAndSendsNothing() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        advanceUntilIdle()
        viewModel.onDraftChange("mój szkic")
        viewModel.startEdit("c9", "stary", null, emptyList(), requireLogin)
        viewModel.cancelEdit()
        advanceUntilIdle()
        assertEquals("mój szkic", viewModel.current.draft)
        assertNull(viewModel.current.editing)
        assertEquals(emptyList(), repo.editCalls)
    }

    @Test
    fun aRefusedEditKeepsTheTextAndSaysWhy() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        advanceUntilIdle()
        repo.results["editComment"] = ApiResult.Err(ApiError.Forbidden)
        viewModel.startEdit("c9", "stary", null, emptyList(), requireLogin)
        viewModel.onDraftChange("nowy")
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals("nowy", viewModel.current.draft)
        assertEquals(pl.hejtownik.android.owncontent.EditProblem.NotAllowed, viewModel.current.editProblem)
        assertFalse(viewModel.current.sending)
        assertEquals(0, loginRequests, "a 403 never ends a session")
        viewModel.onDraftChange("nowy 2")
        assertNull(viewModel.current.editProblem)
    }

    @Test
    fun aGuestCannotStartAnEditAndAReplyIsRefusedWhileEditing() = runTest(dispatcher) {
        val guest = fixture(guestSession(dispatcher)).viewModel
        guest.startEdit("c9", "x", null, emptyList(), requireLogin)
        assertEquals(1, loginRequests)
        assertNull(guest.current.editing)

        val member = fixture(loggedInSession(dispatcher)).viewModel
        advanceUntilIdle()
        member.startEdit("c9", "x", null, emptyList(), requireLogin)
        member.reply("c1", "jan", requireLogin)
        assertNull(member.current.replyTo)
    }

    @Test
    fun aCommentEditPutsTheMentionAndHashtagWrappersBackAndKeepsTheRestByteForByte() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        advanceUntilIdle()
        val stored = "[@ala](/uzytkownik/ala): **tak** [#kot](/tag/kot)\n\n> cytat\n- punkt"
        val source = pl.hejtownik.core.repo.EditableText.of(stored)
        viewModel.startEdit("c9", source.text, null, emptyList(), requireLogin, source)
        assertEquals("@ala: **tak** #kot\n\n> cytat\n- punkt", viewModel.current.draft)
        viewModel.send(requireLogin)
        advanceUntilIdle()
        assertEquals(stored, repo.editCalls.single().content)
    }
}
