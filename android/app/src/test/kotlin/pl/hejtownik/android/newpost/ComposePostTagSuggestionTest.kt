package pl.hejtownik.android.newpost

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
import pl.hejtownik.android.feed.FakeTagRepository
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.core.auth.SessionManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposePostTagSuggestionTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val tags = FakeTagRepository().apply { suggestions = listOf("android", "telefon") }
    private val text = "Kupilem nowy telefon z Androidem i jestem zadowolony"

    private class NoPictures : PickedImageReader {
        override suspend fun read(uri: String): ImageReadResult = ImageReadResult.Ok(PickedImage(bytes = ByteArray(3), filename = "p.jpg", mime = "image/jpeg"))
    }

    private fun viewModel(session: SessionManager, handle: SavedStateHandle = SavedStateHandle()): ComposePostViewModel {
        val repo = FakeWriteRepository()
        return ComposePostViewModel(
            posts = repo,
            sessionManager = session,
            interactions = InteractionHarness(dispatcher, repo, session).interactions,
            reader = NoPictures(),
            savedState = handle,
            localSettings = InMemoryLocalSettings(LocalSettings()),
            tags = tags,
        )
    }

    @Test
    fun aRestoredDraftIsNotSentUntilThePersonTypesAgain() = runTest(dispatcher) {
        val handle = SavedStateHandle(mapOf("post_draft_text" to text))
        val vm = viewModel(loggedInSession(dispatcher), handle)
        advanceUntilIdle()
        assertEquals(0, tags.suggestionCalls.size, "nothing was typed on this screen")
        vm.onTextChange("$text !")
        advanceUntilIdle()
        assertEquals(1, tags.suggestionCalls.size)
    }

    @Test
    fun typingShowsTheSuggestionsAfterThePauseAndATagInTheTextHidesItsChip() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.onTextChange(text)
        advanceTimeBy(TagSuggester.DEBOUNCE_MILLIS - 1)
        assertTrue(vm.state.value.tagSuggestions.isEmpty())
        advanceUntilIdle()
        assertEquals(listOf("android", "telefon"), vm.state.value.tagSuggestions)
        vm.onTextChange("$text #android ")
        advanceUntilIdle()
        assertEquals(listOf("telefon"), vm.state.value.tagSuggestions)
        assertEquals(1, tags.suggestionCalls.size, "the new tag is no new text to ask about beyond the one request already made")
    }

    @Test
    fun aLinkPostSendsItsTitleToo() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.onKindChange(PostKind.Link)
        vm.onTitleChange("Nowy telefon z Androidem")
        advanceUntilIdle()
        assertEquals("Nowy telefon z Androidem", tags.suggestionCalls.single().first)
    }

    @Test
    fun aGuestGetsNoSuggestionsAndSendsNothing() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        vm.onTextChange(text)
        advanceUntilIdle()
        assertEquals(0, tags.suggestionCalls.size)
        assertTrue(vm.state.value.tagSuggestions.isEmpty())
    }

    @Test
    fun discardingTheDraftCancelsAndClearsTheChips() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.onTextChange(text)
        advanceUntilIdle()
        vm.onTextChange("$text jeszcze troche")
        vm.discard()
        advanceUntilIdle()
        assertEquals(1, tags.suggestionCalls.size)
        assertTrue(vm.state.value.tagSuggestions.isEmpty())
    }
}
