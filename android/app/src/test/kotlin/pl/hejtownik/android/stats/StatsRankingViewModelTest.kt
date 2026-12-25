package pl.hejtownik.android.stats

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.core.stats.StatsComparison
import pl.hejtownik.core.stats.StatsError
import pl.hejtownik.core.stats.StatsPeriod
import pl.hejtownik.core.stats.StatsResult
import java.io.IOException
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class StatsRankingViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeStatsRepository()
    private val figures = MyMonthFigures()
    private val paired = MutableStateFlow(true)
    private var today = LocalDate.of(2026, 12, 25)

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private suspend fun viewModel(tag: String = "rowerowyrownik") =
        StatsRankingViewModel(tag, paired, loggedInSession(dispatcher), repository, figures) { today }

    private val StatsRankingViewModel.now get() = state.value

    private fun rankingCalls() = repository.calls.filterIsInstance<StatsCall.Ranking>()

    @Test
    fun itAsksOnceForTheCurrentMonthWhenOpened() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf<StatsCall>(StatsCall.Ranking("rowerowyrownik", StatsPeriod.CurrentMonth, StatsComparison.PreviousPeriod)), repository.calls)
        val ready = assertIs<StatsLoad.Ready<*>>(vm.now.ranking)
        assertFalse(ready.stale)
    }

    @Test
    fun whenNotPairedNothingIsAskedEvenOnRefresh() = runTest(dispatcher) {
        paired.value = false
        val vm = viewModel()
        advanceUntilIdle()
        vm.refresh()
        vm.selectView(RankingView.Check)
        vm.stepMonth(-1)
        advanceUntilIdle()
        assertTrue(repository.calls.isEmpty())
        assertFalse(vm.now.paired)
    }

    @Test
    fun pairingLaterLoadsAndUnpairingStopsEverything() = runTest(dispatcher) {
        paired.value = false
        val vm = viewModel()
        advanceUntilIdle()
        paired.value = true
        advanceUntilIdle()
        assertEquals(1, rankingCalls().size)
        paired.value = false
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(1, rankingCalls().size)
        assertEquals(StatsLoad.Idle, vm.now.ranking)
    }

    @Test
    fun theOwnRowIsTheOneWithTheLoggedInName() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val rows = (vm.now.ranking as StatsLoad.Ready).value.rows
        assertEquals(listOf(false, true, false), rows.map { vm.now.isOwn(it) })
        assertEquals("kasia", vm.now.account)
    }

    @Test
    fun theOwnRowOfTheCurrentMonthIsRememberedForTheListAndAPastMonthsIsNot() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals("900 km", figures.of("rowerowyrownik", 2026, 12)?.text)
        repository.ranking = { tag, _, _ -> StatsResult.Ok(rankingPage(tag, label = "2026-11", rows = listOf(row(1, "kasia", "5 km")))) }
        vm.stepMonth(-1)
        advanceUntilIdle()
        assertNull(figures.of("rowerowyrownik", 2026, 11), "only the current month feeds the list")
        assertEquals("900 km", figures.of("rowerowyrownik", 2026, 12)?.text)
    }

    @Test
    fun steppingTheMonthBackAsksForThatMonthAndForwardToTheNowAsksForTheCurrentOne() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.stepMonth(-1)
        advanceUntilIdle()
        vm.stepMonth(+1)
        advanceUntilIdle()
        assertEquals(listOf(StatsPeriod.CurrentMonth, StatsPeriod.Month(2026, 11), StatsPeriod.CurrentMonth), rankingCalls().map { it.period })
    }

    @Test
    fun theMonthStepWrapsTheYearAndStopsAtTheEnds() = runTest(dispatcher) {
        today = LocalDate.of(2026, 1, 10)
        val vm = viewModel()
        advanceUntilIdle()
        vm.stepMonth(+1)
        advanceUntilIdle()
        assertEquals(1, rankingCalls().size, "no month after the current one")
        assertFalse(vm.now.canStepMonthForward)
        vm.stepMonth(-1)
        advanceUntilIdle()
        assertEquals(StatsPeriod.Month(2025, 12), rankingCalls().last().period)
        repeat(40) { vm.stepMonth(-1) }
        advanceUntilIdle()
        assertEquals(2023, vm.now.year)
        assertEquals(1, vm.now.month)
        assertFalse(vm.now.canStepMonthBack)
        assertEquals(StatsPeriod.Month(2023, 1), rankingCalls().last().period)
    }

    @Test
    fun theYearViewAsksForTheCurrentYearAndOlderOnes() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.selectScope(RankingScope.Year)
        advanceUntilIdle()
        vm.stepYear(-1)
        advanceUntilIdle()
        vm.stepYear(+1)
        vm.stepYear(+1)
        advanceUntilIdle()
        assertEquals(listOf(StatsPeriod.CurrentMonth, StatsPeriod.CurrentYear, StatsPeriod.Year(2025), StatsPeriod.CurrentYear), rankingCalls().map { it.period })
    }

    @Test
    fun theComparisonIsAskedForInTheMonthViewOnly() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.selectComparison(StatsComparison.SameMonthLastYear)
        advanceUntilIdle()
        vm.selectScope(RankingScope.Year)
        advanceUntilIdle()
        assertEquals(StatsComparison.SameMonthLastYear, rankingCalls()[1].comparison)
        assertEquals(StatsComparison.PreviousPeriod, rankingCalls()[2].comparison, "the year table has no such arrows")
    }

    @Test
    fun theCheckIsAskedForOnlyWhenOpenedAndOnlyOnce() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertTrue(repository.calls.none { it is StatsCall.Check })
        vm.selectView(RankingView.Check)
        advanceUntilIdle()
        vm.selectView(RankingView.Ranking)
        vm.selectView(RankingView.Check)
        advanceUntilIdle()
        assertEquals(1, repository.calls.count { it is StatsCall.Check })
        assertEquals(StatsCall.Check("rowerowyrownik"), repository.calls.filterIsInstance<StatsCall.Check>().single())
        assertIs<StatsLoad.Ready<*>>(vm.now.check)
    }

    @Test
    fun theWeighInChallengeHasNoCheckAndIsMarkedUnverified() = runTest(dispatcher) {
        val vm = viewModel("bębensmalcu")
        advanceUntilIdle()
        assertFalse(vm.now.canCheck)
        vm.selectView(RankingView.Check)
        advanceUntilIdle()
        assertEquals(RankingView.Ranking, vm.now.view)
        assertTrue(repository.calls.none { it is StatsCall.Check })
        assertTrue(vm.now.markupUnverified)
    }

    @Test
    fun aCheckPageThatIsNotWhatWasExpectedIsAFormatChangeNotAMissingPage() = runTest(dispatcher) {
        repository.check = { StatsResult.Err(StatsError.NotFound) }
        val vm = viewModel()
        advanceUntilIdle()
        vm.selectView(RankingView.Check)
        advanceUntilIdle()
        assertEquals(StatsLoad.Failed(StatsProblem.FormatChanged), vm.now.check)
    }

    @Test
    fun aCurrentRankingPageThatIsNotFoundIsAFormatChangeAndAPastOneIsNoData() = runTest(dispatcher) {
        repository.ranking = { _, _, _ -> StatsResult.Err(StatsError.NotFound) }
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(StatsLoad.Failed(StatsProblem.FormatChanged), vm.now.ranking)
        vm.stepMonth(-1)
        advanceUntilIdle()
        assertEquals(StatsLoad.Failed(StatsProblem.NotFound), vm.now.ranking)
    }

    @Test
    fun theWeighInRankingNotFoundIsAlwaysAFormatChange() = runTest(dispatcher) {
        repository.ranking = { _, _, _ -> StatsResult.Err(StatsError.NotFound) }
        val vm = viewModel("bebensmalcu")
        advanceUntilIdle()
        vm.stepMonth(-1)
        advanceUntilIdle()
        assertEquals(StatsLoad.Failed(StatsProblem.FormatChanged), vm.now.ranking)
    }

    @Test
    fun offlineAndPausesAreShownAndNothingIsRetriedOnItsOwn() = runTest(dispatcher) {
        repository.ranking = { _, _, _ -> StatsResult.Err(StatsError.Network(IOException("down"))) }
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(StatsLoad.Failed(StatsProblem.Offline), vm.now.ranking)
        advanceUntilIdle()
        assertEquals(1, rankingCalls().size, "no automatic retry")
        repository.ranking = { _, _, _ -> StatsResult.Err(StatsError.BackingOff(429, 12_345L)) }
        vm.refresh()
        advanceUntilIdle()
        assertEquals(StatsLoad.Failed(StatsProblem.Paused(PauseReason.SiteAskedForBreak, 12_345L)), vm.now.ranking)
        assertEquals(2, rankingCalls().size)
    }

    @Test
    fun aStalePageIsShownAsStaleWithItsTime() = runTest(dispatcher) {
        repository.ranking = { tag, _, _ -> StatsResult.Ok(rankingPage(tag), fetchedAtMillis = 1_000L, stale = true) }
        val vm = viewModel()
        advanceUntilIdle()
        val ready = assertIs<StatsLoad.Ready<*>>(vm.now.ranking)
        assertTrue(ready.stale)
        assertEquals(1_000L, ready.fetchedAtMillis)
    }

    @Test
    fun aFailedRefreshKeepsThePageOnScreen() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.ranking = { _, _, _ -> StatsResult.Err(StatsError.Network(IOException("down"))) }
        vm.refresh()
        advanceUntilIdle()
        assertIs<StatsLoad.Ready<*>>(vm.now.ranking)
        assertEquals(StatsProblem.Offline, vm.now.refreshProblem)
        assertFalse(vm.now.refreshing)
    }

    @Test
    fun refreshAsksAgainAndTheRepositoryDecidesAboutItsCache() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.refresh()
        assertTrue(vm.now.refreshing)
        advanceUntilIdle()
        assertFalse(vm.now.refreshing)
        assertEquals(2, rankingCalls().size)
    }

    @Test
    fun aLateAnswerForAnOlderPeriodNeverReplacesTheNewerOne() = runTest(dispatcher) {
        val slow = CompletableDeferred<Unit>()
        repository.ranking = { tag, period, _ ->
            if (period == StatsPeriod.Month(2026, 11)) slow.await()
            StatsResult.Ok(rankingPage(tag, label = if (period == StatsPeriod.Month(2026, 11)) "2026-11" else "2026-12"))
        }
        val vm = viewModel()
        advanceUntilIdle()
        vm.stepMonth(-1)
        advanceUntilIdle()
        vm.stepMonth(+1)
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals("2026-12", ((vm.now.ranking as StatsLoad.Ready).value).periodLabel)
    }

    @Test
    fun aTagWrittenWithAHashIsCleanedForTheCall() = runTest(dispatcher) {
        viewModel("#rowerowyrownik")
        advanceUntilIdle()
        assertEquals("rowerowyrownik", rankingCalls().single().tag)
    }
}
