package pl.hejtownik.core.stats

import pl.hejtownik.core.route.RouteState

sealed interface StatsResult<out T> {
    data class Ok<out T>(val value: T, val fetchedAtMillis: Long = 0, val stale: Boolean = false) : StatsResult<T>

    data class Err(val error: StatsError) : StatsResult<Nothing>
}

sealed interface StatsError {
    data object NotFound : StatsError

    data object Unrecognised : StatsError

    data object TooLarge : StatsError

    data class InvalidRequest(val what: String) : StatsError

    data class Unexpected(val status: Int) : StatsError

    data class BackingOff(val status: Int, val untilMillis: Long) : StatsError

    data class HeldOff(val untilMillis: Long?) : StatsError

    data class RouteBlocked(val state: RouteState) : StatsError

    data class Network(val cause: Throwable) : StatsError {
        override fun toString(): String = "Network(cause=${cause::class.simpleName})"
    }
}
