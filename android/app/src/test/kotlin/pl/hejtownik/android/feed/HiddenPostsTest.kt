package pl.hejtownik.android.feed

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.mute.MemoryMuteList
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
import androidx.lifecycle.SavedStateHandle
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HiddenPostsTest {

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

    private class Setup(val viewModel: FeedViewModel, val harness: InteractionHarness, val repo: FakePostRepository)

    private suspend fun loggedIn(name: String): SessionManager {
        val store = SessionStore(MemorySecretStore())
        store.saveSession(Session(accessToken = "fake-token", expiresAtEpochMillis = 4_102_444_800_000L, username = name))
        return SessionManager(NeverLogin, store, workContext = dispatcher).also { it.restore() }
    }

    private suspend fun setup(repo: FakePostRepository, mute: MemoryMuteList?, session: SessionManager? = null): Setup {
        val session = session ?: guest()
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = FeedViewModel(
            posts = repo,
            sessionManager = session,
            interactions = harness.interactions,
            strings = TestFeedStrings,
            savedState = SavedStateHandle(),
            zone = { ZoneId.of("Europe/Warsaw") },
            muteList = mute,
        )
        return Setup(viewModel, harness, repo)
    }

    private fun aPost(slug: String, title: String = "Tytuł $slug"): Post =
        testPost(slug = slug, title = title, excerpt = "Treść", tags = emptyList())

    private val Setup.slugs get() = viewModel.state.value.list.items.map { it.slug }

    @Test
    fun aHiddenPostIsNotInTheListAndTheOthersKeepTheirOrder() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(aPost("a"), aPost("b"), aPost("c")) }
        val s = setup(repo, MemoryMuteList(initialHidden = listOf("b")))
        advanceUntilIdle()
        assertEquals(listOf("a", "c"), s.slugs)
        assertTrue(s.viewModel.state.value.list.items.none { it.mutedBy != null })
    }

    @Test
    fun hidingRemovesTheCardAtOnceAndSaysSoWithAnUndo() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(aPost("a"), aPost("b")) }
        val mute = MemoryMuteList()
        val s = setup(repo, mute)
        advanceUntilIdle()
        s.viewModel.hidePost("a")
        assertEquals(listOf("b"), s.slugs)
        assertEquals(listOf("a"), mute.hidden.value)
        val message = assertNotNull(s.harness.messages.current.value)
        assertEquals(SnackbarText.PostHidden("a"), message.text)
        assertEquals(SnackbarActionLabel.Undo, message.action?.label)
        assertEquals(1, repo.feedQueries.size, "nothing asked from the server")
    }

    @Test
    fun theUndoBringsThePostBackWhereItWas() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(aPost("a"), aPost("b"), aPost("c")) }
        val mute = MemoryMuteList()
        val s = setup(repo, mute)
        advanceUntilIdle()
        s.viewModel.hidePost("b")
        s.harness.messages.performAction(assertNotNull(s.harness.messages.current.value))
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), s.slugs)
        assertEquals(emptyList(), mute.hidden.value)
        assertEquals(1, repo.feedQueries.size)
    }

    @Test
    fun unhidingInTheSettingsBringsThePostBackToo() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(aPost("a"), aPost("b")) }
        val mute = MemoryMuteList(initialHidden = listOf("a"))
        val s = setup(repo, mute)
        advanceUntilIdle()
        assertEquals(listOf("b"), s.slugs)
        mute.unhide("a")
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), s.slugs)
        mute.hide("b")
        advanceUntilIdle()
        assertEquals(listOf("a"), s.slugs)
        mute.clearHidden()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), s.slugs)
    }

    @Test
    fun hidingTheLastPostOfAnEndedListShowsTheEmptyStateAndTheUndoTheListAgain() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = listOf(aPost("a"))
            lastPage = 1
        }
        val s = setup(repo, MemoryMuteList())
        advanceUntilIdle()
        s.viewModel.hidePost("a")
        assertEquals(FeedLoadState.Empty, s.viewModel.state.value.list.loadState)
        s.harness.messages.performAction(assertNotNull(s.harness.messages.current.value))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Content, s.viewModel.state.value.list.loadState)
        assertEquals(listOf("a"), s.slugs)
    }

    @Test
    fun aHiddenPostStaysOutAfterARefreshAndAPostThatReturnsIsNotDuplicated() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(aPost("a"), aPost("b")) }
        val s = setup(repo, MemoryMuteList(initialHidden = listOf("a")))
        advanceUntilIdle()
        s.viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("b"), s.slugs)
    }

    @Test
    fun aPageThatIsHiddenWholeAsksForTheNextOneAndNeverShowsTheEmptyState() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = listOf(aPost("a"))
            feedPages[2] = listOf(aPost("b"), aPost("c"))
        }
        val s = setup(repo, MemoryMuteList(initialHidden = listOf("a", "b")))
        advanceUntilIdle()
        assertEquals(listOf("c"), s.slugs)
        assertEquals(FeedLoadState.Content, s.viewModel.state.value.list.loadState)
        assertFalse(s.viewModel.state.value.list.mutePaused)
    }

    @Test
    fun theSamePassOfThePagesStopsAfterThreeAskedPagesThatAreAllHidden() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { for (page in 1..10) feedPages[page] = listOf(aPost("p$page")) }
        val s = setup(repo, MemoryMuteList(initialHidden = List(10) { "p${it + 1}" }))
        advanceUntilIdle()
        assertEquals(4, repo.feedQueries.size)
        assertTrue(s.viewModel.state.value.list.mutePaused)
    }

    @Test
    fun aMutedWordAndAHiddenPostWorkTogetherOnOneList() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(aPost("a", "kawa"), aPost("b"), aPost("c")) }
        val s = setup(repo, MemoryMuteList(listOf("kawa"), listOf("b")))
        advanceUntilIdle()
        assertEquals(listOf("a", "c"), s.slugs)
        assertEquals(listOf("a"), s.viewModel.state.value.list.items.filter { it.mutedBy != null }.map { it.slug })
    }

    @Test
    fun theSavedViewIsNotFilteredAndOffersNoHide() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(aPost("a"), aPost("b")) }
        val mute = MemoryMuteList(initialHidden = listOf("a"))
        val s = setup(repo, mute, loggedIn("kasia"))
        advanceUntilIdle()
        assertEquals(listOf("b"), s.slugs)
        s.viewModel.setView(FeedView.Saved)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), s.slugs)
        s.viewModel.hidePost("b")
        assertEquals(listOf("a"), mute.hidden.value)
        assertNull(s.harness.messages.current.value)
    }

    @Test
    fun withoutAStoreHidingDoesNothing() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(aPost("a")) }
        val s = setup(repo, null)
        advanceUntilIdle()
        s.viewModel.hidePost("a")
        assertEquals(listOf("a"), s.slugs)
        assertNull(s.harness.messages.current.value)
    }

    @Test
    fun aSlugThatIsNotOnTheListIsNotHidden() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(aPost("a")) }
        val mute = MemoryMuteList()
        val s = setup(repo, mute)
        advanceUntilIdle()
        s.viewModel.hidePost("nie-ma")
        assertEquals(emptyList(), mute.hidden.value)
        assertNull(s.harness.messages.current.value)
    }
}
