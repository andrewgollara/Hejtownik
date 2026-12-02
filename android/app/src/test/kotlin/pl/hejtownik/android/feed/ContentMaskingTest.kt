package pl.hejtownik.android.feed

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import androidx.lifecycle.SavedStateHandle
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.core.model.AccountSettings
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ContentMaskingTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun withBlurOnAnNsfwPostIsMaskedAsBefore() {
        assertEquals(MaskReason.Nsfw, maskReasonOf(testPost(nsfw = true)))
        assertEquals(MaskReason.Nsfw, maskReasonOf(testPost(nsfw = true), blurNsfw = true))
    }

    @Test
    fun withBlurOffAnNsfwPostIsNotMaskedForBeingNsfw() {
        assertNull(maskReasonOf(testPost(nsfw = true), blurNsfw = false))
        assertNull(maskReasonOf(testPost(), blurNsfw = false))
    }

    @Test
    fun withBlurOffWarControversialAndHiddenPostsStayMasked() {
        assertEquals(MaskReason.War, maskReasonOf(testPost(warContent = true), blurNsfw = false))
        assertEquals(MaskReason.Controversial, maskReasonOf(testPost(controversial = true), blurNsfw = false))
        assertEquals(MaskReason.Hidden, maskReasonOf(testPost(masked = true), blurNsfw = false))

        assertEquals(MaskReason.War, maskReasonOf(testPost(nsfw = true, warContent = true), blurNsfw = false))
    }

    @Test
    fun aCardOfAnNsfwPostShowsItsExcerptWhenBlurIsOff() {
        val post = testPost(nsfw = true, excerpt = "Treść do przeczytania")
        val masked = post.toFeedItem(TestNow, ZoneId.of("Europe/Warsaw"), TestFeedStrings)
        val open = post.toFeedItem(TestNow, ZoneId.of("Europe/Warsaw"), TestFeedStrings, blurNsfw = false)
        assertEquals("Treści 18+", masked.card.maskReason)
        assertNull(open.card.maskReason)
        assertEquals("Treść do przeczytania", open.card.excerptMarkdown)
    }

    @Test
    fun theFeedUnmasksAndRemasksItsPostsWhenTheSwitchChangesWithoutAskingTheServerAgain() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost(slug = "n", nsfw = true), testPost(slug = "w", warContent = true)) }
        val session = loggedInSession(dispatcher)
        val content = FakeContentPreferences(ContentPreferences.of(AccountSettings(blurNsfw = true)))
        val viewModel = FeedViewModel(
            posts = repo,
            sessionManager = session,
            interactions = InteractionHarness(dispatcher, repo, session).interactions,
            strings = TestFeedStrings,
            savedState = SavedStateHandle(),
            contentPreferences = content,
            zone = { ZoneId.of("Europe/Warsaw") },
        )
        advanceUntilIdle()
        assertEquals(listOf("Treści 18+", "Treści o wojnie"), viewModel.state.value.items.map { it.card.maskReason })

        content.flow.value = ContentPreferences.of(AccountSettings(blurNsfw = false))
        advanceUntilIdle()
        assertEquals(listOf(null, "Treści o wojnie"), viewModel.state.value.items.map { it.card.maskReason })
        assertEquals(1, repo.feedQueries.size, "re-masked from the posts already held, not fetched again")

        content.flow.value = ContentPreferences.of(AccountSettings(blurNsfw = true))
        advanceUntilIdle()
        assertEquals(listOf("Treści 18+", "Treści o wojnie"), viewModel.state.value.items.map { it.card.maskReason })
        assertEquals(1, repo.feedQueries.size)
    }

    @Test
    fun theSavedPostsListFollowsTheSwitchToo() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost(slug = "n", nsfw = true, isFavorited = true)) }
        val session = loggedInSession(dispatcher)
        val content = FakeContentPreferences(ContentPreferences.of(AccountSettings(blurNsfw = true)))
        val viewModel = SavedPostsViewModel(
            posts = repo,
            sessionManager = session,
            interactions = InteractionHarness(dispatcher, repo, session).interactions,
            strings = TestFeedStrings,
            savedState = SavedStateHandle(),
            contentPreferences = content,
            zone = { ZoneId.of("Europe/Warsaw") },
        )
        advanceUntilIdle()
        assertEquals("Treści 18+", viewModel.state.value.shownList.items.single().card.maskReason)
        content.flow.value = ContentPreferences.of(AccountSettings(blurNsfw = false))
        advanceUntilIdle()
        assertNull(viewModel.state.value.shownList.items.single().card.maskReason)
        assertEquals(1, repo.feedQueries.size)
    }

    @Test
    fun aGuestKeepsNsfwPostsMasked() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost(slug = "n", nsfw = true)) }
        val session = guestSession(dispatcher)
        val viewModel = FeedViewModel(
            posts = repo,
            sessionManager = session,
            interactions = InteractionHarness(dispatcher, repo, session).interactions,
            strings = TestFeedStrings,
            savedState = SavedStateHandle(),
            zone = { ZoneId.of("Europe/Warsaw") },
        )
        advanceUntilIdle()
        assertEquals("Treści 18+", viewModel.state.value.items.single().card.maskReason)
    }
}
