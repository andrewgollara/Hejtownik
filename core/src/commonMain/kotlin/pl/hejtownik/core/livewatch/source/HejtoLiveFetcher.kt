package pl.hejtownik.core.livewatch.source

import kotlinx.coroutines.CancellationException
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.LiveFetcher
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.RequestSpacer
import pl.hejtownik.core.livewatch.toFetchOutcome
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportStatus
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class HejtoLiveFetcher(
    private val reads: LiveReads,
    private val sink: LiveFeedSink,
    private val clock: Clock,
    private val scan: LiveTextScan? = null,
    private val logger: CoreLogger = CoreLogger.None,
    private val random: () -> Double = { Random.nextDouble() },
    private val maxPages: Int = MAX_PAGES,
    private val staffNames: () -> Boolean = { false },
    private val mayContinue: () -> Boolean = { true },
) : LiveFetcher {

    private val postCursor = StreamCursor(clock)
    private val commentCursor = StreamCursor(clock)
    private val reportCursor = StreamCursor(clock)
    private val decisionCursor = StreamCursor(clock)
    private var baseOkAt: Instant? = null

    var skippedItems: Long = 0
        private set

    init {
        require(maxPages >= 1) { "maxPages must be at least 1" }
    }

    fun reset() {
        listOf(postCursor, commentCursor, reportCursor, decisionCursor).forEach { it.reset() }
        baseOkAt = null
    }

    override suspend fun fetch(source: LiveSource): FetchOutcome {
        if (!reads.permitted) return FetchOutcome.Forbidden(requests = 0).also { log(source, it, 0) }
        val skippedBefore = skippedItems
        val spacer = RequestSpacer(clock, random)
        val outcome = when (source) {
            LiveSource.Reports -> fetchReports(spacer)
            LiveSource.Posts -> fetchPosts(spacer)
            LiveSource.Comments -> fetchComments(spacer)
            LiveSource.ReportsBot -> fetchCounter(source, spacer, LiveCounter.BotPendingReports) { reads.botPendingTotal() }
            LiveSource.Decisions -> fetchDecisions(spacer)
            LiveSource.Posts24h -> fetchCounter(source, spacer, LiveCounter.Posts24h) { reads.posts24hTotal() }
            LiveSource.UsersTotal -> fetchCounter(source, spacer, LiveCounter.UsersTotal) { reads.usersTotal() }
        }
        if (source.isBase) {
            if (outcome is FetchOutcome.Success) {
                baseOkAt = clock.now()
            } else if (outcome is FetchOutcome.Unauthorized || outcome is FetchOutcome.Forbidden) {
                baseOkAt = null
            }
        }
        log(source, outcome, (skippedItems - skippedBefore).toInt())
        return outcome
    }

    private fun failure(source: LiveSource, error: ApiError, requests: Int): FetchOutcome {
        val outcome = error.toFetchOutcome()
        if (outcome is FetchOutcome.Unauthorized && !source.isBase) {
            val ok = baseOkAt
            if (ok != null && clock.now() - ok <= BASE_RECENT) return FetchOutcome.Forbidden(requests = requests)
        }
        return outcome.withRequests(requests)
    }

    private suspend fun fetchPosts(spacer: RequestSpacer): FetchOutcome {
        val read = readStream(
            postCursor, spacer, POSTS_BASELINE_LIMIT, POSTS_LIMIT, { page, limit -> reads.newestPosts(page, limit) }, { it.liveKey() }, { it.createdAt },
        )
        return when (read) {
            is StreamRead.Failed -> failure(LiveSource.Posts, read.error, read.requests)
            is StreamRead.Done -> {
                val now = clock.now()
                val pairs = read.fresh.map { it to it.toLive(now) }.sortedByDescending { it.second.at }
                sink.posts(LiveBatch(pairs.map { it.second }, now, read.baseline, read.gap, read.missedAtLeast, read.refreshed.map { it.toLive(now) }))
                scan?.let { scanner -> pairs.forEach { (post, live) -> scanSafely(scanner, live, post.scanText()) } }
                finish(read)
            }
        }
    }

    private suspend fun fetchComments(spacer: RequestSpacer): FetchOutcome {
        val read = readStream(
            commentCursor, spacer, COMMENTS_BASELINE_LIMIT, COMMENTS_LIMIT, { page, limit -> reads.newestComments(page, limit) }, { it.liveKey() }, { it.createdAt },
        )
        return when (read) {
            is StreamRead.Failed -> failure(LiveSource.Comments, read.error, read.requests)
            is StreamRead.Done -> {
                val now = clock.now()
                val pairs = read.fresh.map { it to it.toLive(now) }.sortedByDescending { it.second.at }
                sink.comments(LiveBatch(pairs.map { it.second }, now, read.baseline, read.gap, read.missedAtLeast, read.refreshed.map { it.toLive(now) }))
                scan?.let { scanner -> pairs.forEach { (comment, live) -> scanSafely(scanner, live, comment.scanText()) } }
                finish(read)
            }
        }
    }

    private suspend fun fetchReports(spacer: RequestSpacer): FetchOutcome {
        val tick = reportCursor.begin()
        val limit = if (tick.baseline) REPORTS_BASELINE_LIMIT else REPORTS_LIMIT
        val page = when (val answer = spacer.spaced { reads.pendingReports(limit) }) {
            is ApiResult.Err -> return failure(LiveSource.Reports, answer.error, 1)
            is ApiResult.Ok -> answer.value
        }
        skippedItems += page.skipped
        val usable = page.items.take(minOf(limit, LiveClip.MAX_ITEMS_PER_PAGE)).filter { it.liveKey() != null }
        skippedItems += page.items.size.coerceAtMost(minOf(limit, LiveClip.MAX_ITEMS_PER_PAGE)) - usable.size
        val unseen = usable.count { tick.offer(it.liveKey()!!, it.createdAt) == StreamCursor.Verdict.New }
        val now = clock.now()
        sink.reports(LiveReportsSnapshot(page.total, usable.map { it.toLiveReport(now) }, now))
        tick.commit()
        return FetchOutcome.Success(newItems = if (tick.baseline) 0 else unseen, requests = 1)
    }

    private suspend fun fetchDecisions(spacer: RequestSpacer): FetchOutcome {
        val tick = decisionCursor.begin()
        var requests = 0
        val lists = ArrayList<Pair<Boolean, ReadPage<Report>>>(2)
        for (status in listOf(ReportStatus.Resolved, ReportStatus.Rejected)) {
            if (!reads.permitted) return FetchOutcome.Forbidden(requests = requests)
            if (requests > 0 && !mayContinue()) return FetchOutcome.Unavailable(requests = requests)
            requests++
            when (val answer = spacer.spaced { reads.decided(status, DECISIONS_LIMIT) }) {
                is ApiResult.Err -> return failure(LiveSource.Decisions, answer.error, requests)
                is ApiResult.Ok -> lists += (status == ReportStatus.Rejected) to answer.value
            }
        }
        val now = clock.now()
        val fresh = ArrayList<LiveDecision>()
        var saturated = false
        for ((rejected, page) in lists) {
            skippedItems += page.skipped
            val considered = page.items.take(minOf(DECISIONS_LIMIT, LiveClip.MAX_ITEMS_PER_PAGE))
            var newOnPage = 0
            var usable = 0
            for (report in considered) {
                val key = report.decisionKey()
                if (key == null) {
                    skippedItems++
                    continue
                }
                usable++
                if (tick.offer(key, report.decidedAt) == StreamCursor.Verdict.New) {
                    fresh += report.toLiveDecision(rejected, now, withModerator = staffNames())
                    newOnPage++
                }
            }
            if (usable > 0 && newOnPage == usable && considered.size + page.skipped >= effectiveLimit(page, DECISIONS_LIMIT)) saturated = true
        }
        val baseline = tick.baseline
        val gap = !baseline && saturated
        sink.decisions(LiveBatch(fresh.sortedByDescending { it.at ?: Instant.DISTANT_PAST }, now, baseline, gap, if (gap) 1 else 0))
        tick.commit()
        return FetchOutcome.Success(newItems = if (baseline) 0 else fresh.size, requests = requests)
    }

    private suspend fun fetchCounter(source: LiveSource, spacer: RequestSpacer, counter: LiveCounter, read: suspend () -> ApiResult<Int>): FetchOutcome =
        when (val answer = spacer.spaced { read() }) {
            is ApiResult.Err -> failure(source, answer.error, 1)
            is ApiResult.Ok -> {
                sink.counter(counter, CounterReading(answer.value, clock.now(), capped = answer.value >= SERVER_TOTAL_CAP))
                FetchOutcome.Success(newItems = 0, requests = 1)
            }
        }

    private suspend fun <T : Any> readStream(
        cursor: StreamCursor,
        spacer: RequestSpacer,
        baselineLimit: Int,
        limit: Int,
        read: suspend (page: Int, limit: Int) -> ApiResult<ReadPage<T>>,
        key: (T) -> String?,
        at: (T) -> Instant?,
    ): StreamRead<T> {
        val tick = cursor.begin()
        val pageLimit = if (tick.baseline) baselineLimit else limit
        val itemCap = minOf(pageLimit, LiveClip.MAX_ITEMS_PER_PAGE)
        val fresh = ArrayList<T>()
        val refreshed = ArrayList<T>()
        var requests = 0
        var pageNo = 1
        var firstTotal: Int? = null
        var gap = false
        while (true) {
            if (!reads.permitted) return StreamRead.Failed(ApiError.Forbidden, requests)
            if (pageNo > 1 && !mayContinue()) {
                gap = true
                break
            }
            requests++
            val page = when (val answer = spacer.spaced { read(pageNo, pageLimit) }) {
                is ApiResult.Err -> return StreamRead.Failed(answer.error, requests)
                is ApiResult.Ok -> answer.value
            }
            if (pageNo == 1) firstTotal = page.total
            skippedItems += page.skipped
            val considered = page.items.take(itemCap)
            var newOnPage = 0
            var usable = 0
            for (item in considered) {
                val itemKey = key(item)
                if (itemKey == null) {
                    skippedItems++
                    continue
                }
                usable++
                when (tick.offer(itemKey, at(item))) {
                    StreamCursor.Verdict.New -> {
                        fresh += item
                        newOnPage++
                    }
                    StreamCursor.Verdict.Seen -> if (!tick.baseline) refreshed += item
                    StreamCursor.Verdict.Older -> Unit
                }
            }
            val full = considered.size + page.skipped >= minOf(effectiveLimit(page, pageLimit), itemCap)
            val wholePageNew = !tick.baseline && usable > 0 && newOnPage == usable && full
            if (!wholePageNew) break
            if (pageNo >= maxPages) {
                gap = true
                break
            }
            pageNo++
        }
        val grown = (firstTotal ?: 0).toLong() - (cursor.lastTotal ?: firstTotal ?: 0).toLong()
        val missed = if (gap) (grown - fresh.size).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt() else 0
        return StreamRead.Done(fresh, refreshed, tick, cursor, firstTotal, gap, missed, requests)
    }

    private fun effectiveLimit(page: ReadPage<*>, asked: Int): Int = page.limit.takeIf { it > 0 }?.let { minOf(it, asked) } ?: asked

    private fun finish(read: StreamRead.Done<*>): FetchOutcome {
        read.tick.commit()
        read.cursor.lastTotal = read.total
        return FetchOutcome.Success(newItems = if (read.baseline) 0 else read.fresh.size, requests = read.requests)
    }

    private fun scanSafely(scanner: LiveTextScan, item: LiveItem, text: ScanText) {
        try {
            scanner.scan(item, text)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            logger.log("live: scan callback failed")
        }
    }

    private fun log(source: LiveSource, outcome: FetchOutcome, skipped: Int) {
        val text = when (outcome) {
            is FetchOutcome.Success -> "ok new=${outcome.newItems}"
            else -> outcome::class.simpleName.orEmpty()
        }
        logger.log("live: ${source.name} $text requests=${outcome.requests}" + if (skipped > 0) " skipped=$skipped" else "")
    }

    private sealed interface StreamRead<out T> {
        class Done<T>(
            val fresh: List<T>,
            val refreshed: List<T>,
            val tick: StreamCursor.Tick,
            val cursor: StreamCursor,
            val total: Int?,
            val gap: Boolean,
            val missedAtLeast: Int,
            val requests: Int,
        ) : StreamRead<T> {
            val baseline: Boolean get() = tick.baseline
        }

        class Failed(val error: ApiError, val requests: Int) : StreamRead<Nothing>
    }

    companion object {
        const val MAX_PAGES = 3
        const val POSTS_BASELINE_LIMIT = 30
        const val POSTS_LIMIT = 10
        const val COMMENTS_BASELINE_LIMIT = 30
        const val COMMENTS_LIMIT = 30
        const val REPORTS_BASELINE_LIMIT = 20
        const val REPORTS_LIMIT = 10
        const val DECISIONS_LIMIT = 20

        const val SERVER_TOTAL_CAP = 1000

        val BASE_RECENT = 60.seconds
    }
}

internal fun FetchOutcome.withRequests(requests: Int): FetchOutcome = when (this) {
    is FetchOutcome.Success -> copy(requests = requests)
    is FetchOutcome.Unauthorized -> copy(requests = requests)
    is FetchOutcome.Forbidden -> copy(requests = requests)
    is FetchOutcome.RateLimited -> copy(requests = requests)
    is FetchOutcome.Unavailable -> copy(requests = requests)
    is FetchOutcome.BadShape -> copy(requests = requests)
}
