package pl.hejtownik.android.summon

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.EngagedGroup
import pl.hejtownik.core.repo.EngagedPartial
import pl.hejtownik.core.repo.EngagedPeopleRepository
import pl.hejtownik.core.repo.EngagedResult
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SummonViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class Fake(var answer: () -> ApiResult<EngagedResult>) : EngagedPeopleRepository {
        var gate: CompletableDeferred<Unit>? = null
        val asked = mutableListOf<Triple<String, List<String>, Set<EngagedGroup>>>()
        override suspend fun collect(slug: String, exclude: Collection<String>, groups: Set<EngagedGroup>, onProgress: (Int) -> Unit): ApiResult<EngagedResult> {
            asked += Triple(slug, exclude.toList(), groups)
            onProgress(3)
            gate?.await()
            return answer()
        }
    }

    private val request = SummonRequest("a-post", "autor", "ja")

    private fun ok(vararg names: String, partial: EngagedPartial? = null) = ApiResult.Ok(EngagedResult(names.toList(), partial))

    @Test
    fun startsChoosingWithAllThreeGroupsAndNothingAsked() {
        val fake = Fake { ok() }
        val vm = SummonViewModel(request, fake)
        assertEquals(SummonPhase.Choosing, vm.state.value.phase)
        assertEquals(EngagedGroup.entries.toSet(), vm.state.value.groups)
        assertTrue(fake.asked.isEmpty())
    }

    @Test
    fun startAsksWithTheChosenGroupsAndLeavesOutTheAuthorAndTheViewer() = runTest(dispatcher) {
        val fake = Fake { ok("ala", "ola") }
        val vm = SummonViewModel(request, fake)
        vm.toggle(EngagedGroup.CommentLikers)
        vm.start()
        advanceUntilIdle()
        assertEquals(Triple("a-post", listOf("autor", "ja"), setOf(EngagedGroup.Commenters, EngagedGroup.PostLikers)), fake.asked.single())
        val state = vm.state.value
        assertEquals(SummonPhase.Done, state.phase)
        assertEquals(2, state.count)
        assertEquals(listOf("@ala @ola"), state.strings)
        assertNull(state.partial)
    }

    @Test
    fun aGuestHasNoViewerNameToLeaveOut() = runTest(dispatcher) {
        val fake = Fake { ok() }
        SummonViewModel(SummonRequest("p", "autor", null), fake).start()
        advanceUntilIdle()
        assertEquals(listOf("autor"), fake.asked.single().second)
    }

    @Test
    fun noGroupChosenMeansNoRequest() = runTest(dispatcher) {
        val fake = Fake { ok() }
        val vm = SummonViewModel(request, fake)
        EngagedGroup.entries.forEach(vm::toggle)
        vm.start()
        advanceUntilIdle()
        assertTrue(fake.asked.isEmpty())
        assertEquals(SummonPhase.Choosing, vm.state.value.phase)
    }

    @Test
    fun aLongResultIsChunkedAndAPartialOneKeepsItsNote() = runTest(dispatcher) {
        val names = Array(7) { "n_$it" }
        val fake = Fake { ok(*names, partial = EngagedPartial.RequestCap) }
        val vm = SummonViewModel(request, fake, mentionLimit = 3)
        vm.start()
        advanceUntilIdle()
        assertEquals(listOf("@n_0 @n_1 @n_2", "@n_3 @n_4 @n_5", "@n_6"), vm.state.value.strings)
        assertEquals(EngagedPartial.RequestCap, vm.state.value.partial)
    }

    @Test
    fun progressShowsWhileRunningAndCancelDropsBackToTheChoice() = runTest(dispatcher) {
        val fake = Fake { ok("ala") }.apply { gate = CompletableDeferred() }
        val vm = SummonViewModel(request, fake)
        vm.start()
        advanceUntilIdle()
        assertEquals(SummonPhase.Running, vm.state.value.phase)
        assertEquals(3, vm.state.value.requests)
        vm.cancel()
        fake.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(SummonPhase.Choosing, vm.state.value.phase)
        assertTrue(vm.state.value.strings.isEmpty())
    }

    @Test
    fun anErrorShowsAndRetryAsksAgain() = runTest(dispatcher) {
        val fake = Fake { ApiResult.Err(ApiError.Server(500)) }
        val vm = SummonViewModel(request, fake)
        vm.start()
        advanceUntilIdle()
        assertEquals(SummonPhase.Failed, vm.state.value.phase)
        assertEquals(FeedError.Server, vm.state.value.error)
        fake.answer = { ok("ala") }
        vm.start()
        advanceUntilIdle()
        assertEquals(2, fake.asked.size)
        assertEquals(SummonPhase.Done, vm.state.value.phase)
        assertNull(vm.state.value.error)
    }

    @Test
    fun nobodyEngagedIsAnEmptyDoneNotAnError() = runTest(dispatcher) {
        val vm = SummonViewModel(request, Fake { ok() })
        vm.start()
        advanceUntilIdle()
        assertEquals(SummonPhase.Done, vm.state.value.phase)
        assertTrue(vm.state.value.strings.isEmpty())
        assertEquals(0, vm.state.value.count)
    }
}
