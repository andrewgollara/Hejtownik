package pl.hejtownik.core.livewatch.demo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.LiveFetcher
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.source.CounterReading
import pl.hejtownik.core.livewatch.source.LiveBatch
import pl.hejtownik.core.livewatch.source.LiveCounter
import pl.hejtownik.core.livewatch.source.LiveFeedSink
import pl.hejtownik.core.livewatch.source.LiveItem
import pl.hejtownik.core.livewatch.source.LiveReportsSnapshot
import pl.hejtownik.core.livewatch.source.LiveTextScan
import pl.hejtownik.core.livewatch.source.ScanText
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

class DemoLiveFetcher(
    private val clock: Clock,
    private val sink: LiveFeedSink,
    private val scan: LiveTextScan? = null,
    seed: Long = DemoScenario.SEED,
    private val origin: Instant = clock.now(),
) : LiveFetcher {
    private val timeline = DemoTimeline.build(seed, origin)

    private val mutablePhase = MutableStateFlow(DemoPhase.Calm)
    private val sessionOk = MutableStateFlow(true)
    private val newDayAt = MutableStateFlow<Instant?>(null)

    private var nextStage = 0
    private var active: DemoScenario.Stage? = null
    private var served = 0
    private var recovered = true

    private var postsAt = -1
    private var commentsAt = -1
    private var decisionsAt = -1
    private var reportsSeenAt: Instant? = null

    val phase: StateFlow<DemoPhase> = mutablePhase.asStateFlow()

    val sessionRenewable: StateFlow<Boolean> = sessionOk.asStateFlow()

    fun dayOf(at: Instant): Long = newDayAt.value?.let { if (at >= it) 1L else 0L } ?: 0L

    override suspend fun fetch(source: LiveSource): FetchOutcome {
        val now = clock.now()
        val elapsed = now - origin
        startStageIfDue(elapsed)
        active?.let { stage -> fault(stage, source, now)?.let { return it } }
        return read(source, now)
    }

    private fun startStageIfDue(elapsed: Duration) {
        if (active != null) return
        val stage = DemoScenario.stages.getOrNull(nextStage)
        if (stage == null || elapsed < stage.from || !recovered) {
            if (nextStage == 0) mutablePhase.value = DemoScenario.quietPhase(elapsed)
            return
        }
        nextStage++
        active = stage
        served = 0
        mutablePhase.value = stage.phase
        if (stage.fault == DemoScenario.Fault.Session) sessionOk.value = false
    }

    private fun finish() {
        active = null
        recovered = false
        sessionOk.value = true
    }

    private fun fault(stage: DemoScenario.Stage, source: LiveSource, now: Instant): FetchOutcome? = when (stage.fault) {
        DemoScenario.Fault.RateLimit -> {
            finish()
            FetchOutcome.RateLimited(retryAfter = DemoScenario.retryAfter, requests = 1)
        }
        DemoScenario.Fault.Server -> failing(stage, source) { FetchOutcome.Unavailable(offline = false, requests = 1) }
        DemoScenario.Fault.Offline -> failing(stage, source) { FetchOutcome.Unavailable(offline = true, requests = 1) }
        DemoScenario.Fault.Session -> if (source == LiveSource.Reports) failing(stage, source) { FetchOutcome.Unauthorized(requests = 1) } else null
        DemoScenario.Fault.DayLimit -> if (source == LiveSource.Reports) {
            val answer = read(source, now)
            newDayAt.value = now + DemoScenario.dayLimitLasts
            finish()
            if (answer is FetchOutcome.Success) answer.copy(requests = DemoScenario.DAY_LIMIT_SPEND) else answer
        } else {
            null
        }
        DemoScenario.Fault.Refusal -> if (source == LiveSource.Comments) {
            finish()
            FetchOutcome.Forbidden(requests = 1)
        } else {
            null
        }
    }

    private fun failing(stage: DemoScenario.Stage, source: LiveSource, outcome: () -> FetchOutcome): FetchOutcome {
        if (source == LiveSource.Reports && ++served >= stage.failures) finish()
        return outcome()
    }

    private fun read(source: LiveSource, now: Instant): FetchOutcome {
        val outcome = when (source) {
            LiveSource.Reports -> reports(now)
            LiveSource.Posts -> posts(now)
            LiveSource.Comments -> comments(now)
            LiveSource.Decisions -> decisions(now)
            LiveSource.ReportsBot -> counter(LiveCounter.BotPendingReports, timeline.pendingAt(now).count { it.botDecision != null }, now)
            LiveSource.Posts24h -> counter(LiveCounter.Posts24h, POSTS_BEFORE + timeline.posts.count { it.live.at <= now }, now)
            LiveSource.UsersTotal -> counter(LiveCounter.UsersTotal, USERS_BASE + ((now - origin).inWholeMinutes.toInt() * 2).coerceAtLeast(0), now)
        }
        if (source == LiveSource.Reports && outcome is FetchOutcome.Success) recovered = true
        return outcome
    }

    private fun reports(now: Instant): FetchOutcome {
        val pending = timeline.pendingAt(now)
        val seenAt = reportsSeenAt
        val first = seenAt == null
        val shown = pending.take(if (first) BASELINE_REPORTS else REPORTS)
        val news = if (seenAt == null) 0 else timeline.reports.count { r -> !r.historic && r.live.at!! > seenAt && r.live.at!! <= now }
        reportsSeenAt = now
        sink.reports(LiveReportsSnapshot(total = pending.size, items = shown, at = now))
        return FetchOutcome.Success(newItems = news)
    }

    private fun posts(now: Instant): FetchOutcome {
        val upTo = timeline.posts.count { it.live.at <= now }
        val baseline = postsAt < 0
        val from = if (baseline) maxOf(0, upTo - BASELINE_POSTS) else postsAt
        val taken = timeline.posts.subList(minOf(from, upTo), upTo)
        val cut = if (taken.size > POSTS_PER_TICK && !baseline) taken.takeLast(POSTS_PER_TICK) else taken
        val missed = taken.size - cut.size
        postsAt = upTo
        sink.posts(LiveBatch(cut.map { it.live }.asReversed(), now, baseline, gap = missed > 0, missedAtLeast = missed))
        cut.forEach { scanSafely(it.live, it.scan) }
        return FetchOutcome.Success(newItems = if (baseline) 0 else cut.size)
    }

    private fun comments(now: Instant): FetchOutcome {
        val upTo = timeline.comments.count { it.live.at <= now }
        val baseline = commentsAt < 0
        val from = if (baseline) maxOf(0, upTo - BASELINE_COMMENTS) else commentsAt
        val taken = timeline.comments.subList(minOf(from, upTo), upTo)
        val cut = if (taken.size > COMMENTS_PER_TICK && !baseline) taken.takeLast(COMMENTS_PER_TICK) else taken
        val missed = taken.size - cut.size
        commentsAt = upTo
        sink.comments(LiveBatch(cut.map { it.live }.asReversed(), now, baseline, gap = missed > 0, missedAtLeast = missed))
        cut.forEach { scanSafely(it.live, it.scan) }
        return FetchOutcome.Success(newItems = if (baseline) 0 else cut.size)
    }

    private fun decisions(now: Instant): FetchOutcome {
        val upTo = timeline.decisions.count { (it.at ?: Instant.DISTANT_FUTURE) <= now }
        val baseline = decisionsAt < 0
        val known = timeline.decisions.subList(0, upTo)

        val taken = if (baseline) {
            (known.filter { !it.rejected }.takeLast(BASELINE_DECISIONS) + known.filter { it.rejected }.takeLast(BASELINE_DECISIONS)).sortedBy { it.at }
        } else {
            known.subList(minOf(decisionsAt, upTo), upTo)
        }
        decisionsAt = upTo
        sink.decisions(LiveBatch(taken.asReversed(), now, baseline))
        return FetchOutcome.Success(newItems = if (baseline) 0 else taken.size)
    }

    private fun counter(counter: LiveCounter, value: Int, now: Instant): FetchOutcome {
        sink.counter(counter, CounterReading(value, now))
        return FetchOutcome.Success()
    }

    private fun scanSafely(item: LiveItem, text: ScanText) {
        val scanner = scan ?: return
        try {
            scanner.scan(item, text)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val BASELINE_POSTS = 30
        const val BASELINE_COMMENTS = 30
        const val BASELINE_DECISIONS = 20
        const val BASELINE_REPORTS = 20
        const val REPORTS = 10
        const val POSTS_PER_TICK = 30
        const val COMMENTS_PER_TICK = 90
        const val POSTS_BEFORE = 560
        const val USERS_BASE = 48_120
    }
}
