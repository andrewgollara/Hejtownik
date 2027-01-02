package pl.hejtownik.android.community

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.feed.FakePostRepository
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.mute.MemoryMuteList
import pl.hejtownik.android.mute.MuteListStore
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class CommunityPostsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val posts = FakePostRepository()
    private val clock = object : Clock {
        override fun now(): Instant = TestNow
    }

    private suspend fun viewModel(handle: SavedStateHandle = SavedStateHandle(), mute: MuteListStore? = null): CommunityPostsViewModel {
        val session = guestSession(dispatcher)
        val harness = InteractionHarness(dispatcher, posts, session)
        return CommunityPostsViewModel(
            slug = "hydepark",
            posts = posts,
            sessionManager = session,
            interactions = harness.interactions,
            strings = TestFeedStrings,
            savedState = handle,
            muteList = mute,
            clock = clock,
            zone = { ZoneId.of("Europe/Warsaw") },
        )
    }

    @Test
    fun theFirstPageIsTheFeedOfThatCommunityNewestFirst() = runTest(dispatcher) {
        posts.feedPages[1] = listOf(testPost(slug = "a"), testPost(slug = "b"))
        val vm = viewModel()
        advanceUntilIdle()
        val query = posts.feedQueries.first()
        assertEquals("hydepark", query.community)
        assertEquals(FeedSort.Newest, query.sort)
        assertEquals(Period.All, query.period, "newest has no window")
        assertEquals(listOf("a", "b"), vm.state.value.list.items.map { it.slug })
    }

    @Test
    fun aRankedSortReloadsWithThePeriodAndIsSaved() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        advanceUntilIdle()
        vm.setSort(FeedSort.Hot)
        advanceUntilIdle()
        val query = posts.feedQueries.last()
        assertEquals(FeedSort.Hot, query.sort)
        assertEquals(Period.Hours24, query.period)
        assertEquals("hydepark", query.community)
        assertEquals(FeedSort.Hot, viewModel(handle).state.value.sort)
        advanceUntilIdle()
    }

    private fun CommunityPostsViewModel.mutedSlugs() = state.value.list.items.filter { it.mutedBy != null }.map { it.slug }

    @Test
    fun aPostThatMatchesTheMuteListIsCollapsedAndCanBeOpenedAndTheChoiceIsSaved() = runTest(dispatcher) {
        posts.feedPages[1] = listOf(testPost(slug = "a", title = "Pijemy kawa", tags = emptyList()), testPost(slug = "b", title = "Herbata", tags = emptyList()))
        val handle = SavedStateHandle()
        val vm = viewModel(handle, MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        assertEquals(listOf("a"), vm.mutedSlugs())
        vm.reveal("a")
        assertEquals(emptyList(), vm.mutedSlugs())
        val saved: List<String>? = handle["community_posts_unmuted"]
        assertEquals(listOf("a"), saved)
        assertEquals(emptyList(), viewModel(handle, MemoryMuteList(listOf("kawa"))).also { advanceUntilIdle() }.mutedSlugs())
    }

    @Test
    fun aListWithoutAMuteListIsNeverFiltered() = runTest(dispatcher) {
        posts.feedPages[1] = listOf(testPost(slug = "a", title = "Pijemy kawa", tags = emptyList()))
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(emptyList(), vm.mutedSlugs())
    }

    @Test
    fun aWholeHiddenPageAsksForThreeMoreAndThenWaitsForTheButton() = runTest(dispatcher) {
        for (page in 1..20) posts.feedPages[page] = listOf(testPost(slug = "p$page", title = "kawa $page", tags = emptyList()))
        val vm = viewModel(mute = MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        assertEquals(4, posts.feedQueries.size)
        assertEquals(true, vm.state.value.list.mutePaused)
        vm.continueAfterMute()
        advanceUntilIdle()
        assertEquals(8, posts.feedQueries.size)
    }

    @Test
    fun aHiddenPostLeavesTheListAndComesBackWithTheUndo() = runTest(dispatcher) {
        posts.feedPages[1] = listOf(testPost(slug = "a", tags = emptyList()), testPost(slug = "b", tags = emptyList()))
        val mute = MemoryMuteList()
        val vm = viewModel(mute = mute)
        advanceUntilIdle()
        vm.hidePost("a")
        assertEquals(listOf("b"), vm.state.value.list.items.map { it.slug })
        assertEquals(listOf("a"), mute.hidden.value)
        advanceUntilIdle()
        mute.unhide("a")
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), vm.state.value.list.items.map { it.slug })
    }
}
