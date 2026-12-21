package pl.hejtownik.core.repo

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

object WordMatchLimits {
    const val MAX_REQUESTS_PER_RUN = 130
    const val MAX_REQUESTS_PER_DAY = 400
    const val MIN_SPACING_MILLIS = 600L
    const val JITTER_MILLIS = 400L
    const val LOOKAHEAD = 8
    const val LOOKAHEAD_MARGIN = 3
    const val SHORTLIST_PER_RUN = 48
    const val EXPLORATION_SLOTS = 8
    const val RATE_LIMIT_PAUSES = 3
    const val REFUSALS_IN_A_ROW = 4
    const val REJECTIONS_IN_A_ROW = 4
    const val REJECTED_BACKOFF_MILLIS = 15 * 60_000L
    const val HARVEST_MIN_INTERVAL_MILLIS = 3 * 3_600_000L
    const val FIRST_COOLDOWN_MILLIS = 15 * 60_000L
    const val DAY_MILLIS = 86_400_000L
    const val TOP_COMMENTS_SKIP_MILLIS = 7 * DAY_MILLIS
    const val CANDIDATE_TTL_MILLIS = 7 * DAY_MILLIS
    const val VIEWER_TTL_MILLIS = 3 * DAY_MILLIS
    const val MAX_CANDIDATES = 150
    const val OWN_POST_PAGES = 2
    const val OWN_COMMENT_PAGES = 3
    const val PROFILE_POSTS = 20
    const val PROFILE_COMMENTS = 50
    const val MATCH_POSTS = 5
}

data class RequestBudget(
    val day: Long = 0,
    val count: Int = 0,
    val cooldownUntilMillis: Long = 0,
    val strikesToday: Int = 0,
    val lastHarvestMillis: Long = 0,
    val cooldownReason: StopReason? = null,
    val backoffUntilMillis: Long = 0,
    val topCommentsSkipUntilMillis: Long = 0,
    val causePath: String? = null,
    val causeStatus: Int = 0,
)

data class RefusalCause(val path: String, val status: Int)

interface LimitsStore {
    suspend fun load(): RequestBudget
    suspend fun save(budget: RequestBudget)
}

class MemoryLimitsStore(var budget: RequestBudget = RequestBudget()) : LimitsStore {
    override suspend fun load(): RequestBudget = budget
    override suspend fun save(budget: RequestBudget) {
        this.budget = budget
    }
}

enum class StopReason { Cooldown, DailyCap, RunCeiling, RateLimited, Refused, RefusedSeveral, Rejected }

data class Stop(val reason: StopReason, val untilMillis: Long? = null, val startedBy: StopReason? = null)

internal sealed interface Gated<out T> {
    data class Ok<T>(val value: T) : Gated<T>
    data class Halted(val stop: Stop) : Gated<Nothing>
    data class Failed(val error: ApiError) : Gated<Nothing>
}

internal class WordRequestGate(
    private val api: HejtoApi,
    private val limits: LimitsStore,
    private val now: () -> Long,
    private val random: Random,
    private val pause: suspend (Long) -> Unit,
) {
    private val door = Mutex()
    private var runCount = 0
    private var lastStart = Long.MIN_VALUE / 2
    private var halted: Stop? = null
    private var refusalsInARow = 0
    private var rejectionsInARow = 0

    fun beginRun() {
        runCount = 0
        halted = null
        refusalsInARow = 0
        rejectionsInARow = 0
    }

    suspend fun harvestedRecently(): Boolean {
        val at = limits.load().lastHarvestMillis
        return at > 0 && now() - at in 0 until WordMatchLimits.HARVEST_MIN_INTERVAL_MILLIS
    }

    suspend fun markHarvested() {
        limits.save(fresh(limits.load()).copy(lastHarvestMillis = now()))
    }

    suspend fun cooldownUntil(): Long? {
        val budget = fresh(limits.load())
        return budget.cooldownUntilMillis.takeIf { it > now() }
    }

    suspend fun cooldownReason(): StopReason? {
        val budget = fresh(limits.load())
        return budget.cooldownReason.takeIf { budget.cooldownUntilMillis > now() }
    }

    suspend fun cooldownCause(): RefusalCause? {
        val budget = fresh(limits.load())
        val path = budget.causePath?.takeIf { it in PATHS } ?: return null
        val active = budget.cooldownUntilMillis > now() || budget.backoffUntilMillis > now()
        return if (active) RefusalCause(path, budget.causeStatus) else null
    }

    suspend fun topCommentsSkipped(): Boolean = limits.load().topCommentsSkipUntilMillis > now()

    suspend fun skipTopComments() {
        limits.save(limits.load().copy(topCommentsSkipUntilMillis = now() + WordMatchLimits.TOP_COMMENTS_SKIP_MILLIS))
    }

    suspend fun <T> get(
        path: String,
        query: List<Pair<String, String>>,
        serializer: KSerializer<T>,
        auth: AuthMode = AuthMode.IfAvailable,
        refusalEndsRun: Boolean = true,
        optional: Boolean = false,
    ): Gated<T> {
        if (!allowed(path, query)) return Gated.Failed(ApiError.Validation("request not allowed"))
        return door.withLock { attempt(path, query, serializer, auth, refusalEndsRun, optional) }
    }

    private suspend fun <T> attempt(
        path: String,
        query: List<Pair<String, String>>,
        serializer: KSerializer<T>,
        auth: AuthMode,
        refusalEndsRun: Boolean,
        optional: Boolean,
    ): Gated<T> {
        halted?.let { return Gated.Halted(it) }
        var pauses = 0
        while (true) {
            var budget = fresh(limits.load())
            val stop = when {
                budget.cooldownUntilMillis > now() -> Stop(StopReason.Cooldown, budget.cooldownUntilMillis, budget.cooldownReason)
                budget.backoffUntilMillis > now() -> Stop(StopReason.Rejected)
                budget.count >= WordMatchLimits.MAX_REQUESTS_PER_DAY -> Stop(StopReason.DailyCap, nextDay())
                runCount >= WordMatchLimits.MAX_REQUESTS_PER_RUN -> Stop(StopReason.RunCeiling)
                else -> null
            }
            if (stop != null) return halt(stop)
            pace()
            runCount++
            budget = budget.copy(count = budget.count + 1)
            limits.save(budget)
            when (val result = api.get(path, query, serializer, auth, detectChallenge = true)) {
                is ApiResult.Ok -> {
                    refusalsInARow = 0
                    rejectionsInARow = 0
                    return Gated.Ok(result.value)
                }
                is ApiResult.Err -> when (val error = result.error) {
                    is ApiError.RateLimited -> {
                        if (pauses >= WordMatchLimits.RATE_LIMIT_PAUSES) return halt(strike(budget, path))
                        val wait = (error.retryAfter ?: (BACKOFF_BASE_SECONDS.seconds * (1 shl pauses))).coerceIn(1.seconds, BACKOFF_MAX)
                        pauses++
                        pause(wait.inWholeMilliseconds)
                    }
                    ApiError.Challenge -> return halt(refuse(budget, path = path, status = 0))
                    ApiError.Forbidden -> return when {
                        optional -> Gated.Failed(error)
                        refusalEndsRun -> halt(refuse(budget, path = path, status = 403))
                        else -> softRefusal(budget, error, path)
                    }
                    is ApiError.Validation -> return rejection(budget, error, path)
                    else -> return Gated.Failed(error)
                }
            }
        }
    }

    suspend fun <T> page(
        path: String,
        query: List<Pair<String, String>>,
        item: KSerializer<T>,
        auth: AuthMode = AuthMode.IfAvailable,
        refusalEndsRun: Boolean = true,
        optional: Boolean = false,
    ): Gated<Page<T>> = get(path, query, Page.serializer(item), auth, refusalEndsRun, optional)

    private suspend fun softRefusal(budget: RequestBudget, error: ApiError, path: String): Gated<Nothing> {
        refusalsInARow++
        return if (refusalsInARow >= WordMatchLimits.REFUSALS_IN_A_ROW) halt(refuse(budget, StopReason.RefusedSeveral, path, 403)) else Gated.Failed(error)
    }

    private suspend fun rejection(budget: RequestBudget, error: ApiError, path: String): Gated<Nothing> {
        rejectionsInARow++
        if (rejectionsInARow < WordMatchLimits.REJECTIONS_IN_A_ROW) return Gated.Failed(error)
        limits.save(budget.copy(backoffUntilMillis = now() + WordMatchLimits.REJECTED_BACKOFF_MILLIS, causePath = path, causeStatus = 400))
        return halt(Stop(StopReason.Rejected))
    }

    private fun halt(stop: Stop): Gated.Halted {
        halted = stop
        return Gated.Halted(stop)
    }

    private suspend fun strike(budget: RequestBudget, path: String): Stop {
        val strikes = budget.strikesToday + 1
        val until = if (strikes >= 2) nextDay() else now() + WordMatchLimits.FIRST_COOLDOWN_MILLIS
        limits.save(budget.copy(strikesToday = strikes, cooldownUntilMillis = until, cooldownReason = StopReason.RateLimited, causePath = path, causeStatus = 429))
        return Stop(StopReason.RateLimited, until)
    }

    private suspend fun refuse(budget: RequestBudget, reason: StopReason = StopReason.Refused, path: String, status: Int): Stop {
        val until = nextDay()
        limits.save(budget.copy(strikesToday = budget.strikesToday + 1, cooldownUntilMillis = until, cooldownReason = reason, causePath = path, causeStatus = status))
        return Stop(reason, until)
    }

    private suspend fun pace() {
        val jitter = random.nextLong(0, WordMatchLimits.JITTER_MILLIS + 1)
        val wait = lastStart + WordMatchLimits.MIN_SPACING_MILLIS + jitter - now()
        if (wait > 0) pause(wait)
        lastStart = now()
    }

    private fun today(): Long = now() / WordMatchLimits.DAY_MILLIS

    private fun nextDay(): Long = (today() + 1) * WordMatchLimits.DAY_MILLIS

    private fun fresh(budget: RequestBudget): RequestBudget =
        if (budget.day == today()) budget else budget.copy(day = today(), count = 0, strikesToday = 0)

    private fun allowed(path: String, query: List<Pair<String, String>>): Boolean {
        if (path !in PATHS) return false
        return query.all { (key, value) ->
            key in KEYS && (key !in NAME_KEYS || cleanUsernameOrNull(value) == value) && (key != "limit" || value in PAGE_SIZES) && value.length <= MAX_VALUE
        }
    }

    internal companion object {
        const val BACKOFF_BASE_SECONDS = 2
        val BACKOFF_MAX = 30.seconds
        const val MAX_VALUE = 200

        val PAGE_SIZES = setOf("5", "10", "20", "50")
        val PATHS = setOf("/posts", "/post-comments", "/users", "/tags")
        val NAME_KEYS = setOf("users[]", "author", "likedBy")
        val KEYS = setOf(
            "orderBy", "orderDir", "period", "page", "limit", "tags[]", "community", "users[]", "author", "blocked", "likedBy", "followed",
            "showNsfw", "showControversial", "showWarContent",
        )
    }
}
