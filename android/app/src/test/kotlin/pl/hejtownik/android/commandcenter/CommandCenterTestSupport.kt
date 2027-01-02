package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.LiveFetcher
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.source.CounterReading
import pl.hejtownik.core.livewatch.source.LiveBatch
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveFeed
import pl.hejtownik.core.livewatch.source.LiveFlags
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.LiveReportsSnapshot
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

internal val TestEpoch: Instant = Instant.fromEpochMilliseconds(20_726L * 86_400_000L)

@OptIn(ExperimentalCoroutinesApi::class)
internal class VirtualClock(private val scheduler: TestCoroutineScheduler) : Clock {
    override fun now(): Instant = TestEpoch + scheduler.currentTime.milliseconds
}

internal fun post(uuid: String, at: Instant) = LivePost(
    uuid = uuid, slug = "s-$uuid", at = at, author = "demo_a", title = "t", excerpt = "e", community = null, tags = emptyList(), flags = LiveFlags(),
)

internal fun comment(uuid: String, at: Instant) = LiveComment(
    uuid = uuid, postSlug = "s", at = at, author = "demo_a", postTitle = null, excerpt = "e", flags = LiveFlags(),
)

internal class FakeFetcher(private val clock: Clock, val feed: LiveFeed) : LiveFetcher {
    val calls = mutableListOf<LiveSource>()
    var script: (source: LiveSource, nth: Int) -> FetchOutcome = { _, _ -> FetchOutcome.Success() }
    var write: (source: LiveSource, now: Instant, feed: LiveFeed) -> Unit = { source, now, feed -> defaultWrite(source, now, feed) }

    override suspend fun fetch(source: LiveSource): FetchOutcome {
        val nth = calls.count { it == source }
        calls += source
        val outcome = script(source, nth)
        if (outcome is FetchOutcome.Success) write(source, clock.now(), feed)
        return outcome
    }

    fun count(source: LiveSource): Int = calls.count { it == source }

    companion object {
        fun defaultWrite(source: LiveSource, now: Instant, feed: LiveFeed) {
            when (source) {
                LiveSource.Reports -> feed.reports(LiveReportsSnapshot(total = 0, items = emptyList(), at = now))
                LiveSource.Posts -> feed.posts(LiveBatch(emptyList(), now, baseline = false))
                LiveSource.Comments -> feed.comments(LiveBatch(emptyList(), now, baseline = false))
                LiveSource.Posts24h -> feed.counter(pl.hejtownik.core.livewatch.source.LiveCounter.Posts24h, CounterReading(0, now))
                else -> Unit
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class SessionHarness(
    val scheduler: TestCoroutineScheduler,
    profile: LiveProfile = LiveProfile.Zwykly,
) {
    val clock = VirtualClock(scheduler)
    val feed = LiveFeed()
    val history = LiveHistory(clock)
    val fetcher = FakeFetcher(clock, feed)
    var refreshCalls = 0
    var refreshAnswers = true
    var baseForbidden = 0

    val session = CommandCenterSession(
        fetcher = fetcher,
        feed = feed,
        history = history,
        clock = clock,
        dispatcher = StandardTestDispatcher(scheduler),
        dayOf = { it.toEpochMilliseconds() / 86_400_000L },
        profile = profile,
        refreshSession = {
            refreshCalls++
            refreshAnswers
        },
        onBaseForbidden = { baseForbidden++ },
    )

    fun advance(by: Duration) {
        scheduler.advanceTimeBy(by)
        scheduler.runCurrent()
    }

    fun startAndOpen() {
        session.start()
        scheduler.runCurrent()
        session.setScreenStarted(true)
        scheduler.runCurrent()
    }
}
