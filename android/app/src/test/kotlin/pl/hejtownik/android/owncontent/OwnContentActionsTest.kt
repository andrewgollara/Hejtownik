package pl.hejtownik.android.owncontent

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.repo.NewPost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class OwnContentActionsTest {

    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeWriteRepository()
    private var logins = 0
    private val requireLogin: () -> Unit = { logins++ }

    private val now = Instant.parse("2026-11-29T12:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = now
    }

    private class Fixture(val actions: OwnContentActions, val harness: InteractionHarness)

    private suspend fun fixture(
        session: SessionManager,
        post: Post? = testPost("moj", content = "stary tekst", contentPlain = "stary tekst", tags = emptyList(), createdAt = Instant.parse("2026-11-29T11:30:00Z")),
    ): Fixture {
        val harness = InteractionHarness(dispatcher, repo, session)
        val actions = OwnContentActions("moj", repo, session, harness.interactions, CoroutineScope(dispatcher + SupervisorJob()), rawPost = { post }, clock = clock)
        return Fixture(actions, harness)
    }

    @Test
    fun nothingIsSentUntilTheDeleteIsConfirmed() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        f.actions.askDelete(DeleteTarget.ThePost, requireLogin)
        advanceUntilIdle()
        assertEquals(DeleteTarget.ThePost, f.actions.state.value.confirmDelete)
        assertEquals(emptyList(), repo.calls, "asking is not deleting")
        f.actions.cancelDelete()
        f.actions.confirmDelete(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls, "a cancelled question cannot be confirmed")
    }

    @Test
    fun confirmingDeletesThePostOnceAndLeavesTheScreen() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        val gate = CompletableDeferred<Unit>()
        repo.gates["deletePost"] = gate
        f.actions.askDelete(DeleteTarget.ThePost, requireLogin)
        f.actions.confirmDelete(requireLogin)
        f.actions.confirmDelete(requireLogin)
        advanceUntilIdle()
        assertTrue(f.actions.state.value.deleting)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("deletePost:moj"), repo.calls, "the double tap sent one request")
        assertTrue(f.actions.state.value.postGone, "the screen is told to leave by state, not by a callback that could pop another screen")
        assertNull(f.actions.state.value.confirmDelete)
        assertFalse(f.actions.state.value.deleting)
    }

    @Test
    fun deletingACommentSendsItsUuidAndTellsTheScreens() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        val seen = mutableListOf<OwnChange>()
        backgroundScope.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) { f.harness.interactions.ownContentChanged.collect { seen += it.change } }
        advanceUntilIdle()
        f.actions.askDelete(DeleteTarget.TheComment("c-7"), requireLogin)
        f.actions.confirmDelete(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf("deleteComment:moj:c-7"), repo.calls)
        assertEquals(SnackbarText.OwnContentChanged(OwnChange.CommentDeleted, "moj"), f.harness.messages.current.value?.text)
        assertEquals(listOf(OwnChange.CommentDeleted), seen)
        assertFalse(f.actions.state.value.postGone, "deleting a comment keeps the post screen")
    }

    @Test
    fun aGuestIsSentToTheLoginAndNothingIsAsked() = runTest(dispatcher) {
        val f = fixture(guestSession(dispatcher))
        f.actions.askDelete(DeleteTarget.ThePost, requireLogin)
        f.actions.startEditPost(requireLogin)
        advanceUntilIdle()
        assertEquals(2, logins)
        assertNull(f.actions.state.value.confirmDelete)
        assertNull(f.actions.state.value.postEdit)
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun aRefusedDeleteSaysWhyAndKeepsThePost() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        repo.results["deletePost"] = ApiResult.Err(ApiError.Forbidden)
        f.actions.askDelete(DeleteTarget.ThePost, requireLogin)
        f.actions.confirmDelete(requireLogin)
        advanceUntilIdle()
        assertFalse(f.actions.state.value.postGone)
        assertEquals(0, logins, "a 403 never ends a session")
        assertEquals(SnackbarText.WriteFailed(WriteKind.DeletePost, FailureReason.Forbidden, "moj"), f.harness.messages.current.value?.text)
    }

    @Test
    fun aPostThatIsAlreadyGoneCountsAsDeleted() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        repo.results["deletePost"] = ApiResult.Err(ApiError.NotFound)
        f.actions.askDelete(DeleteTarget.ThePost, requireLogin)
        f.actions.confirmDelete(requireLogin)
        advanceUntilIdle()
        assertTrue(f.actions.state.value.postGone)
    }

    @Test
    fun aRejectedSessionOnDeleteGoesToTheLoginWithoutAMessage() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        repo.results["deletePost"] = ApiResult.Err(ApiError.Unauthorized)
        f.actions.askDelete(DeleteTarget.ThePost, requireLogin)
        f.actions.confirmDelete(requireLogin)
        advanceUntilIdle()
        assertEquals(1, logins)
        assertFalse(f.actions.state.value.postGone)
        assertNull(f.harness.messages.current.value)
    }

    @Test
    fun theEditSheetStartsFromThePlainTextAndSavesTheWholeFormBodyOnce() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        f.actions.startEditPost(requireLogin)
        assertEquals("stary tekst", f.actions.state.value.postEdit?.text)
        f.actions.onEditText("  nowy tekst  ")
        f.actions.saveEdit(requireLogin)
        f.actions.saveEdit(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf<Pair<String, NewPost>>("moj" to NewPost.Discussion("hydepark", "nowy tekst")), repo.editedPosts, "one request, trimmed text, the community kept")
        assertNull(f.actions.state.value.postEdit)
    }

    @Test
    fun aLinkPostEditsItsTitleToo() = runTest(dispatcher) {
        val post = testPost("moj", title = "Tytuł", contentPlain = "opis", content = "opis", tags = emptyList(), type = pl.hejtownik.core.model.PostType.Link, link = "https://a.pl")
        val f = fixture(loggedInSession(dispatcher), post)
        f.actions.startEditPost(requireLogin)
        f.actions.onEditTitle("Nowy tytuł")
        f.actions.saveEdit(requireLogin)
        advanceUntilIdle()
        assertEquals(NewPost.Link("hydepark", "Nowy tytuł", "https://a.pl", "opis"), repo.editedPosts.single().second)
    }

    @Test
    fun aBlankTextCannotBeSaved() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        f.actions.startEditPost(requireLogin)
        f.actions.onEditText("   ")
        assertFalse(f.actions.state.value.postEdit!!.canSave)
        f.actions.saveEdit(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.editedPosts)
    }

    @Test
    fun aRefusedEditKeepsTheSheetAndNamesTheProblem() = runTest(dispatcher) {
        val f = fixture(loggedInSession(dispatcher))
        for ((error, problem) in listOf<Pair<ApiError, EditProblem>>(
            ApiError.Forbidden to EditProblem.NotAllowed,
            ApiError.NotFound to EditProblem.Gone,
            ApiError.Network(java.io.IOException()) to EditProblem.Network,
        )) {
            repo.results["editPost"] = ApiResult.Err(error)
            f.actions.startEditPost(requireLogin)
            f.actions.saveEdit(requireLogin)
            advanceUntilIdle()
            val sheet = assertNotNull(f.actions.state.value.postEdit)
            assertEquals(problem, sheet.problem)
            assertFalse(sheet.saving)
            f.actions.cancelEdit()
        }
        assertEquals(0, logins, "403 and 404 never reach the login")
    }

    @Test
    fun editIsOfferedOnlyInsideTheWindowAndForPostsTheAppCanRewrite() = runTest(dispatcher) {
        val recent = fixture(loggedInSession(dispatcher))
        recent.actions.refreshEditable(emptyList())
        assertTrue(recent.actions.state.value.postEditable)

        val old = fixture(loggedInSession(dispatcher), testPost("moj", createdAt = now - 61.minutes))
        old.actions.refreshEditable(emptyList())
        assertFalse(old.actions.state.value.postEditable, "after 60 minutes the web client offers no edit either")

        val offer = fixture(loggedInSession(dispatcher), testPost("moj", type = pl.hejtownik.core.model.PostType.Offer, createdAt = now - 1.minutes))
        offer.actions.refreshEditable(emptyList())
        assertFalse(offer.actions.state.value.postEditable)
    }

    private val markdown = "Hej [@ala](/uzytkownik/ala), **ważne**: [link](https://a.pl/x)\n\n- jeden\n- dwa\n\n> cytat\n\n`kod` [\\#kot](https://www.hejto.pl/tag/kot)"

    @Test
    fun theSheetStartsFromTheStoredMarkdownWithOnlyTheWrappersShownAsTyped() = runTest(dispatcher) {
        val post = testPost("moj", content = markdown, contentPlain = "Hej @ala, ważne: link jeden dwa cytat kod #kot", createdAt = Instant.parse("2026-11-29T11:30:00Z"))
        val f = fixture(loggedInSession(dispatcher), post)
        f.actions.startEditPost(requireLogin)
        assertEquals("Hej @ala, **ważne**: [link](https://a.pl/x)\n\n- jeden\n- dwa\n\n> cytat\n\n`kod` #kot", f.actions.state.value.postEdit?.text)
    }

    @Test
    fun savingWithoutAChangeSendsTheStoredTextAgain() = runTest(dispatcher) {
        val post = testPost("moj", content = markdown, contentPlain = "plain", tags = listOf("kot"), createdAt = Instant.parse("2026-11-29T11:30:00Z"))
        val f = fixture(loggedInSession(dispatcher), post)
        f.actions.startEditPost(requireLogin)
        f.actions.saveEdit(requireLogin)
        advanceUntilIdle()
        assertEquals(markdown, (repo.editedPosts.single().second as NewPost.Discussion).content, "byte for byte, links, list, bold, quote, code, mention and hashtag")
    }

    @Test
    fun anEditedTextKeepsTheWrappersOfWhatIsStillThere() = runTest(dispatcher) {
        val post = testPost("moj", content = "[@ala](/uzytkownik/ala) pisze o [#kot](/tag/kot)", tags = listOf("kot"), createdAt = Instant.parse("2026-11-29T11:30:00Z"))
        val f = fixture(loggedInSession(dispatcher), post)
        f.actions.startEditPost(requireLogin)
        f.actions.onEditText("@ala pisze o #kot i **mocno** #pies")
        f.actions.saveEdit(requireLogin)
        advanceUntilIdle()
        assertEquals("[@ala](/uzytkownik/ala) pisze o [#kot](/tag/kot) i **mocno** #pies", (repo.editedPosts.single().second as NewPost.Discussion).content)
    }

    @Test
    fun aTagThePostHadButTheTextNoLongerNamesIsAppendedSoItSurvives() = runTest(dispatcher) {
        val post = testPost("moj", content = "tekst o [#kot](/tag/kot)", tags = listOf("kot", "pies"), createdAt = Instant.parse("2026-11-29T11:30:00Z"))
        val f = fixture(loggedInSession(dispatcher), post)
        f.actions.startEditPost(requireLogin)
        f.actions.onEditText("tekst bez tagów")
        f.actions.saveEdit(requireLogin)
        advanceUntilIdle()
        assertEquals("tekst bez tagów\n\n[#kot](/tag/kot) [#pies](/tag/pies)", (repo.editedPosts.single().second as NewPost.Discussion).content)
    }
}
