package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.Freshness
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.RefreshResult
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.freshness
import pl.hejtownik.core.livewatch.source.LiveBatch
import pl.hejtownik.core.livewatch.source.LiveReportsSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class CommandCenterSessionTest {

    @Test
    fun nothingIsRequestedWhileTheScreenIsNotStarted() = runTest {
        val h = SessionHarness(testScheduler)
        h.session.start()
        h.advance(10.minutes)
        assertEquals(emptyList(), h.fetcher.calls)
        h.session.close()
    }

    @Test
    fun requestsRunOnlyWhileTheScreenIsStarted() = runTest {
        val h = SessionHarness(testScheduler)
        h.startAndOpen()
        h.advance(2.minutes)
        val whileOpen = h.fetcher.calls.size
        assertTrue(whileOpen > 0)
        h.session.setScreenStarted(false)
        h.advance(1.seconds)
        val atStop = h.fetcher.calls.size
        h.advance(30.minutes)
        assertEquals(atStop, h.fetcher.calls.size, "the background sends nothing")
        h.session.setScreenStarted(true)
        h.advance(2.minutes)
        assertTrue(h.fetcher.calls.size > atStop)
        h.session.close()
    }

    @Test
    fun theUsersPauseStopsTheRequestsUntilItIsLifted() = runTest {
        val h = SessionHarness(testScheduler)
        h.startAndOpen()
        h.advance(1.minutes)
        h.session.togglePause()
        h.advance(1.seconds)
        assertTrue(h.session.state.value.userPaused)
        val atPause = h.fetcher.calls.size
        h.advance(10.minutes)
        assertEquals(atPause, h.fetcher.calls.size)
        assertEquals(Freshness.Paused, freshness(h.session.state.value.status, h.clock.now()))
        h.session.togglePause()
        h.advance(2.minutes)
        assertTrue(h.fetcher.calls.size > atPause)
        assertFalse(h.session.state.value.userPaused)
        h.session.close()
    }

    @Test
    fun aForbiddenBaseReadHidesTheModeratorModeOnce() = runTest {
        val h = SessionHarness(testScheduler)
        h.fetcher.script = { source, _ -> if (source == LiveSource.Reports) FetchOutcome.Forbidden() else FetchOutcome.Success() }
        h.startAndOpen()
        h.advance(5.minutes)
        assertEquals(1, h.baseForbidden)
        assertEquals(LivePhase.CapabilityLost, h.session.state.value.status.phase)
        h.session.close()
    }

    @Test
    fun aForbiddenSecondarySourceHidesOnlyItsTile() = runTest {
        val h = SessionHarness(testScheduler)
        h.fetcher.script = { source, _ -> if (source == LiveSource.Comments) FetchOutcome.Forbidden() else FetchOutcome.Success() }
        h.startAndOpen()
        h.advance(5.minutes)
        assertEquals(0, h.baseForbidden, "a secondary 403 must not revoke the moderator mode")
        val state = h.session.state.value
        assertEquals(SourceAvailability.Hidden, state.pulse.comments.source?.availability)
        assertEquals(TileMode.Hidden, tileView(state.pulse.comments, h.clock.now(), state.status.phase).mode)
        assertEquals(TileMode.Normal, tileView(state.pulse.posts, h.clock.now(), state.status.phase).mode)
        val commentCalls = h.fetcher.count(LiveSource.Comments)
        h.advance(10.minutes)
        assertEquals(commentCalls, h.fetcher.count(LiveSource.Comments), "a hidden source is not asked again")
        h.session.close()
    }

    @Test
    fun anExpiredSessionIsSaidAndNeverLogsOut() = runTest {
        val h = SessionHarness(testScheduler)
        h.fetcher.script = { _, _ -> FetchOutcome.Unauthorized() }
        h.startAndOpen()
        h.advance(5.minutes)
        val state = h.session.state.value
        assertEquals(LivePhase.SessionExpired, state.status.phase)
        assertEquals(Freshness.SessionExpired, freshness(state.status, h.clock.now()))
        assertEquals(0, h.baseForbidden)
        assertTrue(h.refreshCalls >= 1, "the shared account refresh runs first")
        val asked = h.fetcher.calls.size
        h.advance(30.minutes)
        assertEquals(asked, h.fetcher.calls.size, "it stops asking")
        h.fetcher.script = { _, _ -> FetchOutcome.Success() }
        h.session.retrySession()
        h.advance(2.minutes)
        assertTrue(h.fetcher.calls.size > asked, "after a renewed session it polls again")
        assertEquals(LivePhase.Running, h.session.state.value.status.phase)
        h.session.close()
    }

    @Test
    fun theRenewalIsAskedAtMostOncePerSecond() = runTest {
        val h = SessionHarness(testScheduler)
        h.fetcher.script = { _, _ -> FetchOutcome.Unauthorized() }
        h.refreshAnswers = false
        h.startAndOpen()
        h.advance(5.minutes)
        val before = h.refreshCalls
        repeat(5) { h.session.retrySession() }
        h.advance(100.milliseconds)
        assertEquals(before + 1, h.refreshCalls, "five taps in a moment ask once")
        h.advance(2.seconds)
        h.session.retrySession()
        h.advance(100.milliseconds)
        assertEquals(before + 2, h.refreshCalls, "a tap a second later asks again")
        h.session.close()
    }

    @Test
    fun comingBackToAnExpiredScreenAsksTheRenewalOnceNotOnEveryStart() = runTest {
        val h = SessionHarness(testScheduler)
        h.fetcher.script = { _, _ -> FetchOutcome.Unauthorized() }
        h.refreshAnswers = false
        h.startAndOpen()
        h.advance(5.minutes)
        val before = h.refreshCalls
        repeat(3) {
            h.session.setScreenStarted(false)
            h.session.setScreenStarted(true)
        }
        h.advance(100.milliseconds)
        assertEquals(before + 1, h.refreshCalls)
        h.session.close()
    }

    @Test
    fun aFailedRenewalKeepsTheSessionExpired() = runTest {
        val h = SessionHarness(testScheduler)
        h.fetcher.script = { _, _ -> FetchOutcome.Unauthorized() }
        h.refreshAnswers = false
        h.startAndOpen()
        h.advance(5.minutes)
        val asked = h.fetcher.calls.size
        h.session.retrySession()
        h.advance(5.minutes)
        assertEquals(asked, h.fetcher.calls.size)
        assertEquals(LivePhase.SessionExpired, h.session.state.value.status.phase)
        h.session.close()
    }

    @Test
    fun theProfileChangesTheCadenceLive() = runTest {
        val h = SessionHarness(testScheduler)
        h.startAndOpen()
        h.session.setProfile(LiveProfile.Oszczedny)
        h.advance(1.seconds)
        assertEquals(LiveProfile.Oszczedny, h.session.state.value.status.profile)
        h.session.close()
    }

    @Test
    fun aManualRefreshIsRateLimitedAndSaysSo() = runTest {
        val h = SessionHarness(testScheduler)
        h.startAndOpen()
        h.advance(1.minutes)
        assertEquals(RefreshResult.Started, h.session.refresh())
        assertEquals(RefreshResult.TooSoon, h.session.refresh())
        h.advance(8.seconds)
        assertFalse(h.session.state.value.refreshing, "the spinner words go once the base source answered")
        h.session.close()
    }

    @Test
    fun theHeroShowsTheTotalWithDeltasFromTheSessionSamples() = runTest {
        val h = SessionHarness(testScheduler)
        h.fetcher.write = { source, now, feed ->
            if (source == LiveSource.Reports) {
                val total = if (now - TestEpoch < 30.minutes) 14 else 17
                feed.reports(LiveReportsSnapshot(total, emptyList(), now))
            } else {
                FakeFetcher.defaultWrite(source, now, feed)
            }
        }
        h.startAndOpen()
        h.advance(5.seconds)
        assertEquals(14, h.session.state.value.pulse.pending.value)
        assertEquals(0, h.session.state.value.pulse.pending.deltaSinceOpen)
        assertNull(h.session.state.value.pulse.pending.deltaHour, "no hour of history yet: an honest null")
        h.advance(2.hours)
        val pending = h.session.state.value.pulse.pending
        assertEquals(17, pending.value)
        assertEquals(3, pending.deltaSinceOpen)
        assertEquals(0, pending.deltaHour, "an hour ago it was already 17")
        assertTrue(pending.series.count { it != null } >= 12)
        h.session.close()
    }

    @Test
    fun theHourlyRatesComeFromItemTimestampsAndCostNoRequestOfTheirOwn() = runTest {
        val h = SessionHarness(testScheduler)
        h.fetcher.write = { source, now, feed ->
            when (source) {
                LiveSource.Posts -> if (feed.posts.value.updatedAt == null) {
                    val ages = listOf(150.minutes, 40.minutes, 30.minutes, 20.minutes, 10.minutes)
                    feed.posts(LiveBatch(ages.mapIndexed { i, age -> post("p$i", now - age) }.sortedByDescending { it.at }, now, baseline = true))
                } else {
                    feed.posts(LiveBatch(emptyList(), now))
                }
                LiveSource.Comments -> if (feed.comments.value.updatedAt == null) {
                    feed.comments(LiveBatch(listOf(comment("c1", now - 5.minutes), comment("c2", now - 3.minutes)), now, baseline = true))
                } else {
                    feed.comments(LiveBatch(emptyList(), now))
                }
                else -> FakeFetcher.defaultWrite(source, now, feed)
            }
        }
        h.startAndOpen()
        h.advance(1.minutes)
        val pulse = h.session.state.value.pulse
        assertEquals(4, pulse.posts.value, "four posts in the last hour")
        assertFalse(pulse.posts.atLeast, "the baseline reached back beyond the hour")
        assertEquals(4, pulse.posts.deltaHour, "none in the hour before")
        assertEquals(2, pulse.comments.value)
        assertTrue(pulse.comments.atLeast, "the baseline of the comments reached back only a few minutes: a floor, not a count")
        assertNull(pulse.comments.deltaHour)
        assertEquals(0, pulse.watch.value)
        assertTrue(pulse.watch.series.isEmpty())
        assertEquals(emptySet(), h.fetcher.calls.toSet() - LiveSource.entries.toSet())
        h.session.close()
    }

    @Test
    fun theFeedIsClearedWhenTheSessionEnds() = runTest {
        val h = SessionHarness(testScheduler)
        h.fetcher.write = { source, now, feed ->
            if (source == LiveSource.Reports) feed.reports(LiveReportsSnapshot(5, emptyList(), now)) else FakeFetcher.defaultWrite(source, now, feed)
        }
        h.startAndOpen()
        h.advance(30.seconds)
        assertNotNull(h.feed.reports.value.total)
        h.session.close()
        assertNull(h.feed.reports.value.total)
        val calls = h.fetcher.calls.size
        h.advance(10.minutes)
        assertEquals(calls, h.fetcher.calls.size)
    }
}
