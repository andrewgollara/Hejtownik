package pl.hejtownik.core.livewatch.demo

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.hot.Heat
import pl.hejtownik.core.livewatch.hot.HotSpots
import pl.hejtownik.core.livewatch.hot.HotThreads
import pl.hejtownik.core.livewatch.hot.StaffActivity
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.livewatch.Freshness
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.LiveScheduler
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.TestEpoch
import pl.hejtownik.core.livewatch.VirtualClock
import pl.hejtownik.core.livewatch.freshness
import pl.hejtownik.core.livewatch.source.LiveFeed
import pl.hejtownik.core.livewatch.source.LiveItem
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.LiveTextScan
import pl.hejtownik.core.livewatch.source.ScanText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class DemoScenarioTest {

    private class Run(val scope: TestScope, seed: Long = DemoScenario.SEED, val scanned: MutableList<Pair<LiveItem, ScanText>> = mutableListOf()) {
        val clock = VirtualClock(scope.testScheduler)
        val feed = LiveFeed()
        val fetcher = DemoLiveFetcher(clock, feed, scan = LiveTextScan { item, text -> scanned += item to text }, seed = seed)
        val gate = MutableStateFlow(true)
        val scheduler = LiveScheduler(
            fetcher = fetcher,
            clock = clock,
            gate = gate,
            dayOf = fetcher::dayOf,
            random = kotlin.random.Random(3)::nextDouble,
            refreshSession = {},
        )

        init {
            scope.backgroundScope.launch { scheduler.run() }
            scope.runCurrent()
        }

        fun step(by: Duration) {
            scope.advanceTimeBy(by)
            scope.runCurrent()
        }
    }

    @Test
    fun theSameSeedGivesTheSameWorldAndAnotherSeedAnotherOne() {
        val a = DemoTimeline.build(DemoScenario.SEED, TestEpoch)
        val b = DemoTimeline.build(DemoScenario.SEED, TestEpoch)
        val c = DemoTimeline.build(DemoScenario.SEED + 1, TestEpoch)
        fun fingerprint(t: DemoTimeline) = t.posts.map { it.live.uuid + it.live.at + it.live.title } + t.reports.map { it.live.uuid + it.resolvedAt + it.live.reason }
        assertEquals(fingerprint(a), fingerprint(b))
        assertNotEquals(fingerprint(a), fingerprint(c))
    }

    @Test
    fun theQueueRisesInTheSurgeAndFallsAgain() {
        val t = DemoTimeline.build(DemoScenario.SEED, TestEpoch)
        fun pending(minutes: Double) = t.pendingAt(TestEpoch + (minutes * 60).seconds).size
        assertEquals(9, pending(0.0))
        assertTrue(pending(4.5) >= 28, "the surge fills the queue: ${pending(4.5)}")
        assertTrue(pending(6.0) <= 17, "the queue is worked down: ${pending(6.0)}")
        assertTrue(pending(4.5) > pending(0.0) && pending(6.0) < pending(4.5))
    }

    @Test
    fun everythingIsInventedAndHasBothKindsOfBotSuggestion() {
        val t = DemoTimeline.build(DemoScenario.SEED, TestEpoch)
        assertTrue(t.posts.all { it.live.author.startsWith("demo_") && it.live.title.isNotBlank() })
        assertTrue(t.comments.all { it.live.author.startsWith("demo_") })
        val bot = t.reports.mapNotNull { it.live.botDecision }.toSet()
        assertEquals(setOf("resolve", "reject"), bot)
        val agreed = t.reports.mapNotNull { it.live.botAgreed }.toSet()
        assertEquals(setOf(true, false), agreed)
        assertTrue(t.reports.any { it.live.fromAutomoderator })
        assertTrue(t.posts.count { it.scan.title in DemoTexts.watchPosts.map { w -> w.first } } >= 5, "texts a word list would catch")
    }

    @Test
    fun theSurgeBringsOneBoilingThreadAndOneThatWarmsUp() {
        val t = DemoTimeline.build(DemoScenario.SEED, TestEpoch)
        val at = TestEpoch + 270.seconds
        val comments = t.comments.map { it.live }.filter { it.at <= at }
        val posts = t.posts.map { it.live }.filter { it.at <= at }

        val threads = HotThreads.compute(comments, posts, at, reach = TestEpoch - 3.minutes * 60, overflowed = false).threads

        assertEquals(DemoTimeline.HOT_THREAD, threads.first().slug)
        assertTrue(threads.first().heat >= Heat.Hot, "the boiling thread: ${threads.first()}")
        assertTrue(threads.first().explicit > 0 && threads.first().reports > 0, "it has explicit words and an open report")
        assertTrue(threads.any { it.slug == DemoTimeline.WARM_THREAD }, "and a second one that is only warming up")
        assertNotNull(threads.first().title, "the post stream names it")
    }

    @Test
    fun theBurstOfPostsMakesTheHotCommunityAndTagHotAgainstTheDemoHistory() {
        val t = DemoTimeline.build(DemoScenario.SEED, TestEpoch)
        val at = TestEpoch + 270.seconds
        val clock = pl.hejtownik.core.testing.TestClock(at)
        val history = LiveHistory(clock)
        history.restore(DemoHistory.snapshot(at))
        DemoHistory.fillRecent(history, at)

        for (post in t.posts.map { it.live }.filter { it.at <= at && it.at > at - 3.hours }) {
            history.record(HistoryMetric.Posts, 1, at = post.at)
            history.record(HistoryMetric.CommunityPosts, 1, label = post.community!!, at = post.at)
            post.tags.forEach { history.record(HistoryMetric.TagPosts, 1, label = it, at = post.at) }
        }
        var tick = at - 3.hours
        while (tick <= at) {
            history.record(HistoryMetric.Posts, 0, at = tick)
            tick += 5.minutes
        }

        val snapshot = HotSpots.compute(history, t.posts.map { it.live }.filter { it.at <= at }, at)

        assertTrue(snapshot.baselineKnown, "the demo history has the three hours before")
        val hot = snapshot.spots.filter { it.hot }.map { it.name }
        assertTrue(DemoTexts.HOT_COMMUNITY in hot, "the community of the burst is hot: ${snapshot.spots}")
        assertTrue(DemoTexts.HOT_TAG in hot, "and so is its tag: ${snapshot.spots}")
        assertTrue(snapshot.spots.any { !it.hot }, "the others are not")
    }

    @Test
    fun theDemoDecisionsCoverADayWithFiledTimesAndModerators() {
        val t = DemoTimeline.build(DemoScenario.SEED, TestEpoch)
        val at = TestEpoch + 6.minutes
        val known = t.decisions.filter { it.at!! <= at }

        val admin = StaffActivity.view(known, at, ModeratorLevel.Admin, optIn = true)
        val junior = StaffActivity.view(known, at, ModeratorLevel.Moderator1, optIn = true)

        assertTrue(admin.summary.count >= 40, "a believable day: ${admin.summary.count}")
        assertNotNull(admin.summary.medianWait)
        assertEquals(DemoTexts.moderators.toSet(), admin.breakdown!!.map { it.name }.toSet())
        assertNull(junior.breakdown)
        assertTrue(known.all { it.moderator?.startsWith("demo_") == true && it.reportedAt != null })
    }

    @Test
    fun theFirstReadOfDecisionsIsTheNewestPageOfEachList() = runTest {
        val feed = LiveFeed()
        val clock = VirtualClock(testScheduler)
        val fetcher = DemoLiveFetcher(clock, feed)
        advanceTimeBy(2.minutes)
        fetcher.fetch(LiveSource.Decisions)

        val held = feed.decisions.value.items
        assertTrue(held.count { it.rejected } <= 20 && held.count { !it.rejected } <= 20)
        assertTrue(held.count { !it.rejected } == 20, "more than a page of upheld ones exist: the list is a full page")
    }

    @Test
    fun theSessionPlaysEveryStateOfThePanelInOrder() = runTest {
        val run = Run(this)
        val seen = linkedSetOf<Freshness>()
        val phases = linkedSetOf<DemoPhase>()
        var sawRateLimit = false
        var maxPending = 0
        var renewed = false
        repeat(20 * 60) {
            run.step(1.seconds)
            val now = run.clock.now()
            val status = run.scheduler.status.value
            seen += freshness(status, now)
            phases += run.fetcher.phase.value
            if (status.sources.values.any { it.lastFailure == FailureKind.RateLimited }) sawRateLimit = true
            maxPending = maxOf(maxPending, run.feed.reports.value.total ?: 0)
            if (status.phase == LivePhase.SessionExpired && run.fetcher.sessionRenewable.value && !renewed) {
                renewed = true
                run.scheduler.sessionRenewed()
            }
        }
        assertEquals(DemoPhase.entries.toList(), phases.toList(), "every stage is reached, in order")
        for (state in listOf(Freshness.Live, Freshness.Stale, Freshness.Offline, Freshness.SessionExpired, Freshness.DayLimit)) {
            assertTrue(state in seen, "$state was never shown, saw $seen")
        }
        assertTrue(sawRateLimit, "a 429 was shown")
        assertTrue(maxPending >= 28)
        assertEquals(SourceAvailability.Hidden, run.scheduler.status.value.sources.getValue(LiveSource.Comments).availability)
        assertTrue(renewed)
        assertTrue(!run.scheduler.status.value.dayCapReached, "the new day ended the limit")
        assertTrue(run.feed.posts.value.items.isNotEmpty() && run.feed.comments.value.items.isNotEmpty())
        assertTrue(run.scanned.isNotEmpty(), "the watch seam sees the invented texts")
    }

    @Test
    fun aSecondRunFromTheSameOriginAnswersTheSame() = runTest {
        suspend fun playOnce(): List<String> {
            val feed = LiveFeed()
            val fetcher = DemoLiveFetcher(VirtualClock(testScheduler), feed)
            val out = mutableListOf(fetcher.fetch(LiveSource.Reports).toString(), fetcher.fetch(LiveSource.Posts).toString())
            out += feed.posts.value.items.map { (it as LivePost).uuid }
            out += feed.reports.value.items.map { it.uuid }
            return out
        }
        assertEquals(playOnce(), playOnce())
    }

    @Test
    fun faultsDoNotOverlapAndEachNeedsTheClock() {
        val froms = DemoScenario.stages.map { it.from }
        assertEquals(froms.sorted(), froms)
        assertTrue(froms.last() < 13.minutes)
        assertTrue(DemoScenario.stages.map { it.phase } == DemoPhase.entries.drop(3))
    }
}
