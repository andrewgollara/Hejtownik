package pl.hejtownik.core.stats

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class StatsBudget(
    val blockedUntilMillis: Long = 0,
    val blockedStatus: Int = 0,
    val strikes: Int = 0,
)

interface StatsLimitsStore {
    suspend fun load(): StatsBudget
    suspend fun save(budget: StatsBudget)
}

class MemoryStatsLimitsStore(initial: StatsBudget = StatsBudget()) : StatsLimitsStore {
    private val lock = Mutex()
    private var budget = initial

    override suspend fun load(): StatsBudget = lock.withLock { budget }

    override suspend fun save(budget: StatsBudget) {
        lock.withLock { this.budget = budget }
    }
}

internal object StatsPolicy {
    const val CACHE_MILLIS = 5 * 60_000L
    const val MAX_CACHE_ENTRIES = 64
    const val BACKOFF_BASE_MILLIS = 60_000L
    const val BACKOFF_MAX_MILLIS = 30 * 60_000L
    const val RETRY_AFTER_MAX_MILLIS = 3_600_000L
    const val MAX_BODY_BYTES = 2 * 1024 * 1024
    const val HOST = "hejtostats.pl"
    const val MIN_YEAR = 2000
    const val MAX_YEAR = 2100
}
