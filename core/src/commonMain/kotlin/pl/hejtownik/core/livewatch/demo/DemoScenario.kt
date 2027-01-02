package pl.hejtownik.core.livewatch.demo

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

enum class DemoPhase {
    Calm,
    Surge,
    Easing,
    RateLimited,
    SlowServer,
    Offline,
    SessionExpired,
    DayLimit,
    SourceRefused,
}

object DemoScenario {
    const val SEED: Long = 20_261_228L

    val retryAfter: Duration = 40.seconds

    val dayLimitLasts: Duration = 100.seconds

    const val DAY_LIMIT_SPEND: Int = 5_000

    internal val surgeFrom: Duration = 3.minutes
    internal val easingFrom: Duration = 4.minutes + 30.seconds

    internal enum class Fault { RateLimit, Server, Offline, Session, DayLimit, Refusal }

    internal class Stage(val phase: DemoPhase, val from: Duration, val fault: Fault, val failures: Int)

    internal val stages: List<Stage> = listOf(
        Stage(DemoPhase.RateLimited, 5.minutes, Fault.RateLimit, failures = 1),
        Stage(DemoPhase.SlowServer, 5.minutes + 45.seconds, Fault.Server, failures = 2),
        Stage(DemoPhase.Offline, 7.minutes + 15.seconds, Fault.Offline, failures = 2),
        Stage(DemoPhase.SessionExpired, 8.minutes + 45.seconds, Fault.Session, failures = 2),
        Stage(DemoPhase.DayLimit, 9.minutes + 45.seconds, Fault.DayLimit, failures = 1),
        Stage(DemoPhase.SourceRefused, 11.minutes + 15.seconds, Fault.Refusal, failures = 1),
    )

    internal fun quietPhase(elapsed: Duration): DemoPhase = when {
        elapsed < surgeFrom -> DemoPhase.Calm
        elapsed < easingFrom -> DemoPhase.Surge
        else -> DemoPhase.Easing
    }
}
