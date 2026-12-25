@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.stats

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.http.contentLength
import io.ktor.http.encodeURLPathPart
import io.ktor.http.encodedPath
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.RetryAfter
import pl.hejtownik.core.api.privacySignals
import pl.hejtownik.core.repo.cleanUsernameOrNull
import pl.hejtownik.core.route.RouteBlockedException
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class HejtoStatsClient internal constructor(
    private val client: HttpClient,
    private val userAgent: String,
    private val limits: StatsLimitsStore,
    private val holdOff: suspend () -> Long?,
    private val logger: CoreLogger,
    private val now: () -> Long,
) : HejtoStatsRepository {

    constructor(
        client: HttpClient,
        userAgent: String,
        limits: StatsLimitsStore = MemoryStatsLimitsStore(),
        holdOff: suspend () -> Long? = { null },
        logger: CoreLogger = CoreLogger.None,
    ) : this(
        client = client,
        userAgent = userAgent,
        limits = limits,
        holdOff = holdOff,
        logger = logger,
        now = { Clock.System.now().toEpochMilliseconds() },
    )

    private class Cached(val value: Any, val at: Long)

    private class Reply(val status: Int, val retryAfter: String?, val contentType: String?, val body: String?, val tooLarge: Boolean)

    private val door = Mutex()
    private val cacheLock = Mutex()
    private val cache = LinkedHashMap<String, Cached>()

    private var memory: StatsBudget? = null

    internal suspend fun cachedEntries(): Int = cacheLock.withLock { cache.size }

    override suspend fun ranking(tag: String, period: StatsPeriod, comparison: StatsComparison): StatsResult<RankingPage> {
        val clean = HejtoStatsParser.cleanTagOrNull(tag) ?: return invalid("tag")
        val segment = ChallengeCatalogue.byTag(clean)?.routeSegment ?: clean.encodeURLPathPart()
        val path = when (period) {
            StatsPeriod.CurrentMonth -> "/$segment/month"
            is StatsPeriod.Month -> {
                if (period.year !in StatsPolicy.MIN_YEAR..StatsPolicy.MAX_YEAR || period.month !in 1..12) return invalid("period")
                "/$segment/month/${period.year}/${period.month.toString().padStart(2, '0')}"
            }
            StatsPeriod.CurrentYear -> "/$segment/year"
            is StatsPeriod.Year -> {
                if (period.year !in StatsPolicy.MIN_YEAR..StatsPolicy.MAX_YEAR) return invalid("period")
                "/$segment/year/${period.year}"
            }
        }
        val monthly = period is StatsPeriod.CurrentMonth || period is StatsPeriod.Month
        val query = if (monthly && comparison == StatsComparison.SameMonthLastYear) "comparison=year" else null
        return load(path, query, path) { html, stop -> HejtoStatsParser.ranking(html, clean, stop)?.takeIf { periodMatches(period, it.periodLabel) } }
    }

    override suspend fun check(tag: String): StatsResult<AntiDopingCheck> {
        val clean = HejtoStatsParser.cleanTagOrNull(tag) ?: return invalid("tag")
        val known = ChallengeCatalogue.byTag(clean)
        if (known != null && !known.hasCheck) return StatsResult.Err(StatsError.NotFound)
        val segment = known?.routeSegment ?: clean.encodeURLPathPart()
        val path = "/$segment/check"
        return load(path, null, path) { html, stop -> HejtoStatsParser.check(html, clean, stop) }
    }

    override suspend fun latestAchievements(): StatsResult<List<LatestAchievement>> =
        load("/stats/latest-achievements", null, "/stats/latest-achievements") { html, stop -> HejtoStatsParser.latestAchievements(html, stop) }

    override suspend fun user(name: String): StatsResult<UserStatsPage> {
        val clean = cleanUsernameOrNull(name) ?: return invalid("user")
        return load("/stats/user/$clean", null, "/stats/user/{name}") { html, stop -> HejtoStatsParser.user(html, clean, stop) }
    }

    override suspend fun posts(name: String): StatsResult<List<StatsPostEntry>> {
        val clean = cleanUsernameOrNull(name) ?: return invalid("user")
        return load("/stats/posts/$clean", null, "/stats/posts/{name}") { html, stop -> HejtoStatsParser.posts(html, clean, stop) }
    }

    override suspend fun clearCache() {
        cacheLock.withLock { cache.clear() }
    }

    private fun periodMatches(period: StatsPeriod, label: String?): Boolean = when (period) {
        is StatsPeriod.Month -> {
            val parts = label?.trim()?.split('-')
            parts != null && parts.size == 2 && parts[0].toIntOrNull() == period.year && parts[1].toIntOrNull() == period.month
        }
        is StatsPeriod.Year -> label.isNullOrBlank() || label.contains(period.year.toString())
        StatsPeriod.CurrentMonth, StatsPeriod.CurrentYear -> true
    }

    private fun invalid(what: String): StatsResult<Nothing> {
        logger.log("stats: request rejected (bad $what)")
        return StatsResult.Err(StatsError.InvalidRequest(what))
    }

    private suspend fun <T : Any> load(path: String, query: String?, logPath: String, parse: (String, () -> Boolean) -> T?): StatsResult<T> {
        val key = if (query == null) path else "$path?$query"
        fresh<T>(key)?.let { return it }
        return door.withLock {
            fresh<T>(key) ?: fetch(key, path, query, logPath, parse)
        }
    }

    private suspend fun <T : Any> fresh(key: String): StatsResult.Ok<T>? {
        val entry = cacheLock.withLock { cache[key] } ?: return null
        if (now() - entry.at !in 0 until StatsPolicy.CACHE_MILLIS) return null
        @Suppress("UNCHECKED_CAST")
        return StatsResult.Ok(entry.value as T, entry.at, stale = false)
    }

    private suspend fun <T : Any> fetch(key: String, path: String, query: String?, logPath: String, parse: (String, () -> Boolean) -> T?): StatsResult<T> {
        val old = cacheLock.withLock { cache[key] }

        fun refused(error: StatsError): StatsResult<T> {
            logger.log("stats: GET $logPath not sent: ${error::class.simpleName}")
            @Suppress("UNCHECKED_CAST")
            return if (old != null) StatsResult.Ok(old.value as T, old.at, stale = true) else StatsResult.Err(error)
        }

        holdOff()?.takeIf { it > now() }?.let { return refused(StatsError.HeldOff(it)) }
        val stored = try {
            limits.load()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()

            logger.log("stats: limits store unreadable: ${e::class.simpleName}")
            null
        }
        val budget = merged(stored).let { it.copy(blockedUntilMillis = minOf(it.blockedUntilMillis, now() + StatsPolicy.RETRY_AFTER_MAX_MILLIS)) }
        if (budget.blockedUntilMillis > now()) return refused(StatsError.BackingOff(budget.blockedStatus, budget.blockedUntilMillis))

        val started = now()
        val reply = try {
            exchange(path, query)
        } catch (e: CancellationException) {

            currentCoroutineContext().ensureActive()
            logger.log("stats: GET $logPath failed: ${e::class.simpleName}")
            return refused(StatsError.Network(e))
        } catch (e: Exception) {
            val blocked = routeBlocked(e)
            if (blocked != null) return refused(StatsError.RouteBlocked(blocked.state))
            logger.log("stats: GET $logPath failed: ${e::class.simpleName}")
            return refused(StatsError.Network(e))
        }
        logger.log("stats: GET $logPath -> ${reply.status} (${now() - started} ms)")

        when (reply.status) {
            200 -> {
                settle(budget, budget.copy(strikes = 0, blockedUntilMillis = 0, blockedStatus = 0))
                return read(key, reply, parse)
            }
            404 -> {
                settle(budget, budget.copy(strikes = 0))
                return StatsResult.Err(StatsError.NotFound)
            }
            429, 403, in 500..599 -> {
                val strikes = budget.strikes + 1
                val hinted = RetryAfter.parse(reply.retryAfter, Instant.fromEpochMilliseconds(now()))?.inWholeMilliseconds
                val wait = hinted?.coerceIn(1_000L, StatsPolicy.RETRY_AFTER_MAX_MILLIS)
                    ?: (StatsPolicy.BACKOFF_BASE_MILLIS shl (strikes - 1).coerceIn(0, 10)).coerceAtMost(StatsPolicy.BACKOFF_MAX_MILLIS)
                val until = now() + wait
                settle(budget, budget.copy(strikes = strikes, blockedUntilMillis = until, blockedStatus = reply.status))
                return refused(StatsError.BackingOff(reply.status, until))
            }
            else -> return StatsResult.Err(StatsError.Unexpected(reply.status))
        }
    }

    private fun merged(stored: StatsBudget?): StatsBudget = memory ?: stored ?: StatsBudget()

    private suspend fun settle(before: StatsBudget, after: StatsBudget) {
        if (after == before) return
        memory = after
        try {
            limits.save(after)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            logger.log("stats: limits store not writable: ${e::class.simpleName}")
        }
    }

    private fun routeBlocked(e: Throwable): RouteBlockedException? {
        var cause: Throwable? = e
        var depth = 0
        while (cause != null && depth < 8) {
            if (cause is RouteBlockedException) return cause
            cause = cause.cause
            depth++
        }
        return null
    }

    private suspend fun exchange(path: String, query: String?): Reply {
        val target = URLBuilder("https://${StatsPolicy.HOST}").apply {
            encodedPath = path
            if (query != null) parameters.append("comparison", "year")
        }.build()
        return client.prepareRequest {
            method = HttpMethod.Get
            url(target)
            header(HttpHeaders.UserAgent, userAgent)
            header(HttpHeaders.Accept, "text/html,application/xhtml+xml;q=0.9")
            header(HttpHeaders.AcceptLanguage, "pl-PL")
            privacySignals()
        }.execute { response ->
            val status = response.status.value
            var body: String? = null
            var tooLarge = false
            if (status == 200) {
                val declared = response.contentLength()
                if (declared != null && declared > StatsPolicy.MAX_BODY_BYTES) {
                    tooLarge = true
                } else {
                    val bytes = response.bodyAsChannel().readBuffer(StatsPolicy.MAX_BODY_BYTES + 1L).readByteArray()
                    if (bytes.size > StatsPolicy.MAX_BODY_BYTES) tooLarge = true else body = bytes.decodeToString()
                }
            }
            Reply(status, response.headers[HttpHeaders.RetryAfter], response.headers[HttpHeaders.ContentType], body, tooLarge)
        }
    }

    private suspend fun <T : Any> read(key: String, reply: Reply, parse: (String, () -> Boolean) -> T?): StatsResult<T> {
        if (reply.tooLarge) return StatsResult.Err(StatsError.TooLarge)
        val body = reply.body.orEmpty()
        val type = reply.contentType
        if ((type != null && !type.contains("html", ignoreCase = true)) || body.indexOf('<') < 0) return StatsResult.Err(StatsError.Unrecognised)
        val parsed: T? = try {
            withContext(Dispatchers.Default) { parse(body) { !isActive } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.log("stats: page not readable: ${e::class.simpleName}")
            return StatsResult.Err(StatsError.Unrecognised)
        }
        if (parsed == null) return StatsResult.Err(StatsError.NotFound)
        val at = now()
        cacheLock.withLock {
            cache.remove(key)
            cache[key] = Cached(parsed, at)
            while (cache.size > StatsPolicy.MAX_CACHE_ENTRIES) cache.remove(cache.keys.first())
        }
        return StatsResult.Ok(parsed, at, stale = false)
    }
}
