package pl.hejtownik.android.profile

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.detail.testComment
import pl.hejtownik.android.feed.FakePostRepository
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.CommentPost
import pl.hejtownik.core.repo.ProfileOrder
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val appScope = CoroutineScope(dispatcher + SupervisorJob())

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        appScope.cancel()
    }

    private val posts = FakePostRepository()
    private val users = FakeUserRepository()
    private val viewer = ViewerStore()
    private val clock = object : Clock {
        override fun now(): Instant = TestNow
    }

    private lateinit var harness: InteractionHarness

    private fun viewModel(
        target: ProfileTarget = ProfileTarget.User("kasia"),
        session: SessionManager,
        handle: SavedStateHandle = SavedStateHandle(),
    ): ProfileViewModel {
        harness = InteractionHarness(dispatcher, posts, session)
        return ProfileViewModel(
            target = target,
            users = users,
            posts = posts,
            sessionManager = session,
            viewer = viewer,
            interactions = harness.interactions,
            runner = InteractionRunner({ session.state.value is SessionState.LoggedIn }, appScope, harness.messages),
            messages = harness.messages,
            strings = TestFeedStrings,
            savedState = handle,
            clock = clock,
            zone = { ZoneId.of("Europe/Warsaw") },
        )
    }

    private fun postsOf(vararg slugs: String) = slugs.map { testPost(slug = it, authorName = "kasia") }

    private fun commentUnder(uuid: String, slug: String, excerpt: String? = "Wpis $slug", title: String? = "Tytuł $slug"): Comment =
        testComment(uuid, content = "Komentarz $uuid").copy(post = CommentPost(slug = slug, title = title, excerpt = excerpt), postSlug = slug)

    @Test
    fun theProfileStartsOnThePostsNewestFirstAndAsksForNothingElse() = runTest(dispatcher) {
        posts.feedPages[1] = postsOf("a")
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()

        assertEquals(ProfileView.Posts, vm.state.value.view)
        assertEquals(ProfileOrder.Newest, vm.state.value.order)
        assertEquals(1, posts.feedQueries.size)
        assertEquals(listOf("kasia"), posts.feedQueries.single().users)
        assertEquals(emptyList(), posts.userCommentCalls)
    }

    @Test
    fun theCommentedPostsAreAskedForOnlyWhenChosenAndWithoutTheUsersFilter() = runTest(dispatcher) {
        posts.feedPages[1] = postsOf("a")
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()

        posts.feedPages[1] = postsOf("x", "y")
        vm.selectView(ProfileView.CommentedPosts)
        assertEquals(FeedLoadState.Initial, vm.state.value.commentedList.loadState)
        advanceUntilIdle()

        val query = posts.feedQueries.last()
        assertEquals("kasia", query.commentedBy)
        assertEquals(emptyList(), query.users)
        assertEquals(listOf("x", "y"), vm.state.value.commentedList.items.map { it.slug })
        assertEquals(listOf("x", "y"), vm.state.value.shownList.items.map { it.slug })
        assertEquals(listOf("a"), vm.state.value.list.items.map { it.slug })
    }

    @Test
    fun theLikedPostsAskForLikedBy() = runTest(dispatcher) {
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.LikedPosts)
        advanceUntilIdle()
        assertEquals("kasia", posts.feedQueries.last().likedBy)
        assertEquals(FeedLoadState.Empty, vm.state.value.likedList.loadState)
    }

    @Test
    fun switchingBackToAViewAlreadyLoadedAsksForNothing() = runTest(dispatcher) {
        posts.feedPages[1] = postsOf("a")
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.CommentedPosts)
        advanceUntilIdle()
        val asked = posts.feedQueries.size

        vm.selectView(ProfileView.Posts)
        vm.selectView(ProfileView.CommentedPosts)
        advanceUntilIdle()
        assertEquals(asked, posts.feedQueries.size)
    }

    @Test
    fun theCommentsShowTheirPostAndSkipDeletedOnes() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(
            commentUnder("c1", "post-1"),
            commentUnder("c2", "post-2", excerpt = null, title = "Tytuł dwa"),
            commentUnder("c3", "post-3").copy(status = "deleted"),
        )
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()

        assertEquals(listOf("kasia:1:Newest"), posts.userCommentCalls)
        val items = vm.state.value.comments.items
        assertEquals(listOf("c1", "c2"), items.map { it.id })
        assertEquals(listOf("post-1", "post-2"), items.map { it.postSlug })
        assertEquals(listOf("Wpis post-1", "Tytuł dwa"), items.map { it.postLabel })
        assertEquals(FeedLoadState.Content, vm.state.value.comments.loadState)
    }

    @Test
    fun noCommentsIsTheEmptyStateAndAFailureIsAnErrorThatRetryClears() = runTest(dispatcher) {
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, vm.state.value.comments.loadState)

        posts.userCommentsFailure = ApiError.Server(503)
        vm.refresh()
        advanceUntilIdle()

        assertEquals(FeedLoadState.Error(FeedError.Server), vm.state.value.comments.loadState)

        posts.userCommentsFailure = null
        posts.userCommentPages[1] = listOf(commentUnder("c1", "post-1"))
        vm.retry()
        advanceUntilIdle()
        assertEquals(listOf("c1"), vm.state.value.comments.items.map { it.id })
    }

    @Test
    fun theCommentsPageInAndStopAtTheLastPage() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(commentUnder("c1", "p1"))
        posts.userCommentPages[2] = listOf(commentUnder("c2", "p2"), commentUnder("c1", "p1"))
        posts.lastCommentPage = 2
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()
        assertEquals(false, vm.state.value.comments.endReached)

        vm.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("c1", "c2"), vm.state.value.comments.items.map { it.id })
        assertTrue(vm.state.value.comments.endReached)
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("kasia:1:Newest", "kasia:2:Newest"), posts.userCommentCalls)
    }

    @Test
    fun aFailedNextPageKeepsTheListAndRetryAsksForThatPageAgain() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(commentUnder("c1", "p1"))
        posts.lastCommentPage = 3
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()

        posts.userCommentsFailure = ApiError.Network(java.io.IOException("timeout"))
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(FeedError.Network, vm.state.value.comments.appendError)
        assertEquals(listOf("c1"), vm.state.value.comments.items.map { it.id })

        posts.userCommentsFailure = null
        posts.userCommentPages[2] = listOf(commentUnder("c2", "p2"))
        vm.retry()
        advanceUntilIdle()
        assertEquals(listOf("c1", "c2"), vm.state.value.comments.items.map { it.id })
    }

    @Test
    fun pullToRefreshOfTheCommentsKeepsThemOnScreenUntilTheNewPageArrives() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(commentUnder("c1", "p1"))
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()

        posts.userCommentsGate = CompletableDeferred()
        posts.userCommentPages[1] = listOf(commentUnder("c9", "p9"))
        vm.refresh()
        runCurrent()
        assertTrue(vm.state.value.comments.refreshing)
        assertEquals(listOf("c1"), vm.state.value.comments.items.map { it.id })

        posts.userCommentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(false, vm.state.value.comments.refreshing)
        assertEquals(listOf("c9"), vm.state.value.comments.items.map { it.id })
    }

    @Test
    fun theOldestOrderReloadsTheViewOnScreenFromTheStart() = runTest(dispatcher) {
        posts.feedPages[1] = postsOf("a")
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()

        vm.selectOrder(ProfileOrder.Oldest)
        advanceUntilIdle()
        assertEquals(ProfileOrder.Oldest, vm.state.value.order)
        assertTrue(posts.feedQueries.last().oldestFirst)
        assertEquals(1, posts.feedQueries.last().page)
        assertEquals(2, posts.feedQueries.size)
    }

    @Test
    fun anOrderChosenOnOneViewAppliesToTheOthersWhenTheyAreOpened() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(commentUnder("c1", "p1"))
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()
        vm.selectOrder(ProfileOrder.Oldest)
        advanceUntilIdle()
        assertEquals(listOf("kasia:1:Newest", "kasia:1:Oldest"), posts.userCommentCalls)

        assertEquals(1, posts.feedQueries.size)
        vm.selectView(ProfileView.Posts)
        advanceUntilIdle()
        assertEquals(2, posts.feedQueries.size)
        assertTrue(posts.feedQueries.last().oldestFirst)
    }

    @Test
    fun choosingTheOrderAlreadyChosenAsksForNothing() = runTest(dispatcher) {
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectOrder(ProfileOrder.Newest)
        advanceUntilIdle()
        assertEquals(1, posts.feedQueries.size)
    }

    @Test
    fun theChosenViewAndOrderSurviveTheViewModelBeingRebuilt() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(commentUnder("c1", "p1"))
        val handle = SavedStateHandle()
        val first = viewModel(session = guestSession(dispatcher), handle = handle)
        advanceUntilIdle()
        first.selectView(ProfileView.Comments)
        first.selectOrder(ProfileOrder.Oldest)
        advanceUntilIdle()

        posts.feedQueries.clear()
        posts.userCommentCalls.clear()
        val second = viewModel(session = guestSession(dispatcher), handle = handle)
        advanceUntilIdle()
        assertEquals(ProfileView.Comments, second.state.value.view)
        assertEquals(ProfileOrder.Oldest, second.state.value.order)

        assertEquals(emptyList(), posts.feedQueries)
        assertEquals(listOf("kasia:1:Oldest"), posts.userCommentCalls)
    }

    @Test
    fun aSavedNameThatIsNotAViewIsIgnored() = runTest(dispatcher) {
        val handle = SavedStateHandle(mapOf("profile_view" to "Nonsense", "profile_order" to "Sideways"))
        val vm = viewModel(session = guestSession(dispatcher), handle = handle)
        advanceUntilIdle()
        assertEquals(ProfileView.Posts, vm.state.value.view)
        assertEquals(ProfileOrder.Newest, vm.state.value.order)
    }

    @Test
    fun theOwnProfileOffersTheSameViewsForTheNameTheAccountGives() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        posts.userCommentPages[1] = listOf(commentUnder("c1", "p1"))
        val vm = viewModel(target = ProfileTarget.Own, session = loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()
        assertEquals(listOf("kasia:1:Newest"), posts.userCommentCalls)
        assertEquals(listOf("c1"), vm.state.value.comments.items.map { it.id })
    }

    @Test
    fun theOwnCommentsAreForgottenWhenTheAccountLeaves() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        posts.userCommentPages[1] = listOf(commentUnder("c1", "p1"))
        val session = loggedInSession(dispatcher)
        val vm = viewModel(target = ProfileTarget.Own, session = session)
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.comments.items.size)

        session.logout()
        advanceUntilIdle()
        assertEquals(emptyList(), vm.state.value.comments.items)
        assertIs<ProfileHeaderState.Loading>(vm.state.value.header)
    }

    @Test
    fun likingACommentIsShownAtOnceAndSentForThePostItIsUnder() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(commentUnder("c1", "post-7"))
        val vm = viewModel(session = loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()

        vm.toggleCommentLike("c1", wantsLiked = true) {}
        runCurrent()
        assertTrue(vm.state.value.comments.items.single().comment.liked)
        advanceUntilIdle()
        assertEquals(listOf("likeComment:post-7:c1"), posts.likeCalls)
    }

    @Test
    fun aRefusedCommentLikeIsPutBack() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(commentUnder("c1", "post-7").copy(numLikes = 4))
        val vm = viewModel(session = loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()

        posts.likeResult = ApiResult.Err(ApiError.Server(500))
        posts.likeGate = CompletableDeferred()
        vm.toggleCommentLike("c1", wantsLiked = true) {}
        runCurrent()
        assertTrue(vm.state.value.comments.items.single().comment.liked)
        assertEquals(5, vm.state.value.comments.items.single().comment.likeCount)
        posts.likeGate!!.complete(Unit)
        advanceUntilIdle()
        val comment = vm.state.value.comments.items.single().comment
        assertEquals(false, comment.liked)
        assertEquals(4, comment.likeCount)
    }

    @Test
    fun aGuestsCommentLikeOpensTheLoginAndChangesNothing() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(commentUnder("c1", "post-7"))
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()
        var logins = 0
        vm.toggleCommentLike("c1", wantsLiked = true) { logins++ }
        advanceUntilIdle()
        assertEquals(1, logins)
        assertEquals(false, vm.state.value.comments.items.single().comment.liked)
        assertEquals(emptyList(), posts.likeCalls)
    }

    @Test
    fun theAnswerToTheOldOrderNeverReachesTheCommentsAfterTheOrderChanged() = runTest(dispatcher) {
        posts.userCommentPages[1] = listOf(commentUnder("old", "p1"))
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        posts.userCommentsGate = CompletableDeferred()
        vm.selectView(ProfileView.Comments)
        runCurrent()

        posts.userCommentPages[1] = listOf(commentUnder("new", "p1"))
        vm.selectOrder(ProfileOrder.Oldest)
        runCurrent()
        assertEquals(listOf("kasia:1:Newest", "kasia:1:Oldest"), posts.userCommentCalls)
        posts.userCommentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("new"), vm.state.value.comments.items.map { it.id })
    }

    @Test
    fun theAnswerToTheOldOrderNeverReachesThePostsAfterTheOrderChanged() = runTest(dispatcher) {
        posts.feedPages[1] = postsOf("old")
        posts.gate = CompletableDeferred()
        val vm = viewModel(session = guestSession(dispatcher))
        runCurrent()
        posts.feedPages[1] = postsOf("new")
        vm.selectOrder(ProfileOrder.Oldest)
        runCurrent()
        posts.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("new"), vm.state.value.list.items.map { it.slug })
    }

    @Test
    fun switchingToAnotherViewAndBackBeforeTheAnswerAsksOnlyOnce() = runTest(dispatcher) {
        posts.feedPages[1] = postsOf("a")
        posts.userCommentPages[1] = listOf(commentUnder("c1", "p1"))
        val vm = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()

        posts.userCommentsGate = CompletableDeferred()
        vm.selectView(ProfileView.Comments)
        vm.selectView(ProfileView.Posts)
        vm.selectView(ProfileView.Comments)
        runCurrent()
        assertEquals(1, posts.userCommentCalls.size)
        assertEquals(1, posts.feedQueries.size)

        posts.userCommentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("c1"), vm.state.value.comments.items.map { it.id })
        assertEquals(listOf("a"), vm.state.value.list.items.map { it.slug })
    }

    @Test
    fun aCommentTheViewerDeletedLeavesTheCommentsOnScreen() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        posts.userCommentPages[1] = listOf(commentUnder("c1", "p1"), commentUnder("c2", "p1"))
        val vm = viewModel(target = ProfileTarget.Own, session = loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.Comments)
        advanceUntilIdle()

        posts.userCommentPages[1] = listOf(commentUnder("c2", "p1"))
        harness.interactions.onOwnContentChanged("p1", OwnChange.CommentDeleted)
        advanceUntilIdle()
        assertEquals(listOf("c2"), vm.state.value.comments.items.map { it.id })
    }

    @Test
    fun anEditedPostRefreshesThePostsAndTheOtherViewsAreAskedAgainWhenShown() = runTest(dispatcher) {
        posts.feedPages[1] = postsOf("a")
        val vm = viewModel(session = loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.selectView(ProfileView.CommentedPosts)
        advanceUntilIdle()
        vm.selectView(ProfileView.Posts)
        advanceUntilIdle()
        val asked = posts.feedQueries.size

        posts.feedPages[1] = postsOf("a2")
        harness.interactions.onOwnContentChanged("a", OwnChange.PostEdited)
        advanceUntilIdle()
        assertEquals(listOf("a2"), vm.state.value.list.items.map { it.slug })
        assertEquals(asked + 1, posts.feedQueries.size)

        vm.selectView(ProfileView.CommentedPosts)
        advanceUntilIdle()
        assertEquals(asked + 2, posts.feedQueries.size)
    }
}
