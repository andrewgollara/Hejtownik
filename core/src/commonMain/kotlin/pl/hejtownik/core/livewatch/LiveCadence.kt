package pl.hejtownik.core.livewatch

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

enum class LiveTier(val factor: Double) {
    Hot(1.0),
    Warm(2.5),
    Idle(6.0),
    Shadow(6.0),
    Paused(0.0),
}

enum class LiveProfile(
    val factor: Double,
    val hotPerMinute: Int,
    val warmPerMinute: Int,
    val idlePerMinute: Int,
    val dayCap: Int,
) {
    Oszczedny(3.0, 4, 2, 1, 800),
    Zwykly(1.0, 11, 4, 2, 2_000),
    Czujny(0.75, 14, 6, 3, 3_000);

    fun perMinute(tier: LiveTier): Int = when (tier) {
        LiveTier.Hot -> hotPerMinute
        LiveTier.Warm -> warmPerMinute
        LiveTier.Idle, LiveTier.Shadow -> idlePerMinute
        LiveTier.Paused -> 0
    }
}

object LiveCadence {
    const val BURST_ON_OPEN = 8
    const val JITTER_MIN = 0.8
    const val JITTER_MAX = 1.2
    const val ROUTE_FACTOR = 2.0
    const val MAX_BACKOFF_STEPS = 3
    const val MIN_DAY_CAP = 100
    const val MAX_DAY_CAP = 5_000
    const val CLOCK_SLACK_MINUTES = 5

    val minSpacing: Duration = 600.milliseconds
    val spacingJitter: Duration = 200.milliseconds
    val window: Duration = 60.seconds

    val hotAfterItem: Duration = 3.minutes
    val hotAfterTouch: Duration = 60.seconds
    val warmUntil: Duration = 10.minutes

    val refreshMinGap: Duration = 5.seconds
    val backoffMax: Duration = 8.minutes
    val retryAfterMax: Duration = 5.minutes
    val parkFor: Duration = 10.minutes
    val penaltyFor: Duration = 2.minutes

    fun hotBase(source: LiveSource): Duration = when (source) {
        LiveSource.Reports -> 20.seconds
        LiveSource.Posts -> 25.seconds
        LiveSource.Comments -> 25.seconds
        LiveSource.ReportsBot -> 60.seconds
        LiveSource.Decisions -> 120.seconds
        LiveSource.Posts24h -> 300.seconds
        LiveSource.UsersTotal -> 300.seconds
    }

    fun interval(source: LiveSource, tier: LiveTier, profile: LiveProfile, routeSlow: Boolean): Duration {
        val route = if (routeSlow) ROUTE_FACTOR else 1.0
        return hotBase(source) * (tier.factor * profile.factor * route)
    }

    fun hotRequestsPerMinute(profile: LiveProfile): Double =
        LiveSource.entries.sumOf { it.requestCost * 60.0 / (hotBase(it).inWholeMilliseconds / 1000.0 * profile.factor) }
}
