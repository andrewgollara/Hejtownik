package pl.hejtownik.android.stats

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.stats.StatsError

sealed interface StatsLoad<out T> {
    data object Idle : StatsLoad<Nothing>

    data object Loading : StatsLoad<Nothing>

    data class Ready<T>(val value: T, val fetchedAtMillis: Long, val stale: Boolean) : StatsLoad<T>

    data class Failed(val problem: StatsProblem) : StatsLoad<Nothing>
}

enum class PauseReason { SiteAskedForBreak, OtherCooldown }

@Immutable
sealed interface StatsProblem {
    data object Offline : StatsProblem

    data object RouteDown : StatsProblem

    data object FormatChanged : StatsProblem

    data object NotFound : StatsProblem

    data class Paused(val reason: PauseReason, val untilMillis: Long?) : StatsProblem

    data object Unexpected : StatsProblem
}

fun StatsError.toProblem(shouldExist: Boolean): StatsProblem = when (this) {
    StatsError.NotFound -> if (shouldExist) StatsProblem.FormatChanged else StatsProblem.NotFound
    StatsError.Unrecognised, StatsError.TooLarge -> StatsProblem.FormatChanged
    is StatsError.BackingOff -> StatsProblem.Paused(PauseReason.SiteAskedForBreak, untilMillis)
    is StatsError.HeldOff -> StatsProblem.Paused(PauseReason.OtherCooldown, untilMillis)
    is StatsError.RouteBlocked -> StatsProblem.RouteDown
    is StatsError.Network -> StatsProblem.Offline
    is StatsError.Unexpected, is StatsError.InvalidRequest -> StatsProblem.Unexpected
}
