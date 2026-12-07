package pl.hejtownik.android.reactions

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.nav.ReactionTarget
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.repo.Reaction
import pl.hejtownik.core.repo.ReactionRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReactionsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class FakeReactions : ReactionRepository {
        val asked = mutableListOf<String>()
        var pages: MutableMap<Int, ApiResult<Page<Reaction>>> = mutableMapOf()

        override suspend fun postReactions(slug: String, page: Int): ApiResult<Page<Reaction>> {
            asked += "post:$slug:$page"
            return pages[page] ?: ApiResult.Ok(page(page, pages = page))
        }

        override suspend fun commentReactions(slug: String, commentUuid: String, page: Int): ApiResult<Page<Reaction>> {
            asked += "comment:$slug:$commentUuid:$page"
            return pages[page] ?: ApiResult.Ok(page(page, pages = page))
        }
    }

    private companion object {
        fun page(number: Int, pages: Int, vararg names: String, total: Int = names.size) =
            Page(number, 20, pages, total, Embedded(names.map { Reaction(UserSummary(username = it, rank = "Tytan", rankColor = "#fd7401")) }))
    }

    @Test
    fun theFirstPageOfAPostIsLoadedAtOnceAndMappedToRows() = runTest(dispatcher) {
        val repo = FakeReactions().apply { pages[1] = ApiResult.Ok(page(1, 1, "ala", "ola", total = 2)) }
        val vm = ReactionsViewModel(ReactionTarget.Post("a-post"), repo)
        assertTrue(vm.state.value.loading)
        advanceUntilIdle()
        val state = vm.state.value
        assertFalse(state.loading)
        assertEquals(listOf("ala", "ola"), state.users.map { it.username })
        assertEquals("Tytan", state.users.first().rank)
        assertEquals("#fd7401", state.users.first().rankColorHex)
        assertEquals(2, state.total)
        assertTrue(state.endReached)
        assertEquals(listOf("post:a-post:1"), repo.asked)
    }

    @Test
    fun aCommentAsksTheCommentList() = runTest(dispatcher) {
        val repo = FakeReactions().apply { pages[1] = ApiResult.Ok(page(1, 1, "ala")) }
        ReactionsViewModel(ReactionTarget.Comment("a-post", "uuid-9"), repo)
        advanceUntilIdle()
        assertEquals(listOf("comment:a-post:uuid-9:1"), repo.asked)
    }

    @Test
    fun theNextPageIsAppendedWithoutRepeatsAndTheEndIsKept() = runTest(dispatcher) {
        val repo = FakeReactions().apply {
            pages[1] = ApiResult.Ok(page(1, 2, "ala", "ola", total = 3))
            pages[2] = ApiResult.Ok(page(2, 2, "ola", "ela", total = 3))
        }
        val vm = ReactionsViewModel(ReactionTarget.Post("p"), repo)
        advanceUntilIdle()
        assertFalse(vm.state.value.endReached)
        vm.loadNext()
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("ala", "ola", "ela"), vm.state.value.users.map { it.username })
        assertTrue(vm.state.value.endReached)
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("post:p:1", "post:p:2"), repo.asked)
    }

    @Test
    fun anEmptyListIsEmptyNotAnError() = runTest(dispatcher) {
        val repo = FakeReactions().apply { pages[1] = ApiResult.Ok(page(1, 0)) }
        val vm = ReactionsViewModel(ReactionTarget.Post("p"), repo)
        advanceUntilIdle()
        assertTrue(vm.state.value.empty)
        assertNull(vm.state.value.error)
    }

    @Test
    fun aFailedFirstPageIsAnErrorAndRetryAsksItAgain() = runTest(dispatcher) {
        val repo = FakeReactions().apply { pages[1] = ApiResult.Err(ApiError.Network(RuntimeException("offline"))) }
        val vm = ReactionsViewModel(ReactionTarget.Post("p"), repo)
        advanceUntilIdle()
        assertEquals(FeedError.Network, vm.state.value.error)
        assertTrue(vm.state.value.users.isEmpty())
        repo.pages[1] = ApiResult.Ok(page(1, 1, "ala"))
        vm.retry()
        advanceUntilIdle()
        assertNull(vm.state.value.error)
        assertEquals(listOf("ala"), vm.state.value.users.map { it.username })
    }

    @Test
    fun aFailedNextPageKeepsTheRowsAndRetryAsksThatPageAgain() = runTest(dispatcher) {
        val repo = FakeReactions().apply {
            pages[1] = ApiResult.Ok(page(1, 2, "ala"))
            pages[2] = ApiResult.Err(ApiError.Network(RuntimeException("offline")))
        }
        val vm = ReactionsViewModel(ReactionTarget.Post("p"), repo)
        advanceUntilIdle()
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(FeedError.Network, vm.state.value.appendError)
        assertEquals(listOf("ala"), vm.state.value.users.map { it.username })
        repo.pages[2] = ApiResult.Ok(page(2, 2, "ola"))
        vm.retry()
        advanceUntilIdle()
        assertNull(vm.state.value.appendError)
        assertEquals(listOf("ala", "ola"), vm.state.value.users.map { it.username })
    }

    @Test
    fun aForbiddenListIsAnErrorNotAnEmptyOne() = runTest(dispatcher) {
        val repo = FakeReactions().apply { pages[1] = ApiResult.Err(ApiError.Forbidden) }
        val vm = ReactionsViewModel(ReactionTarget.Post("p"), repo)
        advanceUntilIdle()
        assertEquals(FeedError.Forbidden, vm.state.value.error)
    }
}
