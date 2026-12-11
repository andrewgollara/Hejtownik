package pl.hejtownik.android.detail

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import androidx.lifecycle.SavedStateHandle
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.notifications.FakeNotificationRepository
import pl.hejtownik.android.notifications.UnreadCountRefresher
import pl.hejtownik.android.notifications.UnreadNotificationsStore
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.CommentOrder
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class PostDetailFocusCommentTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val slug = "ala-ma-kota"
    private val clock = object : Clock {
        override fun now(): Instant = TestNow
    }
    private val unreadCount = UnreadCountRefresher(FakeUserRepository(), UnreadNotificationsStore().apply { set(5) }, ViewerStore())
    private val notifications = FakeNotificationRepository()

    private fun viewModel(repo: FakeDetailRepository, session: SessionManager, focus: String?) = PostDetailViewModel(
        slug = slug,
        fromNotification = false,
        posts = repo,
        notifications = notifications,
        sessionManager = session,
        interactions = InteractionHarness(dispatcher, repo, session).interactions,
        unreadCount = unreadCount,
        applicationScope = CoroutineScope(dispatcher + SupervisorJob()),
        strings = TestFeedStrings,
        savedState = SavedStateHandle(),
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
        focusComment = focus,
    )

    private fun repoWith(configure: FakeDetailRepository.() -> Unit) = FakeDetailRepository().apply {
        post = ApiResult.Ok(testPost(slug = slug, title = "Ala ma kota"))
        configure()
    }

    private fun commentsOf(vararg ids: String) = ids.map { testComment(it) }.toTypedArray()

    @Test
    fun aCommentOnTheFirstPageIsAnchoredForAGuestToo() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2", "c3")) }
        val vm = viewModel(repo, guestSession(dispatcher), focus = "c2")
        advanceUntilIdle()
        assertEquals("c2", vm.state.value.anchor?.commentId)
        assertEquals(emptyList(), notifications.forPostCalls, "no notifications are asked for: this is not a notification")
    }

    @Test
    fun aReplyInsideAThreadIsAnchored() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("c1", testComment("c1a", testComment("c1a1")))) }
        val vm = viewModel(repo, guestSession(dispatcher), focus = "c1a1")
        advanceUntilIdle()
        assertEquals("c1a1", vm.state.value.anchor?.commentId)
    }

    @Test
    fun aCommentOnALaterPageIsFetchedFirst() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
            serve(CommentOrder.Oldest, 2, *commentsOf("c2"))
            serve(CommentOrder.Oldest, 3, *commentsOf("c3"))
            totalPages = 3
        }
        val vm = viewModel(repo, guestSession(dispatcher), focus = "c3")
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), repo.commentCalls.map { it.page })
        assertEquals("c3", vm.state.value.anchor?.commentId)
    }

    @Test
    fun aCommentThatIsGoneLeavesThePostAsItIs() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
            totalPages = 1
        }
        val vm = viewModel(repo, guestSession(dispatcher), focus = "deleted")
        advanceUntilIdle()
        assertNull(vm.state.value.anchor)
        assertEquals(listOf("c1"), vm.state.value.comments.items.map { it.id })
    }

    @Test
    fun withoutAFocusNothingIsAnchored() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val vm = viewModel(repo, guestSession(dispatcher), focus = null)
        advanceUntilIdle()
        assertNull(vm.state.value.anchor)
    }

    private fun longThread(pages: Int) = repoWith {
        for (n in 1..pages) serve(CommentOrder.Oldest, n, testComment("c$n"))
        totalPages = pages
    }

    @Test
    fun theLastPageWithinTheBudgetIsReached() = runTest(dispatcher) {
        val repo = longThread(40)
        val vm = viewModel(repo, guestSession(dispatcher), focus = "c26")
        advanceUntilIdle()
        assertEquals("c26", vm.state.value.anchor?.commentId)
        assertEquals((1..26).toList(), repo.commentCalls.map { it.page })
    }

    @Test
    fun aCommentBeyondTheBudgetOf25MorePagesIsGivenUp() = runTest(dispatcher) {
        val repo = longThread(40)
        val vm = viewModel(repo, guestSession(dispatcher), focus = "c27")
        advanceUntilIdle()
        assertNull(vm.state.value.anchor)
        assertEquals(26, repo.commentCalls.size, "the first page and 25 more, no further")
    }
}
