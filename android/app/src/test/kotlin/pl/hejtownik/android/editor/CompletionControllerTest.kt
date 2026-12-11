package pl.hejtownik.android.editor

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.feed.FakeTagRepository
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.profile.testUserProfile
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.markup.CompletionKind
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.UserRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class CompletionControllerTest {

    private class ScriptedUsers(private val rest: FakeUserRepository = FakeUserRepository()) : UserRepository by rest {
        val pages = mutableMapOf<String, List<UserProfile>>()
        val calls = mutableListOf<Triple<String, Int, Int>>()
        var failure: ApiError? = null
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun search(query: String, page: Int, pageSize: Int): ApiResult<Page<UserProfile>> {
            calls += Triple(query, page, pageSize)
            val failed = failure
            val items = pages[query].orEmpty()
            gate?.await()
            failed?.let { return ApiResult.Err(it) }
            return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1000, total = 1000 * pageSize, embedded = Embedded(items)))
        }
    }

    private class Setup(val controller: CompletionController, val users: ScriptedUsers, val tags: FakeTagRepository, val known: KnownPeople)

    private val blockedNames = mutableSetOf<String>()

    private fun TestScope.setup(): Setup {
        val users = ScriptedUsers()
        val tags = FakeTagRepository()
        val known = KnownPeople()
        return Setup(CompletionController(this, users, tags, known, isBlocked = { it.lowercase() in blockedNames }), users, tags, known)
    }

    private fun ScriptedUsers.answer(query: String, vararg names: String) {
        pages[query] = names.map { testUserProfile(username = it, rank = "Lider") }
    }

    private fun Setup.type(text: String) = controller.onCaret(text, text.length)

    private val Setup.shown: List<String> get() = controller.state.value.items.map { it.value }

    @Test
    fun aNicknameIsAskedForOnceAfterTheDebounceAndOnlyWithTheQueryWord() = runTest {
        val s = setup()
        s.users.answer("al", "Alicja", "Alan")
        s.type("Hej @al")
        advanceTimeBy(CompletionController.DEBOUNCE_MILLIS - 1)
        assertTrue(s.users.calls.isEmpty(), "not before the pause")
        advanceUntilIdle()
        assertEquals(listOf(Triple("al", 1, 10)), s.users.calls)
        assertEquals(listOf("Alicja", "Alan"), s.shown)
        assertEquals(CompletionKind.Mention, s.controller.state.value.word?.kind)
    }

    @Test
    fun typingOnRestartsTheWaitAndOnlyTheLastWordIsSent() = runTest {
        val s = setup()
        s.users.answer("ala", "Alan")
        s.type("@al")
        advanceTimeBy(200)
        s.type("@ala")
        advanceTimeBy(200)
        assertTrue(s.users.calls.isEmpty())
        advanceUntilIdle()
        assertEquals(listOf("ala"), s.users.calls.map { it.first })
    }

    @Test
    fun aWordUnderTheMinimumLengthAsksForNothingAndOffersNobodyLocally() = runTest {
        val s = setup()
        s.known.note(KnownPerson("Alina"))
        for (text in listOf("@", "@a", "#", "#k")) {
            s.type(text)
            advanceUntilIdle()
        }
        assertTrue(s.users.calls.isEmpty())
        assertTrue(s.tags.calls.isEmpty())
        assertFalse(s.controller.state.value.visible)
    }

    @Test
    fun textThatIsNotATriggerAsksForNothingAndClosesTheList() = runTest {
        val s = setup()
        s.users.answer("al", "Alicja")
        s.type("@al")
        advanceUntilIdle()
        assertTrue(s.controller.state.value.visible)
        s.type("a@bc")
        advanceUntilIdle()
        assertNull(s.controller.state.value.word)
        assertFalse(s.controller.state.value.visible)
        s.controller.onCaret("@al", -1)
        assertNull(s.controller.state.value.word, "a selected range completes nothing")
        assertEquals(1, s.users.calls.size)
    }

    @Test
    fun theSameWordIsNotAskedForTwice() = runTest {
        val s = setup()
        s.users.answer("al", "Alicja")
        s.type("Hej @al")
        advanceUntilIdle()

        s.type("Hej, @al")
        advanceUntilIdle()

        s.type("Hej, @a")
        advanceUntilIdle()
        s.type("Hej, @al")
        advanceUntilIdle()
        assertEquals(1, s.users.calls.size)
        assertEquals(listOf("Alicja"), s.shown)
    }

    @Test
    fun aChangeCancelsTheRequestInFlightAndItsAnswerIsNotShown() = runTest {
        val s = setup()
        s.users.gate = CompletableDeferred()
        s.users.answer("al", "Alicja")
        s.type("@al")
        advanceTimeBy(CompletionController.DEBOUNCE_MILLIS + 1)
        assertEquals(1, s.users.calls.size)
        s.type("@a")
        s.users.gate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(s.shown.isEmpty(), "the answer of a word that is gone is dropped")
    }

    @Test
    fun aTagIsAskedForWithTheNumberOfPostsShown() = runTest {
        val s = setup()
        s.tags.answers["ko" to 1] = listOf(Tag(name = "kot", numPosts = 12487), Tag(name = "koty", numPosts = 30))
        s.type("Lubie #ko")
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, Int>>("ko" to 1), s.tags.calls)
        assertEquals(listOf(CompletionItem.TagItem("kot", 12487), CompletionItem.TagItem("koty", 30)), s.controller.state.value.items)
    }

    @Test
    fun peopleTheAppKnowsComeFirstAtOnceAndWithoutDuplicates() = runTest {
        val s = setup()
        s.known.note(KnownPerson("Alina", avatarUrl = "https://example.invalid/a.jpg", rank = "Tytan"))
        s.users.answer("al", "Alicja", "alina")
        s.type("@al")
        assertEquals(listOf("Alina"), s.shown, "local people show before any request")
        assertTrue(s.users.calls.isEmpty())
        advanceUntilIdle()
        assertEquals(listOf("Alina", "Alicja"), s.shown)
        assertEquals(CompletionItem.Person("Alina", "https://example.invalid/a.jpg", "Tytan"), s.controller.state.value.items.first())
    }

    @Test
    fun aFailureIsSilentAndKeepsTheLocalPeople() = runTest {
        val s = setup()
        s.known.note(KnownPerson("Alina"))
        s.users.failure = ApiError.Server(503)
        s.type("@al")
        advanceUntilIdle()
        assertEquals(listOf("Alina"), s.shown)
        assertEquals(1, s.users.calls.size)
    }

    @Test
    fun tooManyRequestsPauseTheAskingWithoutALoop() = runTest {
        val s = setup()
        s.users.failure = ApiError.RateLimited(null)
        s.type("@al")
        advanceTimeBy(CompletionController.DEBOUNCE_MILLIS + 1)
        assertEquals(1, s.users.calls.size)
        s.users.failure = null
        s.users.answer("alo", "Alojzy")
        s.type("@alo")
        advanceTimeBy(CompletionController.BACKOFF_MILLIS - 1_000)
        assertEquals(1, s.users.calls.size, "paused, and the refused word is not retried by itself")
        s.type("@alo ")
        s.type("@alo")
        advanceTimeBy(CompletionController.DEBOUNCE_MILLIS)
        assertEquals(1, s.users.calls.size, "still paused")
        advanceTimeBy(2_000)
        s.type("@alo ")
        s.type("@alo")
        advanceUntilIdle()
        assertEquals(2, s.users.calls.size, "asks again after the pause, once")
        assertEquals(listOf("Alojzy"), s.shown)
    }

    @Test
    fun aLongRetryAfterIsHonouredUpToTheCeiling() = runTest {
        val s = setup()
        s.users.failure = ApiError.RateLimited(1000.seconds)
        s.type("@al")
        advanceTimeBy(CompletionController.DEBOUNCE_MILLIS + 1)
        s.users.failure = null
        advanceTimeBy(CompletionController.MAX_BACKOFF_MILLIS - 1_000)
        s.type("@alb")
        advanceTimeBy(500)
        assertEquals(1, s.users.calls.size)
        advanceTimeBy(1_000)
        s.type("@alc")
        advanceUntilIdle()
        assertEquals(2, s.users.calls.size)
    }

    @Test
    fun theHighlightHasNoWrapAndAnUpStepFromNoneIsNotUsed() = runTest {
        val s = setup()
        s.users.answer("al", "Alicja", "Alan", "Alojzy")
        s.type("@al")
        advanceUntilIdle()
        assertEquals(-1, s.controller.state.value.highlighted)
        assertNull(s.controller.highlightedItem())
        assertFalse(s.controller.moveHighlight(-1), "the caret's own Up key")
        assertTrue(s.controller.moveHighlight(1))
        assertEquals("Alicja", s.controller.highlightedItem()?.value)
        s.controller.moveHighlight(1)
        s.controller.moveHighlight(1)
        assertEquals("Alojzy", s.controller.highlightedItem()?.value)
        assertTrue(s.controller.moveHighlight(1))
        assertNull(s.controller.highlightedItem(), "past the last row the list is left")
        s.controller.moveHighlight(1)
        assertTrue(s.controller.moveHighlight(-1))
        assertNull(s.controller.highlightedItem(), "above the first row the list is left")
    }

    @Test
    fun theHighlightStaysOnItsRowWhenAnAnswerArrives() = runTest {
        val s = setup()
        s.users.answer("al", "Alicja", "Alan")
        s.users.answer("ala", "Alan", "Alana")
        s.type("@al")
        advanceUntilIdle()
        s.controller.moveHighlight(1)
        s.controller.moveHighlight(1)
        assertEquals("Alan", s.controller.highlightedItem()?.value)
        s.type("@ala")
        assertEquals("Alan", s.controller.highlightedItem()?.value, "while the shorter word's rows are narrowed")
        advanceUntilIdle()
        assertEquals(listOf("Alan", "Alana"), s.shown)
        assertEquals("Alan", s.controller.highlightedItem()?.value, "and when the answer replaces them")
    }

    @Test
    fun aLongerWordKeepsTheNarrowedRowsUntilTheAnswerArrives() = runTest {
        val s = setup()
        s.users.answer("al", "Alicja", "Alan")
        s.users.answer("ali", "Alicja", "Alina")
        s.type("@al")
        advanceUntilIdle()
        s.users.gate = CompletableDeferred()
        s.type("@ali")
        assertEquals(listOf("Alicja"), s.shown, "no empty moment between the two words")
        advanceTimeBy(CompletionController.DEBOUNCE_MILLIS + 1)
        s.users.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("Alicja", "Alina"), s.shown)
        s.type("@xy")
        assertTrue(s.shown.isEmpty(), "a different word keeps nothing")
    }

    @Test
    fun blockedPeopleAreNeverOfferedFromAnySource() = runTest {
        val s = setup()
        blockedNames += setOf("alina", "alicja")
        s.known.note(KnownPerson("Alina"))
        s.users.answer("al", "Alicja", "Alan")
        s.type("@al")
        assertTrue(s.shown.isEmpty(), "local")
        advanceUntilIdle()
        assertEquals(listOf("Alan"), s.shown, "remote")
        blockedNames += "alan"
        s.type("@a")
        s.type("@al")
        assertTrue(s.shown.isEmpty(), "remembered answer")
        blockedNames.clear()
        s.type("@a")
        s.type("@al")
        assertEquals(listOf("Alina", "Alicja", "Alan"), s.shown, "unblocked: back")
    }

    @Test
    fun theListHidesWhileTheFieldHasNoFocusAndReturnsWithIt() = runTest {
        val s = setup()
        s.users.answer("al", "Alicja")
        s.type("@al")
        advanceUntilIdle()
        s.controller.onFocus(false)
        assertFalse(s.controller.state.value.visible)
        s.type("@ali")
        advanceUntilIdle()
        assertFalse(s.controller.state.value.visible, "typing elsewhere changes nothing here")
        assertEquals(1, s.users.calls.size, "and asks nothing")
        s.controller.onFocus(true)
        assertEquals("ali", s.controller.state.value.word?.query)
        advanceUntilIdle()
        assertEquals(2, s.users.calls.size)
    }

    @Test
    fun anAnswerThatArrivesForAWordThatIsGoneIsNotShown() = runTest {
        val s = setup()
        s.tags.gate = CompletableDeferred()
        s.tags.ignoreCancellation = true
        s.tags.answers["ko" to 1] = listOf(Tag(name = "kot", numPosts = 5))
        s.type("#ko")
        advanceTimeBy(CompletionController.DEBOUNCE_MILLIS + 1)
        assertEquals(1, s.tags.calls.size)
        s.type("#k")
        s.tags.gate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(s.shown.isEmpty())
    }

    @Test
    fun aRefusalThatArrivesAfterTheWordWasLeftStillPausesTheAsking() = runTest {
        val s = setup()
        s.tags.gate = CompletableDeferred()
        s.tags.ignoreCancellation = true
        s.tags.failure = ApiError.RateLimited(null)
        s.type("#ko")
        advanceTimeBy(CompletionController.DEBOUNCE_MILLIS + 1)
        s.type("#k")
        s.tags.gate!!.complete(Unit)
        advanceTimeBy(1)
        s.tags.failure = null
        s.type("#kot")
        advanceTimeBy(CompletionController.DEBOUNCE_MILLIS + 1)
        assertEquals(1, s.tags.calls.size, "paused")
        advanceTimeBy(CompletionController.BACKOFF_MILLIS)
        s.type("#kota")
        advanceUntilIdle()
        assertEquals(2, s.tags.calls.size)
    }

    @Test
    fun onlyTheLastFortyAnswersAreRemembered() = runTest {
        val s = setup()
        for (i in 10..50) {
            s.type("@x$i")
            advanceUntilIdle()
        }
        assertEquals(41, s.users.calls.size)
        s.type("@x50 ")
        s.type("@x50")
        advanceUntilIdle()
        assertEquals(41, s.users.calls.size, "a recent word is remembered")
        s.type("@x10")
        advanceUntilIdle()
        assertEquals(42, s.users.calls.size, "the oldest was forgotten")
    }

    @Test
    fun escapeClosesTheListForThatWordOnly() = runTest {
        val s = setup()
        s.users.answer("al", "Alicja")
        s.type("@al")
        advanceUntilIdle()
        s.controller.dismiss()
        assertFalse(s.controller.state.value.visible)
        s.type("@ala")
        assertFalse(s.controller.state.value.visible, "still the same word")
        s.type("@ala ")
        s.type("@ala @al")
        advanceUntilIdle()
        assertTrue(s.controller.state.value.visible, "a new trigger opens it again")
    }

    @Test
    fun blockedPeopleFromTheServerAreLeftOut() = runTest {
        val s = setup()
        s.users.pages["al"] = listOf(testUserProfile(username = "Alicja").copy(isBlocked = true), testUserProfile(username = "Alan"))
        s.type("@al")
        advanceUntilIdle()
        assertEquals(listOf("Alan"), s.shown)
    }

    @Test
    fun clearCancelsWhatIsInFlight() = runTest {
        val s = setup()
        s.users.answer("al", "Alicja")
        s.type("@al")
        s.controller.clear()
        advanceUntilIdle()
        assertTrue(s.users.calls.isEmpty())
        assertFalse(s.controller.state.value.visible)
    }
}
