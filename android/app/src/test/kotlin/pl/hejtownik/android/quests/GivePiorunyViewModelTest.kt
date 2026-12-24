package pl.hejtownik.android.quests

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FakePostRepository
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.InteractionHarness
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class GivePiorunyViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val clock = TestClock()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(posts: FakePostRepository, quests: FakeQuestRepository, session: SessionManager, handle: SavedStateHandle = SavedStateHandle()): GivePiorunyViewModel {
        val harness = InteractionHarness(dispatcher, posts, session)
        return GivePiorunyViewModel(posts, quests, session, harness.interactions, TestFeedStrings, handle, clock = clock, zone = { ZoneId.of("Europe/Warsaw") })
    }

    private fun feed(vararg posts: pl.hejtownik.core.model.Post) = posts.toList()

    private val GivePiorunyViewModel.current get() = state.value

    private fun GivePiorunyViewModel.slugs(own: String? = "kasia") = current.shownList(own).items.map { it.slug }

    @Test
    fun theHotPostsOfTheDayAreAskedForAndTheLikedAndTheOwnOnesAreLeftOut() = runTest(dispatcher) {
        val posts = FakePostRepository().apply {
            feedPages[1] = feed(
                testPost(slug = "a", authorName = "ola"),
                testPost(slug = "liked", authorName = "ola", isLiked = true),
                testPost(slug = "mine", authorName = "kasia"),
                testPost(slug = "b", authorName = "ola"),
            )
        }
        val vm = viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher))
        advanceUntilIdle()
        val query = posts.feedQueries.single()
        assertEquals(FeedSort.Hot, query.sort)
        assertEquals(Period.Hours24, query.period)
        assertEquals(1, query.page)
        assertEquals(listOf("a", "b"), vm.slugs())
    }

    @Test
    fun theNewModeAsksForTheNewestAndStartsOverFromPageOne() = runTest(dispatcher) {
        val posts = FakePostRepository().apply { feedPages[1] = feed(testPost(slug = "a", authorName = "ola")) }
        val handle = SavedStateHandle()
        val vm = viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher), handle)
        advanceUntilIdle()
        vm.setMode(GiveMode.New)
        advanceUntilIdle()
        assertEquals(listOf(FeedSort.Hot, FeedSort.Newest), posts.feedQueries.map { it.sort })
        assertEquals(listOf(1, 1), posts.feedQueries.map { it.page })
        assertEquals(GiveMode.New, viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher), handle).current.mode, "the choice survives process death")
    }

    @Test
    fun aTapIsExactlyOneLikeAndAPostLikedHereStaysInTheList() = runTest(dispatcher) {
        val posts = FakePostRepository().apply { feedPages[1] = feed(testPost(slug = "a", authorName = "ola"), testPost(slug = "b", authorName = "ola")) }
        val vm = viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(emptyList(), posts.likeCalls, "listing likes nothing")
        vm.toggleLike("a", wantsLiked = true) { error("a member is never sent to the login") }
        advanceUntilIdle()
        assertEquals(listOf("like:a"), posts.likeCalls)
        assertEquals(listOf("a", "b"), vm.slugs(), "the liked post stays, showing the piorun")
        assertTrue(vm.current.list.items.first { it.slug == "a" }.card.liked)
    }

    @Test
    fun aSecondTapOnAPostLikedHereDoesNotTakeThePiorunBack() = runTest(dispatcher) {
        val posts = FakePostRepository().apply { feedPages[1] = feed(testPost(slug = "a", authorName = "ola"), testPost(slug = "b", authorName = "ola")) }
        val vm = viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        vm.toggleLike("a", wantsLiked = false) { error("a member is never sent to the login") }
        advanceUntilIdle()
        assertEquals(listOf("like:a"), posts.likeCalls, "no un-like: the button is locked, so is the call")
        assertTrue(vm.current.list.items.first { it.slug == "a" }.card.liked)
    }

    @Test
    fun aRepeatedLikeOfAPostLikedHereSendsNothingMore() = runTest(dispatcher) {
        val posts = FakePostRepository().apply { feedPages[1] = feed(testPost(slug = "a", authorName = "ola")) }
        val vm = viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.toggleLike("a", wantsLiked = true) {}
        vm.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        vm.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        assertEquals(listOf("like:a"), posts.likeCalls, "a double tap or a double delivery is one like")
    }

    @Test
    fun aRowLikedHereIsLockedAndOneNotLikedIsNot() = runTest(dispatcher) {
        val posts = FakePostRepository().apply { feedPages[1] = feed(testPost(slug = "a", authorName = "ola"), testPost(slug = "b", authorName = "ola")) }
        val vm = viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf(false, false), vm.current.shownList("kasia").items.map { it.card.likeLocked })
        vm.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        assertEquals(listOf(true, false), vm.current.shownList("kasia").items.map { it.card.likeLocked })
    }

    @Test
    fun aLikeTheServerRefusedIsNotLockedAndCanBeTriedAgain() = runTest(dispatcher) {
        val posts = FakePostRepository().apply {
            feedPages[1] = feed(testPost(slug = "a", authorName = "ola"))
            likeResult = ApiResult.Err(ApiError.Server(503))
        }
        val vm = viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        val row = vm.current.shownList("kasia").items.single()
        assertEquals(false, row.card.liked, "the optimistic piorun was put back")
        assertEquals(false, row.card.likeLocked, "a piorun that was not given cannot be locked")
        assertEquals(listOf("a"), vm.slugs(), "the row stays where it was")
        posts.likeResult = ApiResult.Ok(Unit)
        vm.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        assertEquals(listOf("like:a", "like:a"), posts.likeCalls, "the second try is allowed")
        assertTrue(vm.current.shownList("kasia").items.single().card.likeLocked)
    }

    @Test
    fun aGuestTapNeverLocksAnything() = runTest(dispatcher) {
        val posts = FakePostRepository().apply { feedPages[1] = feed(testPost(slug = "a", authorName = "ola")) }
        val vm = viewModel(posts, FakeQuestRepository(), guestSession(dispatcher))
        advanceUntilIdle()
        vm.toggleLike("a", wantsLiked = true) {}
        assertEquals(emptySet(), vm.current.likedHere)
    }

    @Test
    fun timePassingNeverLikesAnything() = runTest(dispatcher) {
        val posts = FakePostRepository().apply { feedPages[1] = feed(testPost(slug = "a", authorName = "ola")) }
        val vm = viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.refresh()
        vm.loadNext()
        advanceTimeBy(10 * 60 * 1000L)
        advanceUntilIdle()
        assertEquals(emptyList(), posts.likeCalls)
    }

    @Test
    fun theProgressIsReadOnceAfterThePersonPausesNotAfterEveryTap() = runTest(dispatcher) {
        val posts = FakePostRepository().apply { feedPages[1] = feed(testPost(slug = "a", authorName = "ola"), testPost(slug = "b", authorName = "ola")) }
        val quests = FakeQuestRepository(listOf(userQuest(progress = 7)))
        val vm = viewModel(posts, quests, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(1, quests.lists, "read when the screen opens")
        assertEquals(7, vm.current.quest?.progress)
        vm.toggleLike("a", true) {}
        advanceTimeBy(1_000)
        vm.toggleLike("b", true) {}
        clock.advance(10.seconds)
        quests.items = listOf(userQuest(progress = 9))
        advanceUntilIdle()
        assertEquals(2, quests.lists, "one read for two taps close together")
        assertEquals(9, vm.current.quest?.progress, "the server's number, not a count made here")
    }

    @Test
    fun aGuestIsAskedToLogInAndNothingIsRequested() = runTest(dispatcher) {
        val posts = FakePostRepository().apply { feedPages[1] = feed(testPost(slug = "a", authorName = "ola")) }
        val quests = FakeQuestRepository()
        val vm = viewModel(posts, quests, guestSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.current.loginRequired)
        assertEquals(emptyList(), posts.feedQueries)
        assertEquals(0, quests.lists)
        assertEquals(FeedLoadState.Empty, vm.current.shownList(null).loadState)
        var asked = 0
        vm.toggleLike("a", true) { asked++ }
        advanceUntilIdle()
        assertEquals(1, asked)
        assertEquals(emptyList(), posts.likeCalls)
        assertNull(vm.current.quest)
    }

    @Test
    fun everythingLikedLeavesTheEmptyStateWhenNoPageFollows() = runTest(dispatcher) {
        val posts = FakePostRepository().apply {
            feedPages[1] = feed(testPost(slug = "a", authorName = "ola", isLiked = true))
            lastPage = 1
        }
        val vm = viewModel(posts, FakeQuestRepository(), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, vm.current.shownList("kasia").loadState)
    }
}
