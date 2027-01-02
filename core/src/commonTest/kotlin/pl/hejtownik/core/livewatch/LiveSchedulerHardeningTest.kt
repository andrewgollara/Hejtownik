package pl.hejtownik.core.livewatch

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class LiveSchedulerHardeningTest {

    private fun quiet(h: SchedulerHarness) {
        h.fetcher.script = { source, nth -> FetchOutcome.Success(newItems = if (source == LiveSource.Reports && nth == 0) 1 else 0) }
    }

    private fun SchedulerHarness.tapEvery5SecondsFor(total: Duration) {
        var elapsed = Duration.ZERO
        while (elapsed < total) {
            scheduler.refreshNow()
            LiveSource.entries.forEach { scheduler.hint(it) }
            advance(5.seconds)
            elapsed += 5.seconds
        }
    }



    @Test
    fun refreshTapsDuringARetryAfterSendNothingUntilItExpires() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { _, _ -> FetchOutcome.RateLimited(300.seconds) }
        h.start()
        h.tapEvery5SecondsFor(20.minutes)

        assertTrue(h.fetcher.calls.size >= LiveSource.entries.size)
        assertTrue(h.fetcher.gaps(LiveSource.Reports).size >= 2)
        for (source in LiveSource.entries) {
            val gaps = h.fetcher.gaps(source)
            assertTrue(gaps.all { it >= 300.seconds }, "$source $gaps")
        }
    }

    @Test
    fun refreshTapsDoNotOverrideAFailureBackoff() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.fetcher.script = { source, _ -> if (source == LiveSource.Reports) FetchOutcome.Unavailable() else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.tapEvery5SecondsFor(10.minutes)

        val gaps = h.fetcher.gaps(LiveSource.Reports)
        assertTrue(gaps[0] >= 40.seconds && gaps[1] >= 80.seconds && gaps[2] >= 160.seconds, "$gaps")
    }

    @Test
    fun refreshTapsDoNotOverrideAPark() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth -> if (source == LiveSource.Posts && nth == 0) FetchOutcome.BadShape() else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.tapEvery5SecondsFor(9.minutes)
        assertEquals(1, h.fetcher.to(LiveSource.Posts).size)

        h.advance(2.minutes)
        assertTrue(h.fetcher.to(LiveSource.Posts).size >= 2)
    }

    @Test
    fun aRefreshWhileNotRunningIsReportedAndNeverQueued() = runTest {
        val h = SchedulerHarness(this)
        quiet(h)
        h.start()
        h.advanceTo(20.minutes)

        h.scheduler.pause()
        h.advance(1.seconds)
        assertEquals(RefreshResult.NotRunning, h.scheduler.refreshNow())
        h.scheduler.hint(LiveSource.UsersTotal)
        val before = h.fetcher.calls.size
        h.scheduler.resume()
        h.advance(5.seconds)

        assertTrue(h.fetcher.calls.size - before <= 2, "${h.fetcher.calls.size - before} polls after resume")
        assertEquals(LiveTier.Idle, h.scheduler.tierNow())
    }

    @Test
    fun aHintOnAHiddenSourceSendsNothing() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, _ -> if (source == LiveSource.Decisions) FetchOutcome.Forbidden() else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.advance(1.minutes)
        h.scheduler.hint(LiveSource.Decisions)
        h.scheduler.refreshNow()
        h.advance(2.minutes)

        assertEquals(1, h.fetcher.to(LiveSource.Decisions).size)
    }



    @Test
    fun touchingAnIdlePanelGivesAPollWithinHalfAMinute() = runTest {
        val h = SchedulerHarness(this)
        quiet(h)
        h.start()
        h.advanceTo(20.minutes)
        assertEquals(LiveTier.Idle, h.scheduler.tierNow())
        val seen = h.fetcher.to(LiveSource.Reports).size
        while (h.fetcher.to(LiveSource.Reports).size == seen) h.advance(1.seconds)

        h.scheduler.touch()
        h.advance(30.seconds)

        assertTrue(h.fetcher.to(LiveSource.Reports).size > seen + 1, "the pulse source stayed on its Idle schedule")
    }

    @Test
    fun aProfileChangeAtRuntimeChangesTheCadenceAtOnce() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.start()
        h.advance(2.minutes)
        h.scheduler.setProfile(LiveProfile.Oszczedny)
        h.advance(10.seconds)
        val before = h.fetcher.to(LiveSource.Reports).size

        h.advance(5.minutes)
        val slow = h.fetcher.to(LiveSource.Reports).size - before
        assertTrue(slow in 4..6, "Oszczedny polled $slow times in 5 minutes")

        h.scheduler.setProfile(LiveProfile.Czujny)
        h.advance(20.seconds)
        val mid = h.fetcher.to(LiveSource.Reports).size
        h.advance(5.minutes)
        val fast = h.fetcher.to(LiveSource.Reports).size - mid
        assertTrue(fast in 18..22, "Czujny polled $fast times in 5 minutes")
    }

    @Test
    fun aRouteFlipAtRuntimeChangesTheCadenceAtOnce() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.start()
        h.advance(2.minutes)
        h.routeSlow.value = true
        h.advance(30.seconds)
        val before = h.fetcher.to(LiveSource.Reports).size
        h.advance(4.minutes)
        assertTrue(h.fetcher.to(LiveSource.Reports).size - before in 5..7)
        assertTrue(h.scheduler.status.value.routeSlow)

        h.routeSlow.value = false
        h.advance(40.seconds)
        val mid = h.fetcher.to(LiveSource.Reports).size
        h.advance(2.minutes)
        assertTrue(h.fetcher.to(LiveSource.Reports).size - mid in 5..7)
    }

    @Test
    fun theDayCapChangeAtRuntimeBringsTheHotNumbersBack() = runTest {
        val h = SchedulerHarness(this)
        h.scheduler.setDayCap(100)
        h.start()
        h.advance(20.minutes)
        assertTrue(h.scheduler.status.value.dayCapReached)
        assertEquals(LiveTier.Idle, h.scheduler.tierNow())

        h.scheduler.setDayCap(5_000)
        h.advance(5.seconds)
        assertEquals(LiveTier.Hot, h.scheduler.tierNow())
    }

    @Test
    fun theDayCapIsKeptInsideItsRange() = runTest {
        val h = SchedulerHarness(this)
        h.start()
        h.scheduler.setDayCap(1)
        h.advance(1.seconds)
        assertEquals(LiveCadence.MIN_DAY_CAP, h.scheduler.status.value.dayCap)
        h.scheduler.setDayCap(1_000_000)
        h.advance(1.seconds)
        assertEquals(LiveCadence.MAX_DAY_CAP, h.scheduler.status.value.dayCap)
        h.scheduler.setDayCap(null)
        h.advance(1.seconds)
        assertEquals(2_000, h.scheduler.status.value.dayCap)
    }



    @Test
    fun aClockThatGoesBackDoesNotStallThePolling() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.start()
        h.advance(5.minutes)
        val before = h.fetcher.to(LiveSource.Reports).size

        h.clock.offset = -1.hours
        h.advance(3.minutes)

        val after = h.fetcher.to(LiveSource.Reports).size - before
        assertTrue(after in 7..10, "$after polls in 3 minutes after the clock went back an hour")
    }



    @Test
    fun a429VoidsTheRestOfTheOpeningBurst() = runTest {
        val h = SchedulerHarness(this, LiveProfile.Oszczedny)
        h.fetcher.script = { source, nth -> if (source == LiveSource.Reports && nth == 0) FetchOutcome.RateLimited() else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.advance(59.seconds)

        assertTrue(h.fetcher.requests(until = h.at(59.seconds)) <= 3, "${h.fetcher.requests()} requests in the first minute")
    }

    @Test
    fun aRestoredDayCountVoidsTheBurst() = runTest {
        val h = SchedulerHarness(this, LiveProfile.Oszczedny, restoredUsage = DayUsage(20_726L, 5))
        h.start()
        h.advance(59.seconds)

        assertTrue(h.fetcher.requests() <= 4, "${h.fetcher.requests()} requests in the first minute")
        assertEquals(20_726L, h.scheduler.status.value.day)
        assertTrue(h.scheduler.status.value.usedToday >= 5)
    }



    @Test
    fun aGateThatClosesBetweenTheDecisionAndTheRequestSendsNothing() = runTest {
        val h = SchedulerHarness(this)
        h.scheduler.beforeExecute = {
            h.scheduler.beforeExecute = null
            h.gate.value = false
        }
        h.start()
        h.advance(1.minutes)

        assertEquals(emptyList(), h.fetcher.calls)
        h.gate.value = true
        h.advance(1.minutes)
        assertTrue(h.fetcher.calls.isNotEmpty())
    }

    @Test
    fun runCannotBeActiveTwice() = runTest {
        val h = SchedulerHarness(this)
        h.start()

        assertFailsWith<IllegalStateException> { h.scheduler.run() }
    }

    @Test
    fun aSourceThatIsNotEnabledIsNeverPolledAndCostsNothing() = runTest {
        val h = SchedulerHarness(this)
        h.scheduler.setEnabled(setOf(LiveSource.Reports, LiveSource.Posts))
        h.start()
        h.advance(10.minutes)

        assertEquals(setOf(LiveSource.Reports, LiveSource.Posts), h.fetcher.calls.map { it.source }.toSet())
        assertEquals(h.fetcher.calls.size, h.scheduler.status.value.usedToday)
        assertEquals(SourceAvailability.Disabled, h.scheduler.status.value.sources.getValue(LiveSource.Decisions).availability)
        assertNull(h.scheduler.status.value.sources.getValue(LiveSource.Decisions).nextTickAt)

        h.scheduler.setEnabled(LiveSource.entries.toSet())
        h.advance(2.minutes)
        assertTrue(h.fetcher.to(LiveSource.Decisions).isNotEmpty())
    }



    @Test
    fun a401OnANonBaseSourceRefreshesOnceAndRetries() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth -> if (source == LiveSource.Posts && nth == 0) FetchOutcome.Unauthorized() else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.advance(5.minutes)

        assertEquals(1, h.refreshCalls)
        assertEquals(LivePhase.Running, h.scheduler.status.value.phase)
        assertTrue(h.fetcher.to(LiveSource.Posts).size > 5)
        assertEquals(0, h.baseForbidden)
    }

    @Test
    fun twoSourcesThatFail401TogetherShareOneSessionRefresh() = runTest {
        val h = SchedulerHarness(this)
        h.scheduler.setEnabled(setOf(LiveSource.Posts, LiveSource.Comments))
        h.fetcher.script = { _, nth -> if (nth == 0) FetchOutcome.Unauthorized() else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.advance(2.minutes)

        assertEquals(1, h.refreshCalls)
        assertEquals(LivePhase.Running, h.scheduler.status.value.phase)
    }



    @Test
    fun theRealRequestCountOfAFetchIsReconciled() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth -> FetchOutcome.Success(newItems = 1, requests = if (source == LiveSource.Reports && nth == 0) 3 else null) }
        h.start()
        h.advance(10.seconds)

        assertEquals(h.fetcher.requests() + 2, h.scheduler.status.value.usedToday)
    }

    @Test
    fun theFailureKindsAreTold() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, _ ->
            when (source) {
                LiveSource.Reports -> FetchOutcome.Unavailable(offline = true)
                LiveSource.Posts -> FetchOutcome.Unavailable(offline = false)
                LiveSource.Comments -> FetchOutcome.RateLimited()
                else -> FetchOutcome.Success(newItems = 1)
            }
        }
        h.start()
        h.advance(10.seconds)

        val sources = h.scheduler.status.value.sources
        assertEquals(FailureKind.Offline, sources.getValue(LiveSource.Reports).lastFailure)
        assertEquals(FailureKind.ServerError, sources.getValue(LiveSource.Posts).lastFailure)
        assertEquals(FailureKind.RateLimited, sources.getValue(LiveSource.Comments).lastFailure)
        assertNull(sources.getValue(LiveSource.UsersTotal).lastFailure)
    }

    @Test
    fun aSpacerKeepsTheSubRequestsOfOneFetchApart() = runTest {
        val clock = VirtualClock(testScheduler)
        val spacer = RequestSpacer(clock, random = { 0.0 })
        val starts = mutableListOf<Long>()
        repeat(3) { spacer.spaced { starts += testScheduler.currentTime } }

        assertEquals(listOf(0L, 600L, 1_200L), starts)
    }



    private fun statusOf(
        phase: LivePhase = LivePhase.Running,
        tier: LiveTier = LiveTier.Hot,
        capReached: Boolean = false,
        lastSuccess: Long? = 0,
        failures: Int = 0,
        failure: FailureKind? = null,
    ): LiveStatus {
        val reports = SourceStatus(
            lastSuccessAt = lastSuccess?.let { TestEpoch + it.seconds },
            nextTickAt = TestEpoch,
            consecutiveFailures = failures,
            lastFailure = failure,
            interval = 20.seconds,
            availability = SourceAvailability.Active,
        )
        return LiveStatus(phase, tier, LiveProfile.Zwykly, false, 0, 0, 2_000, capReached, false, mapOf(LiveSource.Reports to reports))
    }

    @Test
    fun freshnessNamesTheSevenStates() {
        fun at(seconds: Long) = TestEpoch + seconds.seconds
        assertEquals(Freshness.Live, freshness(statusOf(), at(25)))
        assertEquals(Freshness.Calm, freshness(statusOf(), at(35)))
        assertEquals(Freshness.Calm, freshness(statusOf(tier = LiveTier.Warm), at(25)))
        assertEquals(Freshness.Stale, freshness(statusOf(), at(41)))
        assertEquals(Freshness.Offline, freshness(statusOf(failures = 1, failure = FailureKind.Offline), at(25)))
        assertEquals(Freshness.Live, freshness(statusOf(failures = 1, failure = FailureKind.ServerError), at(25)))
        assertEquals(Freshness.Stale, freshness(statusOf(failures = 2, failure = FailureKind.RateLimited), at(60)))
        assertEquals(Freshness.Paused, freshness(statusOf(phase = LivePhase.Paused), at(0)))
        assertEquals(Freshness.Paused, freshness(statusOf(phase = LivePhase.GateClosed), at(0)))
        assertEquals(Freshness.DayLimit, freshness(statusOf(capReached = true), at(0)))
        assertEquals(Freshness.SessionExpired, freshness(statusOf(phase = LivePhase.SessionExpired, capReached = true), at(0)))
    }

    @Test
    fun theLiveStatusOfARunningSchedulerReadsAsLive() = runTest {
        val h = SchedulerHarness(this)
        h.start()
        h.advance(30.seconds)

        assertEquals(Freshness.Live, freshness(h.scheduler.status.value, h.now()))
        h.scheduler.pause()
        h.advance(1.seconds)
        assertEquals(Freshness.Paused, freshness(h.scheduler.status.value, h.now()))
        assertIs<LiveStatus>(h.scheduler.status.value)
    }



    @Test
    fun theUsageOfARunCarriesTheCountTheHalvedRateAndTheRetryAfter() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth -> if (source == LiveSource.Reports && nth == 1) FetchOutcome.RateLimited(2.minutes) else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.advance(2.minutes)

        val usage = h.scheduler.usage.value
        assertEquals(20_726L, usage.day)
        assertEquals(h.fetcher.requests(), usage.count)
        assertTrue(usage.penaltyUntil != null && usage.penaltyUntil!! > h.now())
        assertTrue(usage.holdUntil != null && usage.holdUntil!! > h.now())
    }

    @Test
    fun aRestoredRetryAfterHoldsEverySourceAndARestoredPenaltyHalvesTheRate() = runTest {
        val usage = DayUsage(20_726L, 40, penaltyUntil = TestEpoch + 2.minutes, holdUntil = TestEpoch + 3.minutes)
        val h = SchedulerHarness(this, restoredUsage = usage)
        h.start()
        h.advance(2.minutes + 59.seconds)

        assertEquals(emptyList(), h.fetcher.calls)
        assertTrue(h.scheduler.status.value.rateLimited)
        assertTrue(h.scheduler.status.value.usedToday >= 40)
        h.advance(30.seconds)
        assertTrue(h.fetcher.calls.isNotEmpty())
    }

    @Test
    fun aRestoredDayCountAndPenaltyOfAnotherDayChangeNothing() = runTest {
        val h = SchedulerHarness(this, restoredUsage = DayUsage(20_725L, 700, penaltyUntil = null, holdUntil = null))
        h.start()
        h.advance(10.seconds)

        assertTrue(h.fetcher.calls.isNotEmpty())
        assertTrue(h.scheduler.status.value.usedToday < 700)
    }

    @Test
    fun aSecondRunStartedFromTheUsageOfTheFirstCannotRefillTheBudget() = runTest {
        val first = SchedulerHarness(this, LiveProfile.Oszczedny)
        first.start()
        first.advance(30.seconds)
        val spent = first.fetcher.requests()
        assertTrue(spent > 0)

        val second = SchedulerHarness(this, LiveProfile.Oszczedny, restoredUsage = first.scheduler.usage.value)
        assertEquals(spent, second.scheduler.status.value.usedToday)
        second.start()
        second.advance(59.seconds)

        assertTrue(second.fetcher.requests() <= 4, "${second.fetcher.requests()} requests in the first minute of the reopened run")
    }



    @Test
    fun aRetryAfterAfterAnExpiredParkIsHonoured() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.fetcher.script = { source, nth ->
            when {
                source == LiveSource.Posts && nth == 0 -> FetchOutcome.BadShape()
                source == LiveSource.Posts && nth == 1 -> FetchOutcome.RateLimited(4.minutes)
                else -> FetchOutcome.Success(newItems = 1)
            }
        }
        h.start()
        h.advance(30.minutes)

        val gaps = h.fetcher.gaps(LiveSource.Posts)
        assertTrue(gaps[0] >= 10.minutes, "parked for ${gaps[0]}")
        assertTrue(gaps[1] >= 4.minutes - 1.seconds, "the Retry-After after the park was ignored: next poll after ${gaps[1]}")
    }

    @Test
    fun aServerErrorAfterAnExpiredParkBacksOff() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.fetcher.script = { source, nth ->
            when {
                source == LiveSource.Posts && nth == 0 -> FetchOutcome.BadShape()
                source == LiveSource.Posts && nth in 1..3 -> FetchOutcome.Unavailable()
                else -> FetchOutcome.Success(newItems = 1)
            }
        }
        h.start()
        h.advance(30.minutes)

        val gaps = h.fetcher.gaps(LiveSource.Posts)
        assertTrue(gaps[2] > gaps[1] && gaps[3] > gaps[2], "gaps after the park should grow: $gaps")
    }
}
