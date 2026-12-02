package pl.hejtownik.android.detail

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.notifications.FakeNotificationRepository
import pl.hejtownik.android.notifications.UnreadCountRefresher
import pl.hejtownik.android.notifications.UnreadNotificationsStore
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.CommentOrder
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class PostDetailUnreadBarTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val slug = "ala-ma-kota"
    private val clock = object : Clock {
        override fun now(): Instant = TestNow
    }
    private val unreadStore = UnreadNotificationsStore().apply { set(5) }
    private val unreadCount = UnreadCountRefresher(FakeUserRepository(), unreadStore, ViewerStore())

    private fun viewModel(
        repo: FakeDetailRepository,
        session: SessionManager,
        notifications: FakeNotificationRepository,
        fromNotification: Boolean = false,
        handle: SavedStateHandle = SavedStateHandle(),
    ) = PostDetailViewModel(
        slug = slug,
        fromNotification = fromNotification,
        posts = repo,
        notifications = notifications,
        sessionManager = session,
        interactions = InteractionHarness(dispatcher, repo, session).interactions,
        unreadCount = unreadCount,
        applicationScope = CoroutineScope(dispatcher + SupervisorJob()),
        strings = TestFeedStrings,
        savedState = handle,
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
    )

    private fun repoWith(configure: FakeDetailRepository.() -> Unit) = FakeDetailRepository().apply {
        post = ApiResult.Ok(testPost(slug = slug, title = "Ala ma kota"))
        configure()
    }

    private fun commentsOf(vararg ids: String) = ids.map { testComment(it) }.toTypedArray()

    private fun notified(vararg uuids: String?) = FakeNotificationRepository().apply { forPostCommentUuids = uuids.toList() }

    private val PostDetailViewModel.bar get() = state.value.unread

    @Test
    fun theBarCountsTheNotificationsThatNameACommentAndOnlyThose() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2", "c3")) }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("c2", null, "c3", "c2"))
        advanceUntilIdle()
        assertEquals(UnreadBarUi(total = 2, remaining = 2, position = 0, canGoBack = false), vm.bar, "a post-level notification has no comment to step to; c2 twice is one step")
    }

    @Test
    fun aGuestAndAPostWithoutNewNotificationsHaveNoBar() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val guest = viewModel(repo, guestSession(dispatcher), notified("c1"))
        val none = viewModel(repo, loggedInSession(dispatcher), notified())
        val onlyPostLevel = viewModel(repo, loggedInSession(dispatcher), notified(null, null))
        advanceUntilIdle()
        assertNull(guest.bar)
        assertNull(none.bar)
        assertNull(onlyPostLevel.bar, "only post-level ones: nothing to step to")
    }

    @Test
    fun nextScrollsToEachCommentInTurnCountsDownAndTheBarGoesWhenNoneIsLeft() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2", "c3")) }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("c3", "c1"))
        advanceUntilIdle()

        vm.nextUnread()
        advanceUntilIdle()
        assertEquals("c3", vm.state.value.anchor?.commentId)
        assertEquals(UnreadBarUi(2, 1, 1, canGoBack = false), vm.bar)

        vm.anchorHandled(vm.state.value.anchor!!.id)
        vm.nextUnread()
        advanceUntilIdle()
        assertEquals("c1", vm.state.value.anchor?.commentId)
        assertNull(vm.bar, "both visited")
    }

    @Test
    fun previousGoesBackToTheStepBeforeAndKeepsTheCount() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2", "c3")) }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("c1", "c2", "c3"))
        advanceUntilIdle()
        vm.nextUnread()
        advanceUntilIdle()
        vm.nextUnread()
        advanceUntilIdle()
        assertEquals(UnreadBarUi(3, 1, 2, canGoBack = true), vm.bar)
        vm.previousUnread()
        advanceUntilIdle()
        assertEquals("c1", vm.state.value.anchor?.commentId)
        assertEquals(UnreadBarUi(3, 1, 1, canGoBack = false), vm.bar, "still one new: going back un-visits nothing")
    }

    @Test
    fun aCommentOnALaterPageIsFetchedBeforeScrolling() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
            serve(CommentOrder.Oldest, 2, *commentsOf("c2"))
            serve(CommentOrder.Oldest, 3, *commentsOf("c3"))
            totalPages = 3
        }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("c3"))
        advanceUntilIdle()
        assertEquals(1, repo.commentCalls.size)
        vm.nextUnread()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), repo.commentCalls.map { it.page })
        assertEquals("c3", vm.state.value.anchor?.commentId)
        assertEquals(listOf("c1", "c2", "c3"), vm.state.value.comments.items.map { it.id })
    }

    @Test
    fun aCommentThatIsNotThereAtTheEndOfTheListIsReportedAndCountsAsVisited() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
            serve(CommentOrder.Oldest, 2, *commentsOf("c2"))
            totalPages = 2
        }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("deleted", "c2"))
        advanceUntilIdle()
        vm.nextUnread()
        advanceUntilIdle()
        assertNull(vm.state.value.anchor, "nothing to scroll to")
        assertEquals(UnreadBarUi(2, 1, 1, canGoBack = false, notFound = true), vm.bar)
        vm.nextUnread()
        advanceUntilIdle()
        assertEquals("c2", vm.state.value.anchor?.commentId, "the walk goes on")
        assertNull(vm.bar)
    }

    @Test
    fun theLastStepNotFoundKeepsTheBarWithItsMessageUntilDismissed() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("deleted"))
        advanceUntilIdle()
        vm.nextUnread()
        advanceUntilIdle()
        assertTrue(vm.bar!!.notFound)
        vm.dismissUnread()
        assertNull(vm.bar)
    }

    @Test
    fun aStepLoadsAtMostFivePagesBeforeGivingUp() = runTest(dispatcher) {
        val repo = repoWith {
            for (page in 1..12) serve(CommentOrder.Oldest, page, *commentsOf("p$page"))
            totalPages = 12
        }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("p12"))
        advanceUntilIdle()
        vm.nextUnread()
        advanceUntilIdle()
        assertEquals((1..6).toList(), repo.commentCalls.map { it.page }, "the first page plus the budget of five")
        assertTrue(vm.bar!!.notFound)
    }

    @Test
    fun aFailedPageChangesNothingAndNothingIsReportedAsMissing() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
            serve(CommentOrder.Oldest, 2, *commentsOf("c2"))
            totalPages = 2
        }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("c2"))
        advanceUntilIdle()
        repo.commentsFailure = ApiError.Server(500)
        vm.nextUnread()
        advanceUntilIdle()
        assertEquals(UnreadBarUi(1, 1, 0, canGoBack = false), vm.bar, "not visited, no 'not found' either")
        assertNull(vm.state.value.anchor)
    }

    @Test
    fun aReplyInsideACollapsedThreadOpensTheThreadFirst() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("c1", testComment("c1a")), testComment("c2")) }
        val handle = SavedStateHandle().apply { set(PostDetailViewModel.KEY_COLLAPSED, arrayListOf("c1")) }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("c1a"), handle = handle)
        advanceUntilIdle()
        assertTrue("c1" in vm.state.value.collapsed)
        vm.nextUnread()
        advanceUntilIdle()
        assertTrue("c1" !in vm.state.value.collapsed)
        assertEquals("c1a", vm.state.value.anchor?.commentId)
    }

    @Test
    fun dismissingHidesTheBarForThisOpenAndStepsNoMore() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("c1", "c2"))
        advanceUntilIdle()
        vm.dismissUnread()
        assertNull(vm.bar)
        vm.nextUnread()
        advanceUntilIdle()
        assertNull(vm.bar)
    }

    @Test
    fun theNotificationThePostWasOpenedFromIsTheFirstStepAlreadyTaken() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2", "c3")) }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("c1", "c2", "c3"), fromNotification = true)
        advanceUntilIdle()
        assertEquals("c1", vm.state.value.anchor?.commentId)
        assertEquals(UnreadBarUi(3, 2, 1, canGoBack = false), vm.bar)
    }

    @Test
    fun steppingWritesNothingTheServerWasToldAtOpenAndNeverAgain() = runTest(dispatcher) {

        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val notifications = notified("c1", "c2")
        val vm = viewModel(repo, loggedInSession(dispatcher), notifications)
        advanceUntilIdle()
        assertEquals(listOf(slug to false), notifications.markPostReadCalls)
        vm.nextUnread()
        advanceUntilIdle()
        vm.nextUnread()
        advanceUntilIdle()
        vm.previousUnread()
        advanceUntilIdle()
        vm.dismissUnread()
        assertEquals(listOf(slug to false), notifications.markPostReadCalls, "stepping sends no write")
        assertEquals(emptyList(), notifications.markReadCalls)
        assertNotNull(vm.state.value.anchor)
    }

    @Test
    fun nothingHappensWhileTheCommentsAreStillLoading() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
            commentsGate = CompletableDeferred()
        }
        val vm = viewModel(repo, loggedInSession(dispatcher), notified("c1"))
        advanceUntilIdle()
        vm.nextUnread()
        advanceUntilIdle()
        assertNull(vm.state.value.anchor)
        repo.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        vm.nextUnread()
        advanceUntilIdle()
        assertEquals("c1", vm.state.value.anchor?.commentId)
    }
}
