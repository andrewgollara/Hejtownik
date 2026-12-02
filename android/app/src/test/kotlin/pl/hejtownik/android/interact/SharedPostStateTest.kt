package pl.hejtownik.android.interact

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.FakeDetailRepository
import pl.hejtownik.android.detail.PostDetailViewModel
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FakePostRepository
import pl.hejtownik.android.feed.FeedViewModel
import pl.hejtownik.android.notifications.FakeNotificationRepository
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.core.api.ApiResult
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SharedPostStateTest {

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
    private val writes = FakeWriteRepository()
    private val feedReads = FakePostRepository().apply { feedPages[1] = listOf(testPost(slug, numLikes = 3, numComments = 2)) }
    private val detailReads = FakeDetailRepository().apply { post = ApiResult.Ok(testPost(slug, numLikes = 3, numComments = 2)) }

    private class Screens(val feed: FeedViewModel, val detail: PostDetailViewModel, val harness: InteractionHarness)

    private suspend fun screens(): Screens {
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, writes, session)
        val feed = FeedViewModel(
            posts = feedReads,
            sessionManager = session,
            interactions = harness.interactions,
            strings = TestFeedStrings,
            savedState = SavedStateHandle(),
        )
        val detail = PostDetailViewModel(
            unreadCount = pl.hejtownik.android.notifications.UnreadCountRefresher(
                pl.hejtownik.android.profile.FakeUserRepository(),
                pl.hejtownik.android.notifications.UnreadNotificationsStore(),
                pl.hejtownik.android.account.ViewerStore(),
            ),
            slug = slug,
            fromNotification = false,
            posts = detailReads,
            applicationScope = kotlinx.coroutines.CoroutineScope(dispatcher + kotlinx.coroutines.SupervisorJob()),
            notifications = FakeNotificationRepository(),
            sessionManager = session,
            interactions = harness.interactions,
            strings = TestFeedStrings,
            savedState = SavedStateHandle(),
        )
        return Screens(feed, detail, harness)
    }

    private val FeedViewModel.card get() = state.value.items.single().card

    private val PostDetailViewModel.post get() = state.value.post!!

    @Test
    fun aHeartTappedOnTheCardIsRedOnThePostScreen() = runTest(dispatcher) {
        val screens = screens()
        advanceUntilIdle()
        screens.feed.toggleLike(slug, wantsLiked = true) {}
        advanceUntilIdle()
        assertTrue(screens.feed.card.liked)
        assertTrue(screens.detail.post.liked)
        assertEquals(4, screens.detail.post.likeCount)
    }

    @Test
    fun aHeartTappedOnThePostScreenIsRedOnTheCard() = runTest(dispatcher) {
        val screens = screens()
        advanceUntilIdle()
        screens.detail.toggleLike(wantsLiked = true) {}
        advanceUntilIdle()
        assertTrue(screens.feed.card.liked)
        assertEquals(4, screens.feed.card.likeCount)
    }

    @Test
    fun anUnlikeOnTheCardAfterALikeOnThePostScreenLeavesBothUnliked() = runTest(dispatcher) {
        val screens = screens()
        advanceUntilIdle()
        screens.detail.toggleLike(wantsLiked = true) {}
        advanceUntilIdle()
        screens.feed.toggleLike(slug, wantsLiked = false) {}
        advanceUntilIdle()
        assertFalse(screens.feed.card.liked)
        assertFalse(screens.detail.post.liked)
        assertEquals(3, screens.detail.post.likeCount)
        assertEquals(listOf("like:$slug", "unlike:$slug"), writes.calls)
    }

    @Test
    fun aFavoriteAndAFollowAreSharedToo() = runTest(dispatcher) {
        val screens = screens()
        advanceUntilIdle()
        screens.feed.toggleFavorite(slug, wantsFavorited = true) {}
        screens.detail.toggleFollow(wantsFollowed = true) {}
        advanceUntilIdle()
        assertTrue(screens.detail.post.favorited)
        assertTrue(screens.feed.card.followed)
    }

    @Test
    fun aRolledBackLikeIsRolledBackOnBothScreens() = runTest(dispatcher) {
        writes.results["like"] = ApiResult.Err(pl.hejtownik.core.api.ApiError.Server(500))
        val screens = screens()
        advanceUntilIdle()
        screens.feed.toggleLike(slug, wantsLiked = true) {}
        advanceUntilIdle()
        assertFalse(screens.feed.card.liked)
        assertFalse(screens.detail.post.liked)
        assertEquals(3, screens.detail.post.likeCount)
    }

    @Test
    fun aCommentAddedOnThePostScreenCountsOnTheCard() = runTest(dispatcher) {
        val screens = screens()
        advanceUntilIdle()
        screens.harness.interactions.onCommentPosted(slug)
        advanceUntilIdle()
        assertEquals(3, screens.feed.card.commentCount)
    }
}
