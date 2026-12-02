package pl.hejtownik.android.tag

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
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FakePostRepository
import pl.hejtownik.android.feed.FakeTagRepository
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class TagViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val appScope = CoroutineScope(dispatcher + SupervisorJob())

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        appScope.cancel()
    }

    private val posts = FakePostRepository()
    private val tags = FakeTagRepository()
    private var logins = 0

    private val clock = object : Clock {
        override fun now(): Instant = TestNow
    }

    private lateinit var harness: InteractionHarness

    private fun viewModel(
        session: SessionManager,
        name: String = "kotlin",
        handle: SavedStateHandle = SavedStateHandle(),
    ): TagViewModel {
        harness = InteractionHarness(dispatcher, posts, session)
        return TagViewModel(
            name = name,
            tags = tags,
            posts = posts,
            sessionManager = session,
            interactions = harness.interactions,
            runner = InteractionRunner({ session.state.value is SessionState.LoggedIn }, appScope, harness.messages),
            messages = harness.messages,
            strings = TestFeedStrings,
            savedState = handle,
            clock = clock,
            zone = { ZoneId.of("Europe/Warsaw") },
        )
    }

    private val TagViewModel.current get() = state.value

    private fun tag(
        name: String = "kotlin",
        followers: Int = 10,
        postCount: Int = 20,
        followed: Boolean = false,
        blocked: Boolean = false,
    ) = Tag(name = name, numFollows = followers, numPosts = postCount, isFollowed = followed, isBlocked = blocked)

    private fun tagged(vararg slugs: String) = slugs.map { testPost(slug = it, tags = listOf("kotlin")) }

    @Test
    fun theTagLoadsThenItsNewestPosts() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag(followers = 12, postCount = 345))
        posts.feedPages[1] = tagged("a", "b")
        val vm = viewModel(guestSession(dispatcher))
        assertIs<TagHeaderState.Loading>(vm.current.header)
        advanceUntilIdle()

        val header = assertIs<TagHeaderState.Content>(vm.current.header)
        assertEquals(12, header.tag.followers)
        assertEquals(345, header.tag.posts)
        assertEquals(listOf("a", "b"), vm.current.list.items.map { it.slug })
        val query = posts.feedQueries.single()
        assertEquals(listOf("kotlin"), query.tags)
        assertEquals(FeedSort.Newest, query.sort)
        assertEquals(Period.All, query.period)
        assertEquals(20, query.pageSize)
        assertEquals(emptyList(), query.users)
    }

    @Test
    fun anUnknownTagIsNotFoundAndNoPostsAreAskedFor() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher), name = "nieistnieje")
        advanceUntilIdle()
        assertEquals(TagHeaderState.NotFound, vm.current.header)
        assertEquals(emptyList(), posts.feedQueries)
    }

    @Test
    fun aFailureIsAnErrorByTypeAndRetryLoadsTheTagThenThePosts() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Err(ApiError.RateLimited(null))
        posts.feedPages[1] = tagged("a")
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(TagHeaderState.Error(FeedError.RateLimited), vm.current.header)
        assertEquals(emptyList(), posts.feedQueries)

        tags.details["kotlin"] = ApiResult.Ok(tag())
        vm.retry()
        advanceUntilIdle()
        assertIs<TagHeaderState.Content>(vm.current.header)
        assertEquals(listOf("a"), vm.current.list.items.map { it.slug })
    }

    @Test
    fun aTagWithNoPostsIsTheEmptyState() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag(postCount = 0))
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, vm.current.list.loadState)
    }

    @Test
    fun theViewersRelationComesFromTheTag() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag(followed = true, blocked = true))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(RelationState(followed = true, blocked = true), vm.current.relation)
    }

    @Test
    fun followingMovesTheFollowerCountByOneAndUnfollowingBack() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag(followers = 10, followed = false))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(10, vm.current.followers)
        vm.toggleFollow(true) { logins++ }
        assertEquals(11, vm.current.followers, "shown in the tap")
        advanceUntilIdle()
        assertTrue("follow:kotlin" in tags.detailCalls)
        assertEquals(11, vm.current.followers)
        vm.toggleFollow(false) { logins++ }
        advanceUntilIdle()
        assertEquals(10, vm.current.followers)
    }

    @Test
    fun aCountThatAlreadyIncludedTheViewerDropsWhenTheyUnfollow() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag(followers = 10, followed = true))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(10, vm.current.followers)
        vm.toggleFollow(false) { logins++ }
        assertEquals(9, vm.current.followers)
    }

    @Test
    fun aRefusedFollowPutsTheCountBackAndRaisesARetry() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag(followers = 10))
        tags.writeResult = ApiResult.Err(ApiError.Server(500))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.toggleFollow(true) { logins++ }
        advanceUntilIdle()
        assertFalse(vm.current.relation.followed)
        assertEquals(10, vm.current.followers)
        assertEquals(SnackbarText.WriteFailed(WriteKind.FollowTag, FailureReason.Server, "kotlin"), harness.messages.current.value?.text)
    }

    @Test
    fun aGuestWhoTapsFollowOrBlockIsSentToTheLoginAndNothingIsSent() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag())
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.toggleFollow(true) { logins++ }
        vm.toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertEquals(2, logins)
        assertEquals(RelationState(), vm.current.relation)
        assertEquals(listOf("tag:kotlin"), tags.detailCalls)
    }

    @Test
    fun blockingATagIsSentAndAnnounced() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag())
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertTrue(vm.current.relation.blocked)
        assertTrue("block:kotlin" in tags.detailCalls)
        assertIs<SnackbarText.RelationChanged>(harness.messages.current.value?.text)
    }

    @Test
    fun aTapBeforeTheTagIsThereDoesNothing() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag())
        tags.detailGate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        vm.toggleFollow(true) { logins++ }
        assertEquals(RelationState(), vm.current.relation)
        tags.detailGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("tag:kotlin"), tags.detailCalls)
    }

    @Test
    fun aRankedSortReloadsTheFirstPageWithItsPeriod() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag())
        posts.feedPages[1] = tagged("a")
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()

        vm.setSort(FeedSort.Hot)
        advanceUntilIdle()
        val ranked = posts.feedQueries.last()
        assertEquals(FeedSort.Hot, ranked.sort)
        assertEquals(Period.Hours24, ranked.period)
        assertEquals(1, ranked.page)

        vm.setPeriod(Period.Week)
        advanceUntilIdle()
        assertEquals(Period.Week, posts.feedQueries.last().period)

        vm.setSort(FeedSort.Newest)
        advanceUntilIdle()
        assertEquals(Period.All, posts.feedQueries.last().period, "newest never carries a window")
        assertEquals(4, posts.feedQueries.size)
    }

    @Test
    fun theOrderingSurvivesProcessDeathAndAsksForItFromTheStart() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag())
        val handle = SavedStateHandle()
        val before = viewModel(guestSession(dispatcher), handle = handle)
        advanceUntilIdle()
        before.setSort(FeedSort.MostCommented)
        before.setPeriod(Period.Month)
        advanceUntilIdle()

        posts.feedQueries.clear()
        val after = viewModel(guestSession(dispatcher), handle = handle)
        assertEquals(FeedSort.MostCommented, after.current.sort)
        assertEquals(Period.Month, after.current.period)
        advanceUntilIdle()
        assertEquals(FeedSort.MostCommented, posts.feedQueries.single().sort)
        assertEquals(Period.Month, posts.feedQueries.single().period)
    }

    @Test
    fun anOrderingChosenBeforeTheTagArrivesIsUsedForTheFirstRequest() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag())
        tags.detailGate = CompletableDeferred()
        val vm = viewModel(guestSession(dispatcher))
        runCurrent()
        vm.setSort(FeedSort.MostLiked)
        runCurrent()
        assertEquals(emptyList(), posts.feedQueries, "no posts before the tag is known")
        tags.detailGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(FeedSort.MostLiked, posts.feedQueries.single().sort)
    }

    @Test
    fun pullToRefreshReloadsTheTagAndTheFirstPageKeepingWhatIsOnScreen() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag(postCount = 1))
        posts.feedPages[1] = tagged("a")
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()

        tags.details["kotlin"] = ApiResult.Ok(tag(postCount = 2))
        posts.feedPages[1] = tagged("n", "a")
        posts.gate = CompletableDeferred()
        vm.refresh()
        runCurrent()
        assertTrue(vm.current.list.refreshing)
        assertEquals(listOf("a"), vm.current.list.items.map { it.slug })
        posts.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, assertIs<TagHeaderState.Content>(vm.current.header).tag.posts)
        assertEquals(listOf("n", "a"), vm.current.list.items.map { it.slug })
    }

    @Test
    fun loggingInReloadsTheTagSoTheViewersFollowAppears() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag(followed = false))
        val session = guestWhoCanLogIn(dispatcher)
        val vm = viewModel(session)
        advanceUntilIdle()
        assertFalse(vm.current.relation.followed)

        tags.details["kotlin"] = ApiResult.Ok(tag(followed = true, followers = 11))
        session.login(FakeCredentials)
        advanceUntilIdle()
        assertTrue(vm.current.relation.followed)
        assertEquals(11, vm.current.followers)
    }

    @Test
    fun aReloadThatFailsLeavesTheTagOnScreen() = runTest(dispatcher) {
        tags.details["kotlin"] = ApiResult.Ok(tag())
        val session = guestWhoCanLogIn(dispatcher)
        val vm = viewModel(session)
        advanceUntilIdle()
        tags.details["kotlin"] = ApiResult.Err(ApiError.Server(500))
        session.login(FakeCredentials)
        advanceUntilIdle()
        assertIs<TagHeaderState.Content>(vm.current.header)
        assertNull(harness.messages.current.value)
    }
}
