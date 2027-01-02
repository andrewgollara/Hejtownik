package pl.hejtownik.core.livewatch

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class LiveSchedulerBudgetTest {

    private fun simulateHot(profile: LiveProfile, scope: kotlinx.coroutines.test.TestScope): SchedulerHarness {
        val h = SchedulerHarness(scope, profile)
        h.start()
        h.advance(1.hours)
        return h
    }

    @Test
    fun zwyklyInHotStaysUnderElevenPerMinuteAndNearTheArithmetic() = runTest {
        val h = simulateHot(LiveProfile.Zwykly, this)

        assertTrue(h.fetcher.busiestMinute(from = h.at(15.seconds)) <= 11, "busiest minute ${h.fetcher.busiestMinute(from = h.at(15.seconds))}")
        val total = h.fetcher.requests()
        assertTrue(total in 560..660, "an hour of Hot Zwykly made $total requests")
        assertTrue(h.fetcher.to(LiveSource.Reports).size in 165..190)
        assertEquals(LiveTier.Hot, h.scheduler.tierNow())
    }

    @Test
    fun oszczednyInHotStaysUnderFourPerMinute() = runTest {
        val h = simulateHot(LiveProfile.Oszczedny, this)

        assertTrue(h.fetcher.busiestMinute(from = h.at(15.seconds)) <= 4)
        assertTrue(h.fetcher.requests() in 170..240, "made ${h.fetcher.requests()}")
    }

    @Test
    fun czujnyInHotStaysUnderFourteenPerMinute() = runTest {
        val h = simulateHot(LiveProfile.Czujny, this)

        assertTrue(h.fetcher.busiestMinute(from = h.at(15.seconds)) <= 14)
        assertTrue(h.fetcher.requests() in 690..860, "made ${h.fetcher.requests()}")
    }

    @Test
    fun theOpeningBurstIsEightRequestsOnceEvenForTheSparingProfile() = runTest {
        val h = SchedulerHarness(this, LiveProfile.Oszczedny)
        h.start()
        h.advance(10.seconds)

        assertEquals(
            listOf(
                LiveSource.Reports, LiveSource.Posts, LiveSource.Comments, LiveSource.ReportsBot,
                LiveSource.Decisions, LiveSource.Posts24h, LiveSource.UsersTotal,
            ),
            h.fetcher.calls.map { it.source },
        )
        assertEquals(8, h.fetcher.requests())
        h.advance(30.minutes)
        assertTrue(h.fetcher.busiestMinute(from = h.at(1.minutes)) <= 4)
    }

    @Test
    fun aQuietPanelFallsToTheWarmAndIdleCeilings() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth -> FetchOutcome.Success(newItems = if (source == LiveSource.Reports && nth == 0) 1 else 0) }
        h.start()
        h.advance(30.minutes)

        assertTrue(h.fetcher.busiestMinute(from = h.at(3.minutes + 30.seconds), until = h.at(9.minutes)) <= 4)
        assertTrue(h.fetcher.busiestMinute(from = h.at(11.minutes)) <= 2)
        assertTrue(h.fetcher.requests(from = h.at(12.minutes)) in 20..60, "idle made ${h.fetcher.requests(from = h.at(12.minutes))} in 18 minutes")
    }

    @Test
    fun spacingBetweenTwoRequestsOfThePanelIsAtLeast600MsFromTheEndOfTheLast() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.latency = 300.milliseconds
        h.start()
        h.advance(30.minutes)

        val starts = h.fetcher.calls.map { it.at }
        assertTrue(starts.size > 100)
        val minGap = starts.zipWithNext { a, b -> b - a }.min()
        assertTrue(minGap >= 900.milliseconds, "closest pair was $minGap apart")
    }

    @Test
    fun spacingHoldsWithoutLatencyToo() = runTest {
        val h = SchedulerHarness(this, LiveProfile.Czujny, jitter = { 0.0 })
        h.start()
        h.advance(20.minutes)

        val minGap = h.fetcher.calls.map { it.at }.zipWithNext { a, b -> b - a }.min()
        assertTrue(minGap >= 600.milliseconds, "closest pair was $minGap apart")
    }

    @Test
    fun theDayCapDropsThePanelToTheIdleNumbersForTheRestOfTheDay() = runTest {
        val h = SchedulerHarness(this)
        h.scheduler.setDayCap(100)
        h.start()
        h.advance(30.minutes)

        val reachedAt = h.fetcher.calls.runningFold(0) { sum, call -> sum + call.source.requestCost }.indexOfFirst { it >= 100 }
        assertTrue(reachedAt > 0, "the day cap was never reached")
        val capTime = h.fetcher.calls[reachedAt - 1].at
        assertTrue(h.scheduler.status.value.dayCapReached)
        assertEquals(LiveTier.Idle, h.scheduler.tierNow())
        assertTrue(h.fetcher.busiestMinute(from = capTime + 90.seconds) <= 2)
        assertTrue(h.fetcher.requests(from = capTime + 1.seconds) <= 2 * 30 + 4)
    }

    @Test
    fun theDayCounterResetsAtMidnightAndThePanelIsHotAgain() = runTest {
        val h = SchedulerHarness(this)
        h.scheduler.setDayCap(100)
        h.start()
        h.advanceTo(24.hours + 2.minutes)

        val status = h.scheduler.status.value
        assertTrue(status.usedToday < 100, "used ${status.usedToday}")
        assertEquals(LiveTier.Hot, h.scheduler.tierNow())
    }

    @Test
    fun theTwoThousandRequestDayCapOfZwyklyHolds() = runTest {
        val h = SchedulerHarness(this)
        h.start()
        h.advance(4.hours)

        val status = h.scheduler.status.value
        assertTrue(status.dayCapReached)
        assertEquals(2_000, status.dayCap)
        val capIndex = h.fetcher.calls.runningFold(0) { sum, call -> sum + call.source.requestCost }.indexOfFirst { it >= 2_000 }
        assertTrue(capIndex > 0, "the day cap was never reached")
        val capTime = h.fetcher.calls[capIndex - 1].at
        assertTrue(capTime - h.at(0.seconds) in 180.minutes..205.minutes, "cap reached at ${capTime - h.at(0.seconds)}")
        val afterCap = h.fetcher.requests(from = capTime + 1.seconds)
        val minutesLeft = (h.now() - capTime).inWholeMinutes
        assertTrue(afterCap <= 2 * minutesLeft + 4, "$afterCap requests after the cap in $minutesLeft minutes")
    }

    @Test
    fun theRouteDoublesEveryInterval() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.routeSlow.value = true
        h.start()
        h.advance(10.minutes)

        val gap = h.fetcher.gaps(LiveSource.Reports).first()
        assertTrue(gap in 40.seconds..42.seconds, "gap $gap")
    }
}
