package pl.hejtownik.android.stats

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.core.stats.StatsError
import pl.hejtownik.core.stats.StatsResult
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class StatsUserViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeStatsRepository()
    private val paired = MutableStateFlow(true)

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private suspend fun viewModel(name: String = "kasia") = StatsUserViewModel(name, paired, loggedInSession(dispatcher), repository)

    @Test
    fun itAsksForTheUserPageThenForTheLatestAchievements() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf<StatsCall>(StatsCall.User("kasia"), StatsCall.Latest), repository.calls)
        assertIs<StatsLoad.Ready<*>>(vm.state.value.stats)
        assertIs<StatsLoad.Ready<*>>(vm.state.value.achievements)
    }

    @Test
    fun theAchievementsAreThoseOfThatPersonAmongTheLastHundredOfEveryone() = runTest(dispatcher) {
        repository.latest = { StatsResult.Ok(listOf(achievement("ola"), achievement("Kasia", name = "Walnij setkę!"), achievement("kasia", name = "Ja nie dam rady?!"), achievement("ewa"))) }
        val vm = viewModel("kasia")
        advanceUntilIdle()
        val ready = vm.state.value.achievements as StatsLoad.Ready
        assertEquals(listOf("Walnij setkę!", "Ja nie dam rady?!"), ready.value.map { it.name })
    }

    @Test
    fun theOwnPageIsTheOneOfTheLoggedInName() = runTest(dispatcher) {
        assertTrue(viewModel("KASIA").state.value.own)
        assertFalse(viewModel("ola").state.value.own)
    }

    @Test
    fun anAtSignInTheNameIsCleaned() = runTest(dispatcher) {
        viewModel("@ola")
        advanceUntilIdle()
        assertEquals(StatsCall.User("ola"), repository.calls.first())
    }

    @Test
    fun aNameThatIsNoUsernameAsksNothing() = runTest(dispatcher) {
        val vm = viewModel("a/../b")
        advanceUntilIdle()
        assertTrue(repository.calls.isEmpty())
        assertEquals(StatsLoad.Failed(StatsProblem.NotFound), vm.state.value.stats)
    }

    @Test
    fun aPersonTheSiteDoesNotKnowIsNotFoundAndTheAchievementsStillLoad() = runTest(dispatcher) {
        repository.user = { StatsResult.Err(StatsError.NotFound) }
        val vm = viewModel("ola")
        advanceUntilIdle()
        assertEquals(StatsLoad.Failed(StatsProblem.NotFound), vm.state.value.stats)
        assertIs<StatsLoad.Ready<*>>(vm.state.value.achievements)
    }

    @Test
    fun oneFailureDoesNotTakeTheOtherPartDown() = runTest(dispatcher) {
        repository.latest = { StatsResult.Err(StatsError.Network(IOException("down"))) }
        val vm = viewModel()
        advanceUntilIdle()
        assertIs<StatsLoad.Ready<*>>(vm.state.value.stats)
        assertEquals(StatsLoad.Failed(StatsProblem.Offline), vm.state.value.achievements)
    }

    @Test
    fun whenNotPairedNothingIsAsked() = runTest(dispatcher) {
        paired.value = false
        val vm = viewModel()
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertTrue(repository.calls.isEmpty())
        assertFalse(vm.state.value.paired)
    }

    @Test
    fun refreshAsksForBothAgain() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.refresh()
        assertTrue(vm.state.value.refreshing)
        advanceUntilIdle()
        assertFalse(vm.state.value.refreshing)
        assertEquals(4, repository.calls.size)
    }
}
