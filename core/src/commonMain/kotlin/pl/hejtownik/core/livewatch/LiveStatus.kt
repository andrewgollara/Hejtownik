package pl.hejtownik.core.livewatch

import kotlin.time.Duration
import kotlin.time.Instant

enum class LivePlacement { Front, Shadow }

enum class LivePhase { Running, GateClosed, Paused, SessionExpired, CapabilityLost }

enum class RefreshResult { Started, TooSoon, NotRunning }

enum class FailureKind { Offline, ServerError, RateLimited, BadShape }

sealed interface SourceAvailability {
    data object Active : SourceAvailability

    data object Hidden : SourceAvailability

    data object Disabled : SourceAvailability

    data class Parked(val until: Instant) : SourceAvailability
}

data class SourceStatus(
    val lastSuccessAt: Instant?,
    val nextTickAt: Instant?,
    val consecutiveFailures: Int,
    val lastFailure: FailureKind?,
    val interval: Duration,
    val availability: SourceAvailability,
)

data class LiveStatus(
    val phase: LivePhase,
    val tier: LiveTier,
    val profile: LiveProfile,
    val routeSlow: Boolean,
    val day: Long,
    val usedToday: Int,
    val dayCap: Int,
    val dayCapReached: Boolean,
    val rateLimited: Boolean,
    val sources: Map<LiveSource, SourceStatus>,
)

enum class Freshness { Live, Calm, Stale, Offline, Paused, DayLimit, SessionExpired }

fun freshness(status: LiveStatus, now: Instant): Freshness {
    when (status.phase) {
        LivePhase.SessionExpired -> return Freshness.SessionExpired
        LivePhase.Paused, LivePhase.GateClosed, LivePhase.CapabilityLost -> return Freshness.Paused
        LivePhase.Running -> Unit
    }
    if (status.dayCapReached) return Freshness.DayLimit
    val judged = status.sources[LiveSource.Reports]?.takeIf { it.availability == SourceAvailability.Active }
        ?: status.sources.values.firstOrNull { it.availability == SourceAvailability.Active }
        ?: return Freshness.Calm
    val last = judged.lastSuccessAt
    val missed = if (last == null) {
        if (judged.consecutiveFailures > 0) judged.consecutiveFailures.toDouble() else 0.0
    } else {
        (now - last).coerceAtLeastZero() / judged.interval
    }
    if (judged.consecutiveFailures > 0 && judged.lastFailure == FailureKind.Offline && missed >= 1.0) return Freshness.Offline
    if (missed >= 2.0) return Freshness.Stale
    return if (status.tier == LiveTier.Hot && missed < 1.5) Freshness.Live else Freshness.Calm
}
