package pl.hejtownik.android.feed

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SavedPostsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val clock = object : Clock {
        override fun now(): Instant = TestNow
    }

    private fun viewModel(
        repo: FakePostRepository,
        session: SessionManager,
        handle: SavedStateHandle = SavedStateHandle(),
        harness: InteractionHarness = InteractionHarness(dispatcher, repo, session),
    ) = SavedPostsViewModel(
        posts = repo,
        sessionManager = session,
        interactions = harness.interactions,
        strings = TestFeedStrings,
        savedState = handle,
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
    )

    private fun saved(vararg slugs: String) = slugs.map { testPost(slug = it, isFavorited = true) }

    private val SavedPostsViewModel.current get() = state.value

    private fun SavedPostsViewModel.slugs() = current.shownList.items.map { it.slug }

    @Test
    fun askForTheViewersFavoritesNewestFirstTwentyAtATimeAndNothingElse() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = saved("a", "b") }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        val query = repo.feedQueries.single()
        assertTrue(query.favorited)
        assertEquals(FeedSort.Newest, query.sort)
        assertEquals(Period.All, query.period)
        assertEquals(1, query.page)
        assertEquals(20, query.pageSize)
        assertFalse(query.homepage || query.followed || query.video)
        assertEquals(emptyList(), query.users)
        assertEquals(emptyList(), query.tags)
        assertEquals(listOf("a", "b"), viewModel.slugs())
    }

    @Test
    fun theNextPageIsTheFavoritedQueryToo() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = saved("a")
            feedPages[2] = saved("b")
        }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(listOf(true, true), repo.feedQueries.map { it.favorited })
        assertEquals(listOf(1, 2), repo.feedQueries.map { it.page })
        assertEquals(listOf("a", "b"), viewModel.slugs())
    }

    @Test
    fun aGuestIsAskedToLogInAndNothingIsRequested() = runTest(dispatcher) {

        val repo = FakePostRepository().apply { feedPages[1] = saved("a") }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertTrue(viewModel.current.loginRequired)
        assertEquals(emptyList(), repo.feedQueries)
        assertEquals(FeedLoadState.Empty, viewModel.current.shownList.loadState)
    }

    @Test
    fun loggingInLoadsTheListThenAndLoggingOutEmptiesIt() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = saved("a", "b") }
        val manager = guestWhoCanLogIn(dispatcher)
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.feedQueries)
        manager.login(FakeCredentials)
        advanceUntilIdle()
        assertFalse(viewModel.current.loginRequired)
        assertEquals(listOf("a", "b"), viewModel.slugs())
        val asked = repo.feedQueries.size
        manager.logout()
        advanceUntilIdle()
        assertTrue(viewModel.current.loginRequired)
        assertEquals(emptyList(), viewModel.slugs())
        assertEquals(asked, repo.feedQueries.size)
    }

    @Test
    fun unsavingAPostRemovesItAndCofnijPutsItBackWhereItWas() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = saved("a", "b", "c") }
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        viewModel.toggleFavorite("a", wantsFavorited = false) { error("a member is never sent to the login") }
        assertEquals(listOf("b", "c"), viewModel.slugs())
        advanceUntilIdle()
        assertEquals(listOf("unfavorite:a"), repo.likeCalls)
        assertEquals(SnackbarText.FavoriteChanged(added = false, slug = "a"), harness.messages.current.value!!.text)
        harness.messages.performAction(harness.messages.current.value!!)
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.slugs())
    }

    @Test
    fun anUnsaveTheServerRefusesPutsTheCardBack() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = saved("a", "b")
            likeResult = ApiResult.Err(ApiError.Server(500))
        }
        val session = loggedInSession(dispatcher)
        val viewModel = viewModel(repo, session, harness = InteractionHarness(dispatcher, repo, session))
        advanceUntilIdle()
        viewModel.toggleFavorite("a", wantsFavorited = false) {}
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.slugs(), "the write was refused, so the post is still saved")
    }

    @Test
    fun unsavingTheLastPostShowsTheEmptyState() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = saved("a"); lastPage = 1 }
        val session = loggedInSession(dispatcher)
        val viewModel = viewModel(repo, session, harness = InteractionHarness(dispatcher, repo, session))
        advanceUntilIdle()
        viewModel.toggleFavorite("a", wantsFavorited = false) {}
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, viewModel.current.shownList.loadState)
    }

    @Test
    fun aFailedFirstPageShowsTheErrorAndRetryRecovers() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedFailure = ApiError.Server(503) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedError.Server, assertIs<FeedLoadState.Error>(viewModel.current.shownList.loadState).kind)
        repo.feedFailure = null
        repo.feedPages[1] = saved("a")
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf("a"), viewModel.slugs())
    }

    @Test
    fun pullToRefreshAsksForPageOneAgain() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = saved("a") }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.feedPages[1] = saved("b", "a")
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("b", "a"), viewModel.slugs())
        assertEquals(2, repo.feedQueries.size)
    }

    @Test
    fun theMaskedPostsTheViewerRevealedStayRevealedAcrossProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = FakePostRepository().apply { feedPages[1] = listOf(testPost(slug = "n", nsfw = true, isFavorited = true)) }
        val before = viewModel(first, loggedInSession(dispatcher), handle)
        advanceUntilIdle()
        assertTrue(before.current.shownList.items.single().card.maskReason != null)
        before.reveal("n")
        val second = FakePostRepository().apply { feedPages[1] = listOf(testPost(slug = "n", nsfw = true, isFavorited = true)) }
        val after = viewModel(second, loggedInSession(dispatcher), handle)
        advanceUntilIdle()
        assertEquals(null, after.current.shownList.items.single().card.maskReason)
    }
}
