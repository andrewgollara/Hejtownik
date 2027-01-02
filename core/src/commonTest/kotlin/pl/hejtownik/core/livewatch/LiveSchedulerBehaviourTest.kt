package pl.hejtownik.core.livewatch

import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class LiveSchedulerBehaviourTest {

    private fun quietAfterFirstItem(h: SchedulerHarness) {
        h.fetcher.script = { source, nth -> FetchOutcome.Success(newItems = if (source == LiveSource.Reports && nth == 0) 1 else 0) }
    }

    private fun Duration.near(expected: Duration, slack: Duration = 3.seconds) = this >= expected && this <= expected + slack



    @Test
    fun withTheGateClosedNothingIsEverSent() = runTest {
        val h = SchedulerHarness(this, open = false)
        h.start()
        h.scheduler.touch()
        h.scheduler.hint(LiveSource.Posts)
        h.scheduler.refreshNow()
        h.advance(1.hours)

        assertEquals(emptyList(), h.fetcher.calls)
        assertEquals(LivePhase.GateClosed, h.scheduler.status.value.phase)
        assertEquals(LiveTier.Paused, h.scheduler.tierNow())
    }

    @Test
    fun closingTheGateStopsTheRequestsAndOpeningItStartsThemAgain() = runTest {
        val h = SchedulerHarness(this)
        h.start()
        h.advance(2.minutes)
        val before = h.fetcher.calls.size
        assertTrue(before > 10)

        h.gate.value = false
        h.advance(1.hours)
        assertEquals(before, h.fetcher.calls.size)

        h.gate.value = true
        h.advance(1.minutes)
        assertTrue(h.fetcher.calls.size > before)
        assertEquals(LivePhase.Running, h.scheduler.status.value.phase)
    }

    @Test
    fun theUsersPauseStopsEverythingUntilResumed() = runTest {
        val h = SchedulerHarness(this)
        h.start()
        h.advance(1.minutes)
        h.scheduler.pause()
        h.advance(1.seconds)
        val before = h.fetcher.calls.size

        h.advance(30.minutes)
        assertEquals(before, h.fetcher.calls.size)
        assertEquals(LivePhase.Paused, h.scheduler.status.value.phase)

        h.scheduler.resume()
        h.advance(1.minutes)
        assertTrue(h.fetcher.calls.size > before)
    }



    @Test
    fun tiersFollowTheQuietTime() = runTest {
        val h = SchedulerHarness(this)
        quietAfterFirstItem(h)
        h.start()

        h.advanceTo(2.minutes + 30.seconds)
        assertEquals(LiveTier.Hot, h.scheduler.tierNow())
        h.advanceTo(3.minutes + 30.seconds)
        assertEquals(LiveTier.Warm, h.scheduler.tierNow())
        h.advanceTo(9.minutes + 30.seconds)
        assertEquals(LiveTier.Warm, h.scheduler.tierNow())
        h.advanceTo(10.minutes + 30.seconds)
        assertEquals(LiveTier.Idle, h.scheduler.tierNow())
    }

    @Test
    fun aTouchKeepsThePanelHotForAMinute() = runTest {
        val h = SchedulerHarness(this)
        quietAfterFirstItem(h)
        h.start()
        h.advanceTo(15.minutes)
        assertEquals(LiveTier.Idle, h.scheduler.tierNow())

        h.scheduler.touch()
        h.advance(59.seconds)
        assertEquals(LiveTier.Hot, h.scheduler.tierNow())
        h.advance(2.seconds)
        assertEquals(LiveTier.Warm, h.scheduler.tierNow())
    }

    @Test
    fun aNewItemOnAStreamBringsTheHotTierBack() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { _, _ -> FetchOutcome.Success(newItems = 0) }
        h.start()
        h.advanceTo(20.minutes)
        assertEquals(LiveTier.Idle, h.scheduler.tierNow())

        h.fetcher.script = { _, _ -> FetchOutcome.Success(newItems = 1) }
        h.advanceTo(25.minutes)
        assertEquals(LiveTier.Hot, h.scheduler.tierNow())
    }

    @Test
    fun aCounterSourceNeverCountsAsActivity() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, _ -> FetchOutcome.Success(newItems = if (source.kind == SourceKind.Counter) 5 else 0) }
        h.start()
        h.advanceTo(12.minutes)

        assertEquals(LiveTier.Idle, h.scheduler.tierNow())
    }

    @Test
    fun theShadowTierSkipsTheHeavySourcesAndSlowsTheRest() = runTest {
        val h = SchedulerHarness(this)
        h.scheduler.setPlacement(LivePlacement.Shadow)
        h.start()
        h.advance(1.hours)

        assertEquals(LiveTier.Shadow, h.scheduler.tierNow())
        assertEquals(emptyList(), h.fetcher.to(LiveSource.Posts))
        assertEquals(emptyList(), h.fetcher.to(LiveSource.Comments))
        assertEquals(emptyList(), h.fetcher.to(LiveSource.Decisions))
        assertTrue(h.fetcher.to(LiveSource.Reports).size in 25..37, "reports polled ${h.fetcher.to(LiveSource.Reports).size} times")
        assertTrue(h.fetcher.busiestMinute(from = h.at(15.seconds)) <= 2)
    }

    @Test
    fun comingBackFromShadowResumesTheSkippedSources() = runTest {
        val h = SchedulerHarness(this)
        h.scheduler.setPlacement(LivePlacement.Shadow)
        h.start()
        h.advance(10.minutes)
        assertEquals(emptyList(), h.fetcher.to(LiveSource.Posts))

        h.scheduler.setPlacement(LivePlacement.Front)
        h.scheduler.touch()
        h.advance(2.minutes)
        assertTrue(h.fetcher.to(LiveSource.Posts).isNotEmpty())
    }



    @Test
    fun theJitterIsUniformBetweenEightyAndOneTwentyPercent() = runTest {
        val low = SchedulerHarness(this, jitter = { 0.0 })
        low.start()
        low.advance(1.seconds)
        val lowStatus = low.scheduler.status.value.sources.getValue(LiveSource.Reports)
        assertEquals(16.seconds, lowStatus.nextTickAt!! - lowStatus.lastSuccessAt!!)
    }

    @Test
    fun theTopOfTheJitterRangeIsTwentyPercentOver() = runTest {
        val high = SchedulerHarness(this, jitter = { 1.0 })
        high.start()
        high.advance(1.seconds)
        val status = high.scheduler.status.value.sources.getValue(LiveSource.Reports)
        assertEquals(24.seconds, status.nextTickAt!! - status.lastSuccessAt!!)
    }

    @Test
    fun everyDrawnTickStaysInsideTheJitterBounds() = runTest {
        val h = SchedulerHarness(this, jitter = Random(3)::nextDouble)
        h.start()
        val ratios = mutableListOf<Double>()
        var seen = h.at(0.seconds)
        var elapsed = Duration.ZERO
        while (elapsed < 40.minutes) {
            h.advance(500.milliseconds)
            elapsed += 500.milliseconds
            val s = h.scheduler.status.value.sources.getValue(LiveSource.Reports)
            val last = s.lastSuccessAt ?: continue
            if (last > seen) {
                seen = last
                ratios += (s.nextTickAt!! - last) / 20.seconds
            }
        }
        assertTrue(ratios.size > 50)
        assertTrue(ratios.all { it >= 0.8 - 1e-9 && it <= 1.2 + 1e-9 }, "ratios $ratios")
        assertTrue(ratios.min() < 0.85 && ratios.max() > 1.15)
    }

    @Test
    fun theFirstPollGoesPulseFirstThenStreamsThenCounters() = runTest {
        val h = SchedulerHarness(this)
        h.start()
        h.advance(10.seconds)

        val kinds = h.fetcher.calls.take(7).map { it.source.kind }
        assertEquals(kinds.sortedBy { it.ordinal }, kinds)
        assertEquals(LiveSource.Reports, h.fetcher.calls.first().source)
    }

    @Test
    fun aManualRefreshRunsEverySourceOnceInOrderAndIsRateLimited() = runTest {
        val h = SchedulerHarness(this)
        quietAfterFirstItem(h)
        h.start()
        h.advanceTo(20.minutes)
        assertEquals(LiveTier.Idle, h.scheduler.tierNow())
        val before = h.fetcher.calls.size

        assertEquals(RefreshResult.Started, h.scheduler.refreshNow())
        h.advance(1.seconds)
        assertEquals(RefreshResult.TooSoon, h.scheduler.refreshNow())
        h.advance(9.seconds)

        val refreshed = h.fetcher.calls.drop(before).take(7)
        assertEquals(LiveSource.entries.toSet(), refreshed.map { it.source }.toSet())
        assertEquals(LiveSource.Reports, refreshed.first().source)
        assertEquals(LiveTier.Hot, h.scheduler.tierNow())
        assertTrue(refreshed.zipWithNext { a, b -> b.at - a.at }.all { it.inWholeMilliseconds >= 600 })

        h.advance(1.minutes)
        assertEquals(RefreshResult.Started, h.scheduler.refreshNow())
    }

    @Test
    fun aHintPullsOneSourceForwardAndPromotesToHot() = runTest {
        val h = SchedulerHarness(this)
        quietAfterFirstItem(h)
        h.start()
        h.advanceTo(20.minutes)
        val before = h.fetcher.to(LiveSource.UsersTotal).size

        h.scheduler.hint(LiveSource.UsersTotal)
        h.advance(5.seconds)

        assertEquals(before + 1, h.fetcher.to(LiveSource.UsersTotal).size)
        assertEquals(LiveTier.Hot, h.scheduler.tierNow())
    }



    @Test
    fun failuresDoubleTheIntervalUpToEightTimesAndASuccessResets() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.fetcher.script = { source, nth ->
            if (source == LiveSource.Reports && nth < 5) FetchOutcome.Unavailable() else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        h.advance(20.minutes)

        val gaps = h.fetcher.gaps(LiveSource.Reports)
        assertTrue(gaps[0].near(40.seconds), "${gaps[0]}")
        assertTrue(gaps[1].near(80.seconds), "${gaps[1]}")
        assertTrue(gaps[2].near(160.seconds), "${gaps[2]}")
        assertTrue(gaps[3].near(160.seconds), "${gaps[3]}")
        assertTrue(gaps[4].near(160.seconds), "${gaps[4]}")
        assertTrue(gaps[5].near(20.seconds), "${gaps[5]}")
        assertEquals(0, h.scheduler.status.value.sources.getValue(LiveSource.Reports).consecutiveFailures)
    }

    @Test
    fun aBackedOffIntervalNeverPassesEightMinutes() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.fetcher.script = { source, _ ->
            if (source == LiveSource.UsersTotal) FetchOutcome.Unavailable() else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        h.advance(1.hours)

        val gaps = h.fetcher.gaps(LiveSource.UsersTotal)
        assertTrue(gaps.size >= 5)
        assertTrue(gaps.all { it <= 8.minutes + 90.seconds }, "$gaps")
        assertTrue(gaps.drop(1).all { it >= 8.minutes })
    }

    @Test
    fun aFailureOfOneSourceLeavesTheOthersOnTheirCadence() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.fetcher.script = { source, _ ->
            if (source == LiveSource.Posts) FetchOutcome.Unavailable() else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        h.advance(10.minutes)

        assertTrue(h.fetcher.gaps(LiveSource.Reports).all { it.near(20.seconds) })
        assertTrue(h.scheduler.status.value.sources.getValue(LiveSource.Posts).consecutiveFailures >= 3)
    }

    @Test
    fun aLongRetryAfterWinsAndIsClampedToFiveMinutes() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.fetcher.script = { source, nth ->
            when {
                source == LiveSource.Reports && nth == 0 -> FetchOutcome.RateLimited(3.minutes)
                source == LiveSource.Posts && nth == 0 -> FetchOutcome.RateLimited(1.hours)
                else -> FetchOutcome.Success(newItems = 1)
            }
        }
        h.start()
        h.advance(30.minutes)

        assertTrue(h.fetcher.gaps(LiveSource.Reports).first().near(3.minutes))
        assertTrue(h.fetcher.gaps(LiveSource.Posts).first().near(5.minutes))
    }

    @Test
    fun aShortRetryAfterDoesNotShortenTheBackoff() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        h.fetcher.script = { source, nth ->
            if (source == LiveSource.Reports && nth == 0) FetchOutcome.RateLimited(1.seconds) else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        h.advance(5.minutes)

        assertTrue(h.fetcher.gaps(LiveSource.Reports).first() >= 40.seconds)
    }

    @Test
    fun any429HalvesTheWholeRateForTwoMinutes() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth ->
            if (source == LiveSource.Comments && nth == 6) FetchOutcome.RateLimited() else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        h.advance(10.minutes)

        val at429 = h.fetcher.to(LiveSource.Comments)[6].at
        assertTrue(h.fetcher.busiestMinute(from = at429, until = at429 + 61.seconds) <= 5)
        assertFalse(h.scheduler.status.value.rateLimited)
        assertTrue(h.fetcher.busiestMinute(from = at429 + 3.minutes) in 8..11)
    }

    @Test
    fun theStatusShowsTheRateLimitWhileItLasts() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth ->
            if (source == LiveSource.Comments && nth == 6) FetchOutcome.RateLimited() else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        var seen = false
        repeat(300) {
            h.advance(1.seconds)
            if (h.scheduler.status.value.rateLimited) seen = true
        }
        assertTrue(seen)
    }

    @Test
    fun aSourceWhoseShapeChangedIsParkedForTenMinutesAndTheOthersGoOn() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth ->
            if (source == LiveSource.Posts && nth == 0) FetchOutcome.BadShape() else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        h.advance(5.minutes)

        assertEquals(1, h.fetcher.to(LiveSource.Posts).size)
        assertIs<SourceAvailability.Parked>(h.scheduler.status.value.sources.getValue(LiveSource.Posts).availability)
        assertTrue(h.fetcher.to(LiveSource.Reports).size > 10)

        h.advance(6.minutes)
        assertTrue(h.fetcher.to(LiveSource.Posts).size >= 2)
        assertTrue(h.fetcher.gaps(LiveSource.Posts).first() >= 10.minutes)
        assertEquals(SourceAvailability.Active, h.scheduler.status.value.sources.getValue(LiveSource.Posts).availability)
    }

    @Test
    fun aFetcherThatThrowsCostsOneBackoffNotTheScheduler() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth ->
            if (source == LiveSource.Reports && nth == 0) error("boom") else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        h.advance(5.minutes)

        assertTrue(h.fetcher.to(LiveSource.Reports).size >= 3)
        assertTrue(h.fetcher.to(LiveSource.Posts).size >= 3)
    }



    @Test
    fun aForbiddenSecondarySourceIsHiddenAndTheRoleIsNeverSignalled() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, _ ->
            if (source == LiveSource.Decisions || source == LiveSource.UsersTotal) FetchOutcome.Forbidden() else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        h.advance(1.hours)

        assertEquals(1, h.fetcher.to(LiveSource.Decisions).size)
        assertEquals(1, h.fetcher.to(LiveSource.UsersTotal).size)
        assertEquals(SourceAvailability.Hidden, h.scheduler.status.value.sources.getValue(LiveSource.Decisions).availability)
        assertEquals(0, h.baseForbidden)
        assertEquals(LivePhase.Running, h.scheduler.status.value.phase)
        assertTrue(h.fetcher.to(LiveSource.Reports).size > 100)
        assertTrue(h.fetcher.to(LiveSource.Posts).size > 100)
    }

    private fun secondaryForbidden(secondary: LiveSource) = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, _ -> if (source == secondary) FetchOutcome.Forbidden() else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.advance(5.minutes)
        assertEquals(0, h.baseForbidden, "$secondary")
        assertEquals(SourceAvailability.Hidden, h.scheduler.status.value.sources.getValue(secondary).availability)
        assertEquals(LivePhase.Running, h.scheduler.status.value.phase)
    }

    @Test fun forbiddenPostsNeverSignalsRoleLoss() = secondaryForbidden(LiveSource.Posts)
    @Test fun forbiddenCommentsNeverSignalsRoleLoss() = secondaryForbidden(LiveSource.Comments)
    @Test fun forbiddenReportsBotNeverSignalsRoleLoss() = secondaryForbidden(LiveSource.ReportsBot)
    @Test fun forbiddenDecisionsNeverSignalsRoleLoss() = secondaryForbidden(LiveSource.Decisions)
    @Test fun forbiddenPosts24hNeverSignalsRoleLoss() = secondaryForbidden(LiveSource.Posts24h)
    @Test fun forbiddenUsersTotalNeverSignalsRoleLoss() = secondaryForbidden(LiveSource.UsersTotal)

    @Test
    fun theTiersShowInTheObservableCadenceOfTheReportsSource() = runTest {
        val h = SchedulerHarness(this, jitter = { 0.5 })
        quietAfterFirstItem(h)
        h.start()
        h.advance(30.minutes)

        fun gapsStartingBetween(from: Duration, to: Duration) =
            h.fetcher.to(LiveSource.Reports).zipWithNext().filter { (a, _) -> a.at >= h.at(from) && a.at < h.at(to) }.map { (a, b) -> b.at - a.at }
        assertTrue(gapsStartingBetween(Duration.ZERO, 2.minutes).all { it.near(20.seconds) })
        assertTrue(gapsStartingBetween(4.minutes, 8.minutes).all { it.near(50.seconds, 15.seconds) })
        assertTrue(gapsStartingBetween(13.minutes, 30.minutes).all { it.near(120.seconds, 30.seconds) })
        assertTrue(gapsStartingBetween(4.minutes, 8.minutes).isNotEmpty() && gapsStartingBetween(13.minutes, 30.minutes).isNotEmpty())
    }

    @Test
    fun aForbiddenBaseSourceSignalsOnceAndStopsEverything() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, _ -> if (source == LiveSource.Reports) FetchOutcome.Forbidden() else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.advance(1.minutes)
        val frozen = h.fetcher.calls.size

        h.advance(1.hours)
        assertEquals(frozen, h.fetcher.calls.size)
        assertEquals(1, h.baseForbidden)
        assertEquals(LivePhase.CapabilityLost, h.scheduler.status.value.phase)
        assertEquals(LiveTier.Paused, h.scheduler.tierNow())

        h.scheduler.resume()
        h.scheduler.refreshNow()
        h.gate.value = false
        h.gate.value = true
        h.advance(10.minutes)
        assertEquals(frozen, h.fetcher.calls.size)
        assertEquals(1, h.baseForbidden)
    }



    @Test
    fun aFirst401AsksTheSessionRefreshOnceAndRetriesOnce() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, nth ->
            if (source == LiveSource.Reports && nth == 0) FetchOutcome.Unauthorized() else FetchOutcome.Success(newItems = 1)
        }
        h.start()
        h.advance(10.minutes)

        assertEquals(1, h.refreshCalls)
        val reports = h.fetcher.to(LiveSource.Reports)
        assertTrue(reports[1].at - reports[0].at < 5.seconds)
        assertTrue(reports.size > 10)
        assertEquals(LivePhase.Running, h.scheduler.status.value.phase)
        assertEquals(0, h.baseForbidden)
    }

    @Test
    fun aSecond401ShowsSessionExpiredStopsAndSendsNoLogout() = runTest {
        val h = SchedulerHarness(this)
        h.fetcher.script = { source, _ -> if (source == LiveSource.Reports) FetchOutcome.Unauthorized() else FetchOutcome.Success(newItems = 1) }
        h.start()
        h.advance(1.minutes)
        val frozen = h.fetcher.calls.size

        h.advance(1.hours)
        assertEquals(frozen, h.fetcher.calls.size)
        assertEquals(2, h.fetcher.to(LiveSource.Reports).size)
        assertEquals(1, h.refreshCalls)
        assertEquals(0, h.baseForbidden)
        assertEquals(LivePhase.SessionExpired, h.scheduler.status.value.phase)

        h.fetcher.script = { _, _ -> FetchOutcome.Success(newItems = 1) }
        h.scheduler.sessionRenewed()
        h.advance(1.minutes)
        assertTrue(h.fetcher.calls.size > frozen)
        assertEquals(LivePhase.Running, h.scheduler.status.value.phase)
    }
}
