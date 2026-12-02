package pl.hejtownik.android.newpost

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.feed.FakeTagRepository
import pl.hejtownik.core.api.ApiError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TagSuggesterTest {

    private val text = "Kupilem nowy telefon z Androidem i jestem zadowolony"

    private class Setup(val suggester: TagSuggester, val repo: FakeTagRepository, val loggedIn: BooleanArray)

    private fun TestScope.setup(loggedIn: Boolean = true): Setup {
        val repo = FakeTagRepository().apply { suggestions = listOf("android", "telefon") }
        val flag = booleanArrayOf(loggedIn)
        return Setup(TagSuggester(this, repo) { flag[0] }, repo, flag)
    }

    @Test
    fun nothingIsSentWhileTheTypingGoesOnAndOneRequestAfterTheSecond() = runTest {
        val s = setup()
        s.suggester.onDraftChanged("", text, emptySet())
        advanceTimeBy(TagSuggester.DEBOUNCE_MILLIS - 1)
        assertEquals(0, s.repo.suggestionCalls.size, "not on every keystroke")

        s.suggester.onDraftChanged("", "$text!", emptySet())
        advanceTimeBy(TagSuggester.DEBOUNCE_MILLIS - 1)
        assertEquals(0, s.repo.suggestionCalls.size)
        advanceUntilIdle()
        assertEquals(listOf(Triple<String?, String?, Int>(null, "$text!", 5)), s.repo.suggestionCalls)
        assertEquals(listOf("android", "telefon"), s.suggester.suggestions.value)
    }

    @Test
    fun blankOrTooShortTextAsksForNothingAndClearsTheChips() = runTest {
        val s = setup()
        s.suggester.onDraftChanged("", text, emptySet())
        advanceUntilIdle()
        assertEquals(2, s.suggester.suggestions.value.size)
        for (short in listOf("", "   \n ", "krotki")) {
            s.suggester.onDraftChanged("", short, emptySet())
            advanceUntilIdle()
            assertTrue(s.suggester.suggestions.value.isEmpty(), "'$short'")
        }
        assertEquals(1, s.repo.suggestionCalls.size, "the short drafts sent nothing")
    }

    @Test
    fun aGuestIsNeverAsked() = runTest {
        val s = setup(loggedIn = false)
        s.suggester.onDraftChanged("", text, emptySet())
        advanceUntilIdle()
        assertEquals(0, s.repo.suggestionCalls.size)
    }

    @Test
    fun unchangedTextIsNotAskedAgain() = runTest {
        val s = setup()
        s.suggester.onDraftChanged("", text, emptySet())
        advanceUntilIdle()
        s.suggester.onDraftChanged("", text, emptySet())
        s.suggester.onDraftChanged("", "$text ", emptySet())
        advanceUntilIdle()
        assertEquals(1, s.repo.suggestionCalls.size, "the same text (a trailing space is no change) is not sent twice")
        assertEquals(listOf("android", "telefon"), s.suggester.suggestions.value, "and the chips stay")
    }

    @Test
    fun chosenTagsAreNotOfferedAndTheLimitOfTagsHidesTheChips() = runTest {
        val s = setup()
        s.suggester.onDraftChanged("", text, setOf("android"))
        advanceUntilIdle()
        assertEquals(listOf("telefon"), s.suggester.suggestions.value)

        s.suggester.onDraftChanged("", text, setOf("android", "telefon"))
        assertTrue(s.suggester.suggestions.value.isEmpty())

        val many = (1..TagSuggester.MAX_TAGS_PER_POST).map { "t$it" }.toSet()
        s.suggester.onDraftChanged("", "$text jeszcze", many)
        advanceUntilIdle()
        assertTrue(s.suggester.suggestions.value.isEmpty())
        assertEquals(1, s.repo.suggestionCalls.size)
    }

    @Test
    fun theTitleOfALinkPostIsSentToo() = runTest {
        val s = setup()
        s.suggester.onDraftChanged("Nowy telefon z Androidem", "", emptySet())
        advanceUntilIdle()
        assertEquals(listOf(Triple<String?, String?, Int>("Nowy telefon z Androidem", null, 5)), s.repo.suggestionCalls)
    }

    @Test
    fun goingBackToTheTextAlreadyAskedAboutCancelsThePendingRequestForTheEditedText() = runTest {
        val s = setup()
        s.suggester.onDraftChanged("", text, emptySet())
        advanceUntilIdle()
        s.suggester.onDraftChanged("", "$text dalej", emptySet())
        advanceTimeBy(TagSuggester.DEBOUNCE_MILLIS / 2)
        s.suggester.onDraftChanged("", text, emptySet())
        advanceUntilIdle()
        assertEquals(1, s.repo.suggestionCalls.size, "the edit that was undone is not sent")
    }

    @Test
    fun aFailureAndAnEmptyAnswerAreSilent() = runTest {
        val s = setup()
        s.repo.suggestionFailure = ApiError.Server(500)
        s.suggester.onDraftChanged("", text, emptySet())
        advanceUntilIdle()
        assertTrue(s.suggester.suggestions.value.isEmpty())
        s.repo.suggestionFailure = null
        s.repo.suggestions = emptyList()
        s.suggester.onDraftChanged("", "$text jeszcze troche", emptySet())
        advanceUntilIdle()
        assertTrue(s.suggester.suggestions.value.isEmpty())
        assertEquals(2, s.repo.suggestionCalls.size)
    }

    @Test
    fun aRequestInFlightIsCancelledWhenTheTextChangesAgainAndItsAnswerNeverLands() = runTest {
        val s = setup()
        val gate = CompletableDeferred<Unit>()
        s.repo.suggestionGate = gate
        s.suggester.onDraftChanged("", text, emptySet())
        advanceTimeBy(TagSuggester.DEBOUNCE_MILLIS + 1)
        assertEquals(1, s.repo.suggestionCalls.size)
        s.repo.suggestions = listOf("nowe")
        s.suggester.onDraftChanged("", "$text a teraz inaczej", emptySet())
        s.repo.suggestionGate = null
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("nowe"), s.suggester.suggestions.value, "only the answer to the last text counts")
    }

    @Test
    fun clearCancelsEverythingAndAScreenThatClosesStopsTheRequest() = runTest {
        val s = setup()
        s.suggester.onDraftChanged("", text, emptySet())
        advanceUntilIdle()
        s.suggester.onDraftChanged("", "$text jeszcze troche", emptySet())
        s.suggester.clear()
        advanceUntilIdle()
        assertEquals(1, s.repo.suggestionCalls.size, "the pending request was cancelled")
        assertTrue(s.suggester.suggestions.value.isEmpty())
    }

    @Test
    fun aRateLimitBacksOffAndDoesNotRetryInALoop() = runTest {
        val s = setup()
        s.repo.suggestionFailure = ApiError.RateLimited(null)
        s.suggester.onDraftChanged("", text, emptySet())
        advanceTimeBy(TagSuggester.DEBOUNCE_MILLIS + 1)
        assertEquals(1, s.repo.suggestionCalls.size)

        s.suggester.onDraftChanged("", "$text dalej", emptySet())
        advanceTimeBy(TagSuggester.DEBOUNCE_MILLIS * 3)
        assertEquals(1, s.repo.suggestionCalls.size)

        s.repo.suggestionFailure = null
        advanceTimeBy(TagSuggester.BACKOFF_MILLIS + 5.seconds.inWholeMilliseconds)
        advanceUntilIdle()
        assertEquals(2, s.repo.suggestionCalls.size)
        assertEquals("$text dalej", s.repo.suggestionCalls.last().second)
    }

    @Test
    fun aSecondRateLimitDoesNotLoopEither() = runTest {
        val s = setup()
        s.repo.suggestionFailure = ApiError.RateLimited(null)
        s.suggester.onDraftChanged("", text, emptySet())
        advanceTimeBy(TagSuggester.DEBOUNCE_MILLIS + 1)
        advanceTimeBy(TagSuggester.BACKOFF_MILLIS * 5)
        assertEquals(1, s.repo.suggestionCalls.size, "nothing changed, so nothing is asked again after the back-off")
    }

    @Test
    fun appendingATagToTheText() {
        assertEquals("#android ", appendTag("", "android"))
        assertEquals("Tekst #android ", appendTag("Tekst", "android"))
        assertEquals("Tekst #android ", appendTag("Tekst ", "android"))
        assertEquals("Tekst\n#android ", appendTag("Tekst\n", "android"))
    }

    @Test
    fun theHashtagsOfATextAreTheTagsChosenSoFar() {
        assertEquals(setOf("android", "kotlin"), hashtagsIn("Hej #Android i #kotlin, a # nie tag; #android".lowercase()))
        assertEquals(emptySet(), hashtagsIn("# Naglowek i zwykly tekst"))
        assertEquals(setOf("ż_ó"), hashtagsIn("#ż_ó!"))
    }
}
