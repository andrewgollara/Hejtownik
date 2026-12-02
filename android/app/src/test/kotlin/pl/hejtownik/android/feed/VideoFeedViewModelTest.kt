package pl.hejtownik.android.feed

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostVideo
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class VideoFeedViewModelTest {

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
        prefs: ContentPreferencesSource = ContentPreferencesSource.None,
    ) = VideoFeedViewModel(
        posts = repo,
        sessionManager = session,
        interactions = InteractionHarness(dispatcher, repo, session).interactions,
        strings = TestFeedStrings,
        savedState = SavedStateHandle(),
        contentPreferences = prefs,
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
    )

    private fun film(slug: String, host: String = "cdn.hejto.pl", masked: Boolean = false, nsfw: Boolean = false): Post = testPost(
        slug = slug,
        masked = masked,
        nsfw = nsfw,
        video = PostVideo(
            urls = mapOf("720p" to "https://$host/videos/$slug.mp4", "thumbnail" to "https://$host/videos/$slug.jpg"),
            type = "video",
            uuid = "v-$slug",
        ),
    )

    private fun films(vararg slugs: String) = slugs.map { film(it) }

    private val VideoFeedViewModel.slugs get() = state.value.pages.map { it.slug }

    @Test
    fun askForTheVideosTheWebPageAsksForAndAGuestNeverAsksForNsfw() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = films("a", "b") }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        val query = repo.feedQueries.single()
        assertTrue(query.video)
        assertEquals(FeedSort.Random, query.sort)
        assertEquals(Period.All, query.period)
        assertEquals(10, query.pageSize)
        assertEquals(1, query.page)
        assertEquals(false, query.showNsfw, "the web page sends showNsfw=0 for a guest")
        assertFalse(query.followed || query.favorited || query.homepage)
        assertEquals(listOf("a", "b"), viewModel.slugs)
    }

    @Test
    fun aMembersOwnContentSwitchesDecideAndAnUnsentOneSendsNothing() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = films("a") }
        viewModel(repo, loggedInSession(dispatcher), FakeContentPreferences(ContentPreferences(showNsfw = true, showWarContent = false)))
        advanceUntilIdle()
        val query = repo.feedQueries.single()
        assertEquals(true, query.showNsfw)
        assertEquals(false, query.showWarContent)
        assertNull(query.showControversial)

        val other = FakePostRepository().apply { feedPages[1] = films("a") }
        viewModel(other, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertNull(other.feedQueries.single().showNsfw)
    }

    @Test
    fun aPostWhoseVideoIsNotAFileOnHejtoGetsNoPage() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = listOf(film("a"), film("elsewhere", host = "evil.example"), testPost(slug = "plain"), film("b"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.slugs)
    }

    @Test
    fun aMaskedPostKeepsItsPageUntilTheReveal() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(film("a"), film("m", masked = true, nsfw = true)) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        val masked = viewModel.state.value.pages.single { it.slug == "m" }
        assertTrue(masked.card.maskReason != null)
        assertTrue(masked.card.media.isEmpty(), "nothing of a masked video may reach the screen")
        viewModel.reveal("m")
        advanceUntilIdle()
        assertNull(viewModel.state.value.pages.single { it.slug == "m" }.card.maskReason)
    }

    @Test
    fun soundIsOffUntilThePersonTurnsItOnAndTheChoiceIsKept() = runTest(dispatcher) {
        val viewModel = viewModel(FakePostRepository().apply { feedPages[1] = films("a") }, guestSession(dispatcher))
        advanceUntilIdle()
        assertTrue(viewModel.state.value.muted)
        viewModel.toggleMuted()
        assertFalse(viewModel.state.value.muted)
        viewModel.onPageSettled("a")
        assertFalse(viewModel.state.value.muted, "changing the page never mutes or unmutes")
        viewModel.toggleMuted()
        assertTrue(viewModel.state.value.muted)
    }

    @Test
    fun onlyTheSettledPageIsActive() = runTest(dispatcher) {
        val viewModel = viewModel(FakePostRepository().apply { feedPages[1] = films("a", "b", "c", "d", "e", "f") }, guestSession(dispatcher))
        advanceUntilIdle()
        assertNull(viewModel.state.value.activeSlug)
        viewModel.onPageSettled("a")
        assertEquals("a", viewModel.state.value.activeSlug)
        viewModel.onPageSettled("c")
        assertEquals("c", viewModel.state.value.activeSlug)
    }

    @Test
    fun theNextPageIsAskedForOnlyNearTheEndAndRepeatsAreDropped() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = films("a", "b", "c", "d", "e")
            feedPages[2] = films("e", "f", "g")
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        viewModel.onPageSettled("a")
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size, "far from the end nothing more is fetched")
        viewModel.onPageSettled("c")
        advanceUntilIdle()
        assertEquals(listOf(1, 2), repo.feedQueries.map { it.page })
        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g"), viewModel.slugs, "the random order repeated 'e': shown once")
    }

    @Test
    fun anEmptyFirstPageIsTheEmptyState() = runTest(dispatcher) {
        val viewModel = viewModel(FakePostRepository(), guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, viewModel.state.value.list.loadState)
    }
}
