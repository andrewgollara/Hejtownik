package pl.hejtownik.android.feed

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.model.Tag
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TagPickerViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun tagList(vararg names: String) = names.map { Tag(name = it) }

    private val TagPickerViewModel.names get() = state.value.suggestions

    @Test
    fun opensWithTheMostUsedTags() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply { answers[null to 1] = tagList("polityka", "heheszki") }
        val viewModel = TagPickerViewModel(repo)
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()
        assertEquals(listOf("polityka", "heheszki"), viewModel.names)
        assertFalse(viewModel.state.value.loading)
        assertEquals(listOf<Pair<String?, Int>>(null to 1), repo.calls)
    }

    @Test
    fun typingWaitsForAPauseBeforeAskingTheServer() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply {
            answers[null to 1] = tagList("popularny")
            answers["kot" to 1] = tagList("kotlin", "kotki")
        }
        val viewModel = TagPickerViewModel(repo)
        advanceUntilIdle()
        repo.calls.clear()

        viewModel.setQuery("k")
        advanceTimeBy(100)
        viewModel.setQuery("ko")
        advanceTimeBy(100)
        viewModel.setQuery("kot")
        advanceTimeBy(TagPickerViewModel.DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertEquals(emptyList(), repo.calls, "still typing")
        assertEquals("kot", viewModel.state.value.query)

        advanceTimeBy(1)
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, Int>>("kot" to 1), repo.calls, "one request for the final text")
        assertEquals(listOf("kotlin", "kotki"), viewModel.names)
    }

    @Test
    fun theQueryIsTrimmedAndAHashIsDropped() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply { answers["kotlin" to 1] = tagList("kotlin") }
        val viewModel = TagPickerViewModel(repo)
        advanceUntilIdle()
        repo.calls.clear()
        viewModel.setQuery("  ##kotlin ")
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, Int>>("kotlin" to 1), repo.calls)
        assertEquals("  ##kotlin ", viewModel.state.value.query, "the text field keeps what was typed")
    }

    @Test
    fun clearingTheTextBringsBackThePopularTagsWithoutWaiting() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply {
            answers[null to 1] = tagList("popularny")
            answers["kot" to 1] = tagList("kotlin")
        }
        val viewModel = TagPickerViewModel(repo)
        advanceUntilIdle()
        viewModel.setQuery("kot")
        advanceUntilIdle()
        assertEquals(listOf("kotlin"), viewModel.names)
        repo.calls.clear()

        viewModel.setQuery("")
        runCurrent()
        assertEquals(listOf<Pair<String?, Int>>(null to 1), repo.calls)
        assertEquals(listOf("popularny"), viewModel.names)
    }

    @Test
    fun aPendingSearchIsDroppedWhenTheTextIsClearedBeforeItFires() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply { answers[null to 1] = tagList("popularny") }
        val viewModel = TagPickerViewModel(repo)
        advanceUntilIdle()
        repo.calls.clear()
        viewModel.setQuery("kot")
        advanceTimeBy(100)
        viewModel.setQuery("")
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, Int>>(null to 1), repo.calls)
    }

    @Test
    fun anAnswerToAnOlderQueryNeverReplacesTheNewerOne() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply {
            answers["a" to 1] = tagList("old")
            answers["ab" to 1] = tagList("new")
            ignoreCancellation = true
        }
        val viewModel = TagPickerViewModel(repo)
        advanceUntilIdle()
        val slow = CompletableDeferred<Unit>()
        repo.gate = slow
        viewModel.setQuery("a")
        advanceTimeBy(TagPickerViewModel.DEBOUNCE_MILLIS)
        runCurrent()
        repo.gate = null
        viewModel.setQuery("ab")
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("new"), viewModel.names)
    }

    @Test
    fun loadMoreAppendsTheNextPageAndStopsOnAnEmptyOne() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply {
            answers[null to 1] = tagList("a", "b")
            answers[null to 2] = tagList("b", "c")

        }
        val viewModel = TagPickerViewModel(repo)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.names)
        viewModel.loadMore()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.endReached)
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, Int>>(null to 1, null to 2, null to 3), repo.calls, "nothing after the empty page")
    }

    @Test
    fun loadMoreWhileSomethingIsLoadingIsIgnored() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply { answers[null to 1] = tagList("a"); gate = CompletableDeferred() }
        val viewModel = TagPickerViewModel(repo)
        runCurrent()
        viewModel.loadMore()
        viewModel.loadMore()
        runCurrent()
        assertEquals(1, repo.calls.size)
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("a"), viewModel.names)
    }

    @Test
    fun aFailureShowsAKindAndRetryAsksAgain() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply {
            answers[null to 1] = tagList("a")
            failure = ApiError.Network(IOException("offline"))
        }
        val viewModel = TagPickerViewModel(repo)
        advanceUntilIdle()
        assertEquals(FeedError.Network, viewModel.state.value.error)
        assertFalse(viewModel.state.value.loading)

        repo.failure = null
        viewModel.retry()
        advanceUntilIdle()
        assertNull(viewModel.state.value.error)
        assertEquals(listOf("a"), viewModel.names)
    }

    @Test
    fun aFailedNextPageKeepsWhatIsThereAndDoesNotLoopOnTheError() = runTest(dispatcher) {
        val repo = FakeTagRepository().apply { answers[null to 1] = tagList("a") }
        val viewModel = TagPickerViewModel(repo)
        advanceUntilIdle()
        repo.failure = ApiError.Server(500)
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(FeedError.Server, viewModel.state.value.error)
        assertEquals(listOf("a"), viewModel.names)
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(2, repo.calls.size)

        repo.failure = null
        repo.answers[null to 2] = tagList("b")
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.names)
    }
}
