package pl.hejtownik.android.interact

import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.detail.unrestoredSession
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PostInteractionsTest {

    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeWriteRepository()
    private val store = PostStateStore()
    private val messages = SnackbarController()
    private var loginRequests = 0
    private val requireLogin: () -> Unit = { loginRequests++ }

    private val appScope = CoroutineScope(dispatcher + SupervisorJob())

    @AfterTest
    fun tearDown() = appScope.cancel()

    private fun interactions(session: SessionManager) = PostInteractions(repo, session, store, messages, appScope)

    private fun seed(vararg posts: pl.hejtownik.core.model.Post) = posts.forEach { store.seed(it, since = store.stamp()) }

    @Test
    fun aLikeShowsInTheStoreAtOnceAndIsSent() = runTest(dispatcher) {
        seed(testPost("a", numLikes = 3))
        val gate = CompletableDeferred<Unit>().also { repo.gates["like"] = it }
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleLike("a", wantsLiked = true, requireLogin)
        assertEquals(PostFlags(liked = true, likeCount = 4, favorited = false, followed = false, commentCount = 2), store.get("a"))
        runCurrent()
        assertEquals(listOf("like:a"), repo.calls)
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(store.get("a")!!.liked)
        assertEquals(0, loginRequests)
        assertNull(messages.current.value)
    }

    @Test
    fun anUnlikeIsAnUnlikeAndTheCountNeverGoesBelowZero() = runTest(dispatcher) {
        seed(testPost("a", isLiked = true, numLikes = 0))
        interactions(loggedInSession(dispatcher)).toggleLike("a", wantsLiked = false, requireLogin)
        advanceUntilIdle()
        assertEquals(listOf("unlike:a"), repo.calls)
        assertEquals(0, store.get("a")!!.likeCount)
        assertFalse(store.get("a")!!.liked)
    }

    @Test
    fun aFailedLikeIsPutBackAndTheFailureOffersToTryAgain() = runTest(dispatcher) {
        seed(testPost("a", numLikes = 3))
        repo.results["like"] = ApiResult.Err(ApiError.Network(IOException("offline")))
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleLike("a", wantsLiked = true, requireLogin)
        advanceUntilIdle()
        assertFalse(store.get("a")!!.liked)
        assertEquals(3, store.get("a")!!.likeCount)
        val shown = messages.current.value!!
        assertEquals(SnackbarText.WriteFailed(WriteKind.Like, FailureReason.Network, "a"), shown.text)

        repo.results.clear()
        messages.performAction(shown)
        advanceUntilIdle()
        assertTrue(store.get("a")!!.liked)
        assertEquals(listOf("like:a", "like:a"), repo.calls)
    }

    @Test
    fun aLikeRefusedBecauseTheSessionEndedGoesToTheLoginAndRollsBackLoudly() = runTest(dispatcher) {
        seed(testPost("a", numLikes = 3))
        repo.results["like"] = ApiResult.Err(ApiError.Unauthorized)
        interactions(loggedInSession(dispatcher)).toggleLike("a", wantsLiked = true, requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertFalse(store.get("a")!!.liked, "the screen tells the truth about what the server holds")
        assertNull(messages.current.value, "no failure message: the login screen is the explanation")
    }

    @Test
    fun aGuestIsSentToTheLoginAndNothingChangesOrIsSent() = runTest(dispatcher) {
        seed(testPost("a", numLikes = 3))
        val before = store.get("a")
        interactions(guestSession(dispatcher)).toggleLike("a", wantsLiked = true, requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals(emptyList(), repo.calls)
        assertEquals(before, store.get("a"))
    }

    @Test
    fun theSessionIsCheckedAtTheMomentOfTheTapNotWhenTheScreenWasOpened() = runTest(dispatcher) {
        seed(testPost("a"))
        val session = guestWhoCanLogIn(dispatcher)
        val interactions = interactions(session)
        interactions.toggleLike("a", wantsLiked = true, requireLogin)
        assertEquals(1, loginRequests)
        session.login(FakeCredentials)
        interactions.toggleLike("a", wantsLiked = true, requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals(listOf("like:a"), repo.calls)
    }

    @Test
    fun likingWhatTheServerAlreadyHasLikedKeepsTheHeart() = runTest(dispatcher) {
        seed(testPost("a", numLikes = 3))
        repo.results["like"] = ApiResult.Err(ApiError.Conflict)
        interactions(loggedInSession(dispatcher)).toggleLike("a", wantsLiked = true, requireLogin)
        advanceUntilIdle()
        assertTrue(store.get("a")!!.liked)
        assertNull(messages.current.value)
    }

    @Test
    fun unlikingWhatTheServerSaysIsNotLikedKeepsItUnliked() = runTest(dispatcher) {
        seed(testPost("a", isLiked = true, numLikes = 3))
        repo.results["unlike"] = ApiResult.Err(ApiError.NotFound)
        interactions(loggedInSession(dispatcher)).toggleLike("a", wantsLiked = false, requireLogin)
        advanceUntilIdle()
        assertFalse(store.get("a")!!.liked)
        assertNull(messages.current.value)
    }

    @Test
    fun aSecondTapWhileTheFirstIsInFlightIsIgnored() = runTest(dispatcher) {
        seed(testPost("a"))
        val gate = CompletableDeferred<Unit>().also { repo.gates["like"] = it }
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleLike("a", wantsLiked = true, requireLogin)
        runCurrent()
        interactions.toggleLike("a", wantsLiked = false, requireLogin)
        runCurrent()
        assertEquals(listOf("like:a"), repo.calls)
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(store.get("a")!!.liked)
    }

    @Test
    fun aPostWhoseAuthorSwitchedLikesOffCannotBeLiked() = runTest(dispatcher) {
        seed(testPost("a", likesEnabled = false))
        interactions(loggedInSession(dispatcher)).toggleLike("a", wantsLiked = true, requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls)
        assertFalse(store.get("a")!!.liked)
        assertEquals(0, loginRequests)
    }

    @Test
    fun aGuestTapRightAfterTheStoreWasClearedStillGoesToTheLogin() = runTest(dispatcher) {

        val interactions = interactions(guestSession(dispatcher))
        assertNull(store.get("a"))
        interactions.toggleLike("a", wantsLiked = true, requireLogin)
        interactions.toggleFavorite("a", wantsFavorited = true, requireLogin)
        interactions.toggleFollow("a", wantsFollowed = true, requireLogin)
        advanceUntilIdle()
        assertEquals(3, loginRequests)
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun aMemberTapOnAPostNobodyHasShownDoesNothingAtAll() = runTest(dispatcher) {
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleFavorite("ghost", wantsFavorited = true, requireLogin)
        interactions.toggleFollow("ghost", wantsFollowed = true, requireLogin)
        advanceUntilIdle()
        assertEquals(0, loginRequests)
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun aPostNobodyHasShownIsNotLiked() = runTest(dispatcher) {
        interactions(loggedInSession(dispatcher)).toggleLike("ghost", wantsLiked = true, requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun aRollbackLeavesAnAnswerThatArrivedMeanwhileAlone() = runTest(dispatcher) {
        seed(testPost("a", numLikes = 3))
        val gate = CompletableDeferred<Unit>().also { repo.gates["like"] = it }
        repo.results["like"] = ApiResult.Err(ApiError.Server(500))
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleLike("a", wantsLiked = true, requireLogin)
        runCurrent()

        store.update("a") { it.copy(liked = false, likeCount = 9) }
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(9, store.get("a")!!.likeCount, "the rollback only undoes its own change")
    }

    @Test
    fun aFavoriteIsSentAndAnnouncedWithAnUndoThatIsTheInverseWriteExactlyOnce() = runTest(dispatcher) {
        seed(testPost("a"))
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleFavorite("a", wantsFavorited = true, requireLogin)
        assertTrue(store.get("a")!!.favorited)
        advanceUntilIdle()
        assertEquals(listOf("favorite:a"), repo.calls)
        val shown = messages.current.value!!
        assertEquals(SnackbarText.FavoriteChanged(added = true, slug = "a"), shown.text)
        assertEquals(SnackbarActionLabel.Undo, shown.action!!.label)

        messages.performAction(shown)
        messages.performAction(shown)
        advanceUntilIdle()
        assertEquals(listOf("favorite:a", "unfavorite:a"), repo.calls, "undo is one inverse write, however often it is tapped")
        assertFalse(store.get("a")!!.favorited)
        assertNull(messages.current.value, "the undo itself is not announced again")
    }

    @Test
    fun removingAFavoriteIsAnnouncedToo() = runTest(dispatcher) {
        seed(testPost("a", isFavorited = true))
        interactions(loggedInSession(dispatcher)).toggleFavorite("a", wantsFavorited = false, requireLogin)
        advanceUntilIdle()
        assertEquals(listOf("unfavorite:a"), repo.calls)
        assertEquals(SnackbarText.FavoriteChanged(added = false, slug = "a"), messages.current.value!!.text)
    }

    @Test
    fun aFailedFavoriteIsPutBackAndOnlyTheFailureIsShown() = runTest(dispatcher) {
        seed(testPost("a"))
        repo.results["favorite"] = ApiResult.Err(ApiError.Server(503))
        interactions(loggedInSession(dispatcher)).toggleFavorite("a", wantsFavorited = true, requireLogin)
        advanceUntilIdle()
        assertFalse(store.get("a")!!.favorited)
        assertEquals(SnackbarText.WriteFailed(WriteKind.Favorite, FailureReason.Server, "a"), messages.current.value!!.text)
    }

    @Test
    fun aGuestWhoFavoritesIsSentToTheLogin() = runTest(dispatcher) {
        seed(testPost("a"))
        interactions(guestSession(dispatcher)).toggleFavorite("a", wantsFavorited = true, requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals(emptyList(), repo.calls)
        assertFalse(store.get("a")!!.favorited)
    }

    @Test
    fun aPostWithFavoritesSwitchedOffCannotBeFavorited() = runTest(dispatcher) {
        seed(testPost("a", favoritesEnabled = false))
        interactions(loggedInSession(dispatcher)).toggleFavorite("a", wantsFavorited = true, requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls)
        assertFalse(store.get("a")!!.favorited)
    }

    @Test
    fun aFollowIsSentAnnouncedAndUndoneLikeAFavorite() = runTest(dispatcher) {
        seed(testPost("a"))
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleFollow("a", wantsFollowed = true, requireLogin)
        advanceUntilIdle()
        assertTrue(store.get("a")!!.followed)
        val shown = messages.current.value!!
        assertEquals(SnackbarText.FollowChanged(added = true, slug = "a"), shown.text)
        messages.performAction(shown)
        advanceUntilIdle()
        assertEquals(listOf("follow:a", "unfollow:a"), repo.calls)
        assertFalse(store.get("a")!!.followed)
    }

    @Test
    fun favoritingAndFollowingTheSamePostAreIndependentWrites() = runTest(dispatcher) {
        seed(testPost("a"))
        val gate = CompletableDeferred<Unit>().also { repo.gates["favorite"] = it }
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleFavorite("a", wantsFavorited = true, requireLogin)
        interactions.toggleFollow("a", wantsFollowed = true, requireLogin)
        runCurrent()
        assertEquals(setOf("favorite:a", "follow:a"), repo.calls.toSet())
        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun aCommentLikeAppliesAndRollsBackThroughTheScreensOwnTree() = runTest(dispatcher) {
        repo.results["likeComment"] = ApiResult.Err(ApiError.Server(500))
        val interactions = interactions(loggedInSession(dispatcher))
        var liked = false
        interactions.toggleCommentLike(
            slug = "a",
            commentId = "c1",
            wantsLiked = true,
            apply = { liked = true; true },
            rollback = { liked = false },
            onRequireLogin = requireLogin,
        )
        assertTrue(liked)
        advanceUntilIdle()
        assertFalse(liked)
        assertEquals(listOf("likeComment:a:c1"), repo.calls)
        assertEquals(SnackbarText.WriteFailed(WriteKind.CommentLike, FailureReason.Server, "c1"), messages.current.value!!.text)
    }

    @Test
    fun anUnlikeOfACommentUsesTheUnlikeEndpoint() = runTest(dispatcher) {
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleCommentLike("a", "c1", wantsLiked = false, apply = { true }, rollback = {}, onRequireLogin = requireLogin)
        advanceUntilIdle()
        assertEquals(listOf("unlikeComment:a:c1"), repo.calls)
    }

    @Test
    fun aGuestWhoLikesACommentIsSentToTheLogin() = runTest(dispatcher) {
        var applied = false
        interactions(guestSession(dispatcher)).toggleCommentLike("a", "c1", true, apply = { applied = true; true }, rollback = {}, onRequireLogin = requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertFalse(applied)
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun theSameCommentCannotBeToggledTwiceAtOnceButAnotherCan() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>().also { repo.gates["likeComment"] = it }
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.toggleCommentLike("a", "c1", true, apply = { true }, rollback = {}, onRequireLogin = requireLogin)
        interactions.toggleCommentLike("a", "c1", true, apply = { true }, rollback = {}, onRequireLogin = requireLogin)
        interactions.toggleCommentLike("a", "c2", true, apply = { true }, rollback = {}, onRequireLogin = requireLogin)
        runCurrent()
        assertEquals(listOf("likeComment:a:c1", "likeComment:a:c2"), repo.calls)
        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun theStoreIsClearedWhenSomeoneLogsIn() = runTest(dispatcher) {
        seed(testPost("a"))
        val session = guestWhoCanLogIn(dispatcher)
        interactions(session)
        runCurrent()
        assertNotNull(store.get("a"))
        session.login(FakeCredentials)
        runCurrent()
        assertNull(store.get("a"), "the guest's flags are not the member's")
    }

    @Test
    fun theStoreIsClearedWhenTheMemberLogsOut() = runTest(dispatcher) {
        seed(testPost("a", isLiked = true))
        val session = loggedInSession(dispatcher)
        interactions(session)
        runCurrent()
        session.logout()
        runCurrent()
        assertNull(store.get("a"))
    }

    @Test
    fun theSessionBeingRestoredAtStartupClearsNothing() = runTest(dispatcher) {
        seed(testPost("a"))
        val session = unrestoredSession(dispatcher)
        interactions(session)
        runCurrent()
        session.restore()
        runCurrent()
        assertNotNull(store.get("a"))
    }

    @Test
    fun aPostedCommentCountsInTheStoreAndIsAnnouncedToTheScreens() = runTest(dispatcher) {
        seed(testPost("a", numComments = 2))
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.commentPosted.test {
            interactions.onCommentPosted("a")
            assertEquals("a", awaitItem())
        }
        assertEquals(3, store.get("a")!!.commentCount)
    }

    @Test
    fun aPublishedPostIsAnnouncedAndCelebratedOnce() = runTest(dispatcher) {
        val interactions = interactions(loggedInSession(dispatcher))
        interactions.postPublished.test {
            interactions.onPostPublished()
            awaitItem()
        }
        assertEquals(SnackbarText.PostPublished, messages.current.value!!.text)
    }
}
