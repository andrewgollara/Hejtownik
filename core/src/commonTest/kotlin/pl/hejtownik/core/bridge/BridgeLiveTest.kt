package pl.hejtownik.core.bridge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.Freshness
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.LiveTier
import pl.hejtownik.core.livewatch.RefreshResult
import pl.hejtownik.core.livewatch.TestEpoch
import pl.hejtownik.core.livewatch.VirtualClock
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private class FakeHost : BridgeLiveHost {
    val fetched = mutableListOf<LiveSource>()
    var refreshes = 0
    var forbidden = 0
    var answer: (LiveSource) -> BridgeFetchOutcome = { success() }
    var throwOnFetch = false

    override suspend fun fetch(source: LiveSource): BridgeFetchOutcome {
        fetched += source
        if (throwOnFetch) error("host failure")
        return answer(source)
    }

    override suspend fun refreshSession() {
        refreshes++
    }

    override fun onBaseForbidden() {
        forbidden++
    }

    override fun localDay(epochMillis: Long): Long = epochMillis / 86_400_000L
}

private fun success(items: Int = 0) = BridgeFetchOutcome(BridgeFetchKind.Success, items, BridgeLiveNone.VALUE, false, BridgeLiveNone.REQUESTS)

private fun failure(kind: BridgeFetchKind, offline: Boolean = false) = BridgeFetchOutcome(kind, 0, BridgeLiveNone.VALUE, offline, BridgeLiveNone.REQUESTS)

private fun sourceStatus(
    lastSuccessAtMillis: Long,
    failures: Int = 0,
    lastFailure: FailureKind? = null,
    availability: BridgeAvailabilityKind = BridgeAvailabilityKind.Active,
) = BridgeSourceStatus(LiveSource.Reports, lastSuccessAtMillis, BridgeTime.NONE, failures, lastFailure, 60_000, availability, BridgeTime.NONE)

private fun liveStatus(
    source: BridgeSourceStatus,
    phase: LivePhase = LivePhase.Running,
    tier: LiveTier = LiveTier.Hot,
    capReached: Boolean = false,
) = BridgeLiveStatus(phase, tier, LiveProfile.Zwykly, false, 1, 0, 2000, capReached, false, listOf(source))

@OptIn(ExperimentalCoroutinesApi::class)
class BridgeLiveTest {

    private val epoch = TestEpoch.toEpochMilliseconds()

    private fun kotlinx.coroutines.test.TestScope.build(host: FakeHost, config: BridgeLiveConfig = BridgeLiveConfig()) =
        BridgeLiveScheduler(config, host, backgroundScope, VirtualClock(testScheduler), Random(7)::nextDouble)

    private fun kotlinx.coroutines.test.TestScope.advance(by: kotlin.time.Duration) {
        advanceTimeBy(by)
        runCurrent()
    }

    @Test
    fun theGateStartsClosedSoNothingIsSentUntilItOpens() = runTest {
        val host = FakeHost()
        val scheduler = build(host)
        scheduler.start()
        assertTrue(scheduler.isRunning)
        runCurrent()
        advance(10.minutes)

        assertEquals(emptyList(), host.fetched)
        assertEquals(LivePhase.GateClosed, scheduler.status().phase)

        scheduler.setGateOpen(true)
        runCurrent()
        assertEquals(LivePhase.Running, scheduler.status().phase)
        advance(1.minutes)
        assertTrue(host.fetched.isNotEmpty())
        assertEquals(LiveSource.Reports, host.fetched.first())
    }

    @Test
    fun theStatusSnapshotIsFlatAndAnObserverGetsEveryChange() = runTest {
        val host = FakeHost()
        host.answer = { success(items = 1) }
        val scheduler = build(host, BridgeLiveConfig().apply { profile = LiveProfile.Czujny })
        val seen = mutableListOf<BridgeLiveStatus>()
        val subscription = scheduler.observeStatus { seen += it }
        scheduler.setGateOpen(true)
        scheduler.start()
        runCurrent()
        advance(2.minutes)

        val status = scheduler.status()
        assertEquals(LiveProfile.Czujny, status.profile)
        assertEquals(LiveSource.entries.toSet(), status.sources.map { it.source }.toSet())
        val reports = status.sources.single { it.source == LiveSource.Reports }
        assertEquals(BridgeAvailabilityKind.Active, reports.availability)
        assertTrue(reports.lastSuccessAtMillis >= epoch)
        assertTrue(reports.intervalMillis > 0)
        assertTrue(seen.size >= 2)
        assertEquals(status.usedToday, seen.last().usedToday)

        subscription.cancel()
        val count = seen.size
        scheduler.pause()
        runCurrent()
        assertEquals(count, seen.size)
    }

    @Test
    fun pauseResumeAndRefreshGoThroughTheCoreRules() = runTest {
        val host = FakeHost()
        val scheduler = build(host)
        assertEquals(RefreshResult.NotRunning, scheduler.refreshNow())

        scheduler.setGateOpen(true)
        scheduler.start()
        runCurrent()
        assertEquals(RefreshResult.Started, scheduler.refreshNow())
        assertEquals(RefreshResult.TooSoon, scheduler.refreshNow())

        scheduler.pause()
        runCurrent()
        assertEquals(LivePhase.Paused, scheduler.status().phase)
        scheduler.resume()
        runCurrent()
        assertEquals(LivePhase.Running, scheduler.status().phase)
    }

    @Test
    fun disabledSourcesAreNeverFetched() = runTest {
        val host = FakeHost()
        val scheduler = build(host)
        scheduler.setEnabled(listOf(LiveSource.Reports))
        scheduler.setGateOpen(true)
        scheduler.start()
        runCurrent()
        advance(10.minutes)

        assertTrue(host.fetched.isNotEmpty())
        assertEquals(setOf(LiveSource.Reports), host.fetched.toSet())
        val disabled = scheduler.status().sources.filter { it.source != LiveSource.Reports }
        assertTrue(disabled.all { it.availability == BridgeAvailabilityKind.Disabled })
    }

    @Test
    fun aForbiddenBaseSourceCallsTheHostOnceAndStopsPolling() = runTest {
        val host = FakeHost()
        host.answer = { failure(BridgeFetchKind.Forbidden) }
        val scheduler = build(host)
        scheduler.setGateOpen(true)
        scheduler.start()
        runCurrent()
        advance(10.minutes)

        assertEquals(1, host.forbidden)
        assertEquals(LivePhase.CapabilityLost, scheduler.status().phase)
        assertEquals(1, host.fetched.size)
    }

    @Test
    fun anUnauthorizedAnswerAsksTheHostToRefreshTheSession() = runTest {
        val host = FakeHost()
        var first = true
        host.answer = {
            if (first) {
                first = false
                failure(BridgeFetchKind.Unauthorized)
            } else {
                success()
            }
        }
        val scheduler = build(host)
        scheduler.setGateOpen(true)
        scheduler.start()
        runCurrent()
        advance(2.minutes)

        assertEquals(1, host.refreshes)
        assertEquals(LivePhase.Running, scheduler.status().phase)
    }

    @Test
    fun aHostThatThrowsDoesNotKillThePollerAndCountsAsAFailure() = runTest {
        val host = FakeHost()
        host.throwOnFetch = true
        val scheduler = build(host)
        scheduler.setGateOpen(true)
        scheduler.start()
        runCurrent()
        advance(10.minutes)

        assertTrue(scheduler.isRunning)
        assertTrue(host.fetched.size > 1)
        assertTrue(scheduler.status().sources.single { it.source == LiveSource.Reports }.consecutiveFailures > 0)
    }

    @Test
    fun stopEndsThePollingAndStartRunsItAgain() = runTest {
        val host = FakeHost()
        val scheduler = build(host)
        scheduler.setGateOpen(true)
        scheduler.start()
        runCurrent()
        advance(1.minutes)
        scheduler.stop()
        runCurrent()
        assertFalse(scheduler.isRunning)
        val before = host.fetched.size
        advance(10.minutes)
        assertEquals(before, host.fetched.size)

        scheduler.start()
        runCurrent()
        advance(2.minutes)
        assertTrue(scheduler.isRunning)
        assertTrue(host.fetched.size > before)
    }

    @Test
    fun restoredUsageCarriesIntoTheStatusOfTheSameDay() = runTest {
        val host = FakeHost()
        val config = BridgeLiveConfig().apply {
            restoredUsageDay = epoch / 86_400_000L
            restoredUsageCount = 123
        }
        val scheduler = build(host, config)
        assertEquals(123, scheduler.status().usedToday)
    }

    @Test
    fun freshnessFollowsTheCoreRulesFromAFlatStatus() {
        val now = 10_000_000L
        val hot = liveStatus(sourceStatus(lastSuccessAtMillis = now - 10_000))
        assertEquals(Freshness.Live, BridgeLive.freshness(hot, now))
        assertEquals(Freshness.Calm, BridgeLive.freshness(liveStatus(sourceStatus(now - 10_000), tier = LiveTier.Warm), now))
        assertEquals(Freshness.Stale, BridgeLive.freshness(liveStatus(sourceStatus(now - 130_000)), now))
        assertEquals(
            Freshness.Offline,
            BridgeLive.freshness(liveStatus(sourceStatus(now - 70_000, failures = 1, lastFailure = FailureKind.Offline)), now),
        )
        assertEquals(Freshness.Paused, BridgeLive.freshness(liveStatus(sourceStatus(now), phase = LivePhase.Paused), now))
        assertEquals(Freshness.SessionExpired, BridgeLive.freshness(liveStatus(sourceStatus(now), phase = LivePhase.SessionExpired), now))
        assertEquals(Freshness.DayLimit, BridgeLive.freshness(liveStatus(sourceStatus(now), capReached = true), now))
    }

    @Test
    fun theSnapshotOfARunningSchedulerFeedsFreshnessDirectly() = runTest {
        val host = FakeHost()
        host.answer = { success(items = 1) }
        val scheduler = build(host)
        scheduler.setGateOpen(true)
        scheduler.start()
        runCurrent()
        advance(30.seconds)

        val nowMillis = epoch + testScheduler.currentTime
        assertEquals(Freshness.Live, BridgeLive.freshness(scheduler.status(), nowMillis))
        assertEquals(Freshness.Stale, BridgeLive.freshness(scheduler.status(), nowMillis + 30.minutes.inWholeMilliseconds))
    }

    @Test
    fun aFetchOutcomeMapsToTheCoreOutcome() {
        val limited = BridgeFetchOutcome(BridgeFetchKind.RateLimited, 0, 30_000, false, 3).toCore()
        assertEquals(
            pl.hejtownik.core.livewatch.FetchOutcome.RateLimited(retryAfter = 30.seconds, requests = 3),
            limited,
        )
        assertEquals(
            pl.hejtownik.core.livewatch.FetchOutcome.Unavailable(offline = true, requests = null),
            failure(BridgeFetchKind.Unavailable, offline = true).toCore(),
        )
        assertEquals(pl.hejtownik.core.livewatch.FetchOutcome.Success(2, null), success(2).toCore())
        assertEquals(pl.hejtownik.core.livewatch.FetchOutcome.RateLimited(null, null), failure(BridgeFetchKind.RateLimited).toCore())
    }
}
