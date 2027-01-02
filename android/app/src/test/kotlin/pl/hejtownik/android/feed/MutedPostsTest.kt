package pl.hejtownik.android.feed

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.mute.MemoryMuteList
import pl.hejtownik.android.mute.MuteMatch
import pl.hejtownik.android.mute.MuteRules
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.auth.LoginResult
import pl.hejtownik.core.auth.LoginStrategy
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionStore
import pl.hejtownik.core.model.Post
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MutedPostsTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class MemorySecretStore : SecretStore {
        private val values = mutableMapOf<String, String>()
        override suspend fun read(key: String): String? = values[key]
        override suspend fun write(key: String, value: String) { values[key] = value }
        override suspend fun remove(key: String) { values.remove(key) }
    }

    private object NeverLogin : LoginStrategy {
        override suspend fun login(credentials: Credentials): LoginResult = LoginResult.Err(LoginError.FlowChanged("unused"))
    }

    private suspend fun guest(): SessionManager =
        SessionManager(NeverLogin, SessionStore(MemorySecretStore()), workContext = dispatcher).also { it.restore() }

    private suspend fun loggedIn(name: String): SessionManager {
        val store = SessionStore(MemorySecretStore())
        store.saveSession(Session(accessToken = "fake-token", expiresAtEpochMillis = 4_102_444_800_000L, username = name))
        return SessionManager(NeverLogin, store, workContext = dispatcher).also { it.restore() }
    }

    private fun viewModel(
        posts: FakePostRepository,
        session: SessionManager,
        mute: MemoryMuteList?,
        handle: SavedStateHandle = SavedStateHandle(),
    ) = FeedViewModel(
        posts = posts,
        sessionManager = session,
        interactions = InteractionHarness(dispatcher, posts, session).interactions,
        strings = TestFeedStrings,
        savedState = handle,
        zone = { ZoneId.of("Europe/Warsaw") },
        muteList = mute,
    )

    private fun post(slug: String, title: String = "Tytuł $slug", authorName: String = "kasia"): Post =
        testPost(slug = slug, title = title, excerpt = "Treść", tags = emptyList(), authorName = authorName)

    private val FeedViewModel.items get() = state.value.list.items

    private fun FeedViewModel.mutedSlugs() = items.filter { it.mutedBy != null }.map { it.slug }

    @Test
    fun aPostThatMatchesIsMarkedWithTheEntryAndTheOthersAreNot() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "Pijemy kawa"), post("b", "Herbata")) }
        val viewModel = viewModel(repo, guest(), MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        assertEquals(listOf("a"), viewModel.mutedSlugs())
        assertEquals(MuteMatch("kawa", isTag = false), viewModel.items.first().mutedBy)
        assertNull(viewModel.items.last().mutedBy)
    }

    @Test
    fun withoutAMuteListNothingIsMarked() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "Pijemy kawa")) }
        val viewModel = viewModel(repo, guest(), mute = null)
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.mutedSlugs())
    }

    @Test
    fun revealingAMutedPostShowsItAndAnotherPostStaysHidden() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "kawa raz"), post("b", "kawa dwa")) }
        val handle = SavedStateHandle()
        val viewModel = viewModel(repo, guest(), MemoryMuteList(listOf("kawa")), handle)
        advanceUntilIdle()
        viewModel.reveal("a")
        assertEquals(listOf("b"), viewModel.mutedSlugs())
        val saved: List<String>? = handle[FeedViewModel.KEY_UNMUTED]
        assertEquals(listOf("a"), saved)
    }

    @Test
    fun aRevealedPostStaysRevealedAfterARefresh() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "kawa raz")) }
        val viewModel = viewModel(repo, guest(), MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        viewModel.reveal("a")
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.mutedSlugs())
    }

    @Test
    fun theRevealSurvivesProcessDeath() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "kawa raz")) }
        val handle = SavedStateHandle(mapOf(FeedViewModel.KEY_UNMUTED to arrayListOf("a")))
        val viewModel = viewModel(repo, guest(), MemoryMuteList(listOf("kawa")), handle)
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.mutedSlugs())
    }

    @Test
    fun anEntryAddedLaterHidesThePostsAlreadyShownAndRemovingItBringsThemBack() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "kawa raz"), post("b", "herbata")) }
        val mute = MemoryMuteList()
        val viewModel = viewModel(repo, guest(), mute)
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.mutedSlugs())
        mute.add("kawa")
        advanceUntilIdle()
        assertEquals(listOf("a"), viewModel.mutedSlugs())
        mute.clear()
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.mutedSlugs())
        assertEquals(1, repo.feedQueries.size, "no request for any of it")
    }

    @Test
    fun aChangeOfTheListDoesNotFoldThePostsHeldAgain() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "kawa raz"), post("b", "herbata"), post("c", "woda")) }
        val mute = MemoryMuteList(listOf("nic"))
        val viewModel = viewModel(repo, guest(), mute)
        advanceUntilIdle()
        val before = MuteRules.prepared.get()
        mute.add("kawa")
        advanceUntilIdle()
        mute.add("woda")
        advanceUntilIdle()
        mute.remove("kawa")
        advanceUntilIdle()
        assertEquals(before, MuteRules.prepared.get(), "the folded posts are reused")
        assertEquals(listOf("c"), viewModel.mutedSlugs())
    }

    @Test
    fun aRefreshFoldsTheNewPageAgain() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "kawa raz")) }
        val viewModel = viewModel(repo, guest(), MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        repo.feedPages[1] = listOf(post("a", "herbata"))
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.mutedSlugs())
    }

    @Test
    fun theViewersOwnPostsAreNeverHidden() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "kawa raz", authorName = "Kasia"), post("b", "kawa dwa", authorName = "ola")) }
        val viewModel = viewModel(repo, loggedIn("kasia"), MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        assertEquals(listOf("b"), viewModel.mutedSlugs())
    }

    @Test
    fun theSavedViewIsNotFiltered() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("a", "kawa raz", authorName = "ola")) }
        val viewModel = viewModel(repo, loggedIn("kasia"), MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        assertEquals(listOf("a"), viewModel.mutedSlugs())
        viewModel.setView(FeedView.Saved)
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.mutedSlugs())
    }

    @Test
    fun aPageThatIsHiddenWholeAsksForTheNextOneAtMostThreeTimesAndThenStops() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { for (page in 1..10) feedPages[page] = listOf(post("p$page", "kawa $page")) }
        val viewModel = viewModel(repo, guest(), MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        assertEquals(4, repo.feedQueries.size, "the first page and three more")
        assertTrue(viewModel.state.value.list.mutePaused)
        assertEquals(4, viewModel.items.size)

        viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(4, repo.feedQueries.size, "scrolling alone does not start it again")
    }

    @Test
    fun continuingAfterThePauseAsksForThreeMorePagesAtMost() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { for (page in 1..20) feedPages[page] = listOf(post("p$page", "kawa $page")) }
        val viewModel = viewModel(repo, guest(), MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        viewModel.continueAfterMute()
        advanceUntilIdle()
        assertEquals(8, repo.feedQueries.size)
        assertTrue(viewModel.state.value.list.mutePaused)
    }

    @Test
    fun aPageWithAPostToShowEndsTheChain() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = listOf(post("p1", "kawa 1"))
            feedPages[2] = listOf(post("p2", "kawa 2"), post("ok", "herbata"))
        }
        val viewModel = viewModel(repo, guest(), MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        assertEquals(2, repo.feedQueries.size)
        assertFalse(viewModel.state.value.list.mutePaused)
    }

    @Test
    fun aPageThatIsEmptyEndsTheListWithoutAPause() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("p1", "kawa 1")) }
        val viewModel = viewModel(repo, guest(), MemoryMuteList(listOf("kawa")))
        advanceUntilIdle()
        assertEquals(2, repo.feedQueries.size)
        assertTrue(viewModel.state.value.list.endReached)
        assertFalse(viewModel.state.value.list.mutePaused)
    }

    @Test
    fun withoutMutingNoExtraPageIsAsked() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(post("p1", "kawa 1")) }
        val viewModel = viewModel(repo, guest(), mute = null)
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
        assertEquals(1, viewModel.items.size)
    }
}
