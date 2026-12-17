package pl.hejtownik.android.detail

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.feed.ContentPreferences
import pl.hejtownik.android.feed.FakeContentPreferences
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Post
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SimilarPostsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val clock = object : Clock {
        override fun now(): Instant = TestNow
    }

    private fun viewModel(
        repo: FakeDetailRepository,
        session: SessionManager,
        prefs: FakeContentPreferences = FakeContentPreferences(ContentPreferences()),
        blocked: BlockedUsersStore = BlockedUsersStore(),
    ) = SimilarPostsViewModel(
        slug = "this-post",
        posts = repo,
        sessionManager = session,
        contentPreferences = prefs,
        strings = TestFeedStrings,
        blocked = blocked,
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
    )

    private fun posts(vararg slugs: String): List<Post> = slugs.map { testPost(slug = it) }

    private val SimilarPostsViewModel.slugs get() = state.value.items.map { it.slug }

    @Test
    fun aGuestGetsTheCarouselAndAsksForNoNsfwLikeTheWebPageAndFilmyDo() = runTest(dispatcher) {
        val repo = FakeDetailRepository().apply { similarResult = ApiResult.Ok(posts("a", "b")) }
        val vm = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), vm.slugs)
        assertEquals(listOf(listOf<Any?>("this-post", false, null, null)), repo.similarCalls)
        val card = vm.state.value.items.first()
        assertEquals("Tytuł a", card.title)
        assertEquals("Hydepark", card.communityName)
        assertEquals(3, card.likeCount)
    }

    @Test
    fun aCardWithoutATitleShowsTheStartOfItsTextWithEmojiInsteadOfShortcodes() = runTest(dispatcher) {
        val text = ":large_green_circle: Ala ma kota i psa oraz chomika"
        val repo = FakeDetailRepository().apply { similarResult = ApiResult.Ok(listOf(testPost(slug = "a", title = "\uD83D\uDFE2 Ala ma kota i psa", excerpt = text, content = text))) }
        val vm = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals("\uD83D\uDFE2 Ala ma kota i psa oraz chomika", vm.state.value.items.single().title)
    }

    @Test
    fun theAccountsContentSwitchesAreSentAndApplied() = runTest(dispatcher) {
        val repo = FakeDetailRepository().apply {
            similarResult = ApiResult.Ok(
                listOf(testPost(slug = "ok"), testPost(slug = "n", nsfw = true), testPost(slug = "c", controversial = true), testPost(slug = "w", warContent = true)),
            )
        }
        val vm = viewModel(repo, loggedInSession(dispatcher), FakeContentPreferences(ContentPreferences(showNsfw = false, showControversial = false, showWarContent = false)))
        advanceUntilIdle()
        assertEquals(listOf(listOf<Any?>("this-post", false, false, false)), repo.similarCalls)
        assertEquals(listOf("ok"), vm.slugs, "the filters are also applied to what came back")
    }

    @Test
    fun postsThatWouldBeMaskedMaskedOnesBlockedAuthorsAndThePostItselfAreNotShown() = runTest(dispatcher) {
        val blocked = BlockedUsersStore().apply { set("zly", true) }
        val repo = FakeDetailRepository().apply {
            similarResult = ApiResult.Ok(
                listOf(
                    testPost(slug = "ok"),
                    testPost(slug = "m", masked = true),
                    testPost(slug = "nsfw", nsfw = true),
                    testPost(slug = "by-blocked", authorName = "Zly"),
                    testPost(slug = "this-post"),
                ),
            )
        }
        val vm = viewModel(repo, guestSession(dispatcher), blocked = blocked)
        advanceUntilIdle()
        assertEquals(listOf("ok"), vm.slugs)
    }

    @Test
    fun emptyAndFailedAnswersShowNothingAndNeverAnError() = runTest(dispatcher) {
        val empty = FakeDetailRepository()
        assertTrue(viewModel(empty, guestSession(dispatcher)).also { advanceUntilIdle() }.slugs.isEmpty())
        for (error in listOf(ApiError.NotFound, ApiError.Forbidden, ApiError.Server(500), ApiError.Unauthorized)) {
            val repo = FakeDetailRepository().apply { similarResult = ApiResult.Err(error) }
            assertTrue(viewModel(repo, guestSession(dispatcher)).also { advanceUntilIdle() }.slugs.isEmpty(), "$error")
        }
    }

    @Test
    fun theSwitchOffAsksNothingAndIsFollowedAtOnceBothWays() = runTest(dispatcher) {
        val repo = FakeDetailRepository().apply { similarResult = ApiResult.Ok(posts("a")) }
        val prefs = FakeContentPreferences(ContentPreferences(showSimilarPosts = false))
        val vm = viewModel(repo, loggedInSession(dispatcher), prefs)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.similarCalls, "off: no request")
        assertTrue(vm.slugs.isEmpty())

        prefs.flow.value = ContentPreferences(showSimilarPosts = true)
        advanceUntilIdle()
        assertEquals(listOf("a"), vm.slugs)

        prefs.flow.value = ContentPreferences(showSimilarPosts = false)
        advanceUntilIdle()
        assertTrue(vm.slugs.isEmpty(), "switching it off hides the carousel immediately")
        assertEquals(1, repo.similarCalls.size)
    }

    @Test
    fun nothingIsAskedWhileAMembersSettingsAreStillBeingRead() = runTest(dispatcher) {
        val repo = FakeDetailRepository().apply { similarResult = ApiResult.Ok(posts("a")) }
        val prefs = FakeContentPreferences(ContentPreferences.Loading)
        val vm = viewModel(repo, loggedInSession(dispatcher), prefs)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.similarCalls)
        prefs.flow.value = ContentPreferences(showNsfw = true)
        advanceUntilIdle()
        assertEquals(listOf(listOf<Any?>("this-post", true, null, null)), repo.similarCalls)
        assertEquals(listOf("a"), vm.slugs)
    }

    @Test
    fun atMostSixCardsAreShown() = runTest(dispatcher) {
        val repo = FakeDetailRepository().apply { similarResult = ApiResult.Ok(posts("a", "b", "c", "d", "e", "f", "g", "h")) }
        val vm = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(6, vm.slugs.size)
    }
}
