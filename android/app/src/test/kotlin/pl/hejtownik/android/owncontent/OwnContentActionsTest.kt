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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        advanceUntilIdle()
        assertEquals(1, logins)
        assertNull(f.actions.state.value.confirmDelete)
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
}
