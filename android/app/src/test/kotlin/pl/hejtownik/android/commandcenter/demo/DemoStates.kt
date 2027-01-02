package pl.hejtownik.android.commandcenter.demo

import pl.hejtownik.android.commandcenter.CommandCenterNotice
import pl.hejtownik.android.commandcenter.CommandCenterWidgetFixtures
import pl.hejtownik.android.commandcenter.LiveWidgets
import pl.hejtownik.android.commandcenter.CommandCenterScreenState
import pl.hejtownik.android.commandcenter.CommandCenterState
import pl.hejtownik.android.commandcenter.PulseState
import pl.hejtownik.android.commandcenter.PulseTile
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.LiveStatus
import pl.hejtownik.core.livewatch.LiveTier
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.demo.DemoPhase
import pl.hejtownik.designsystem.component.HejtoDataVizSamples
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal object DemoStates {
    val now: Instant = Instant.fromEpochMilliseconds(1_800_000_000_000L)

    private fun source(
        lastAgo: Duration? = 5.seconds,
        interval: Duration = 20.seconds,
        failures: Int = 0,
        failure: FailureKind? = null,
        availability: SourceAvailability = SourceAvailability.Active,
    ) = SourceStatus(lastAgo?.let { now - it }, now + interval, failures, failure, interval, availability)

    private fun status(
        phase: LivePhase = LivePhase.Running,
        tier: LiveTier = LiveTier.Hot,
        usedToday: Int = 412,
        capReached: Boolean = false,
        rateLimited: Boolean = false,
        sources: Map<LiveSource, SourceStatus>,
    ) = LiveStatus(
        phase = phase, tier = tier, profile = LiveProfile.Zwykly, routeSlow = false, day = 20_000L,
        usedToday = usedToday, dayCap = 2_000, dayCapReached = capReached, rateLimited = rateLimited, sources = sources,
    )

    private fun healthy() = mapOf(
        LiveSource.Reports to source(),
        LiveSource.Posts to source(lastAgo = 9.seconds, interval = 25.seconds),
        LiveSource.Comments to source(lastAgo = 11.seconds, interval = 25.seconds),
    )

    private fun pulse(sources: Map<LiveSource, SourceStatus>) = PulseState(
        pending = PulseTile(31, deltaSinceOpen = 22, deltaHour = 19, series = HejtoDataVizSamples.Rising, source = sources[LiveSource.Reports]),
        posts = PulseTile(38, deltaHour = 5, series = HejtoDataVizSamples.Falling, source = sources[LiveSource.Posts]),
        comments = PulseTile(212, atLeast = true, deltaHour = null, series = HejtoDataVizSamples.WithGaps, source = sources[LiveSource.Comments]),
        watch = PulseTile(value = 0, series = emptyList()),
    )

    private fun empty(sources: Map<LiveSource, SourceStatus>) = PulseState(
        PulseTile(null, source = sources[LiveSource.Reports]),
        PulseTile(null, source = sources[LiveSource.Posts]),
        PulseTile(null, source = sources[LiveSource.Comments]),
        PulseTile(value = 0),
    )

    private fun demo(
        phase: DemoPhase,
        status: LiveStatus,
        pulse: PulseState,
        fast: Boolean = false,
        notice: CommandCenterNotice? = null,
        userPaused: Boolean = false,
        widgets: LiveWidgets = CommandCenterWidgetFixtures.widgets(now),
    ) = CommandCenterDemoState(
        panel = CommandCenterScreenState.Ready(CommandCenterState(status, userPaused, false, pulse), notice, LiveProfile.Zwykly),
        phase = phase,
        fast = fast,
        widgets = widgets,
    )

    val surge = demo(DemoPhase.Surge, status(sources = healthy()), pulse(healthy()))

    val loading: CommandCenterDemoState = healthy().mapValues { (_, s) -> s.copy(lastSuccessAt = null) }.let { sources ->
        demo(DemoPhase.Calm, status(usedToday = 0, sources = sources), empty(sources), widgets = LiveWidgets.Empty)
    }

    val rateLimited: CommandCenterDemoState = run {
        val sources = healthy().mapValues { (_, s) -> s.copy(consecutiveFailures = 1, lastFailure = FailureKind.RateLimited, lastSuccessAt = now - 50.seconds) }
        demo(DemoPhase.RateLimited, status(rateLimited = true, sources = sources), pulse(sources))
    }

    val stale: CommandCenterDemoState = run {
        val sources = healthy().mapValues { (_, s) -> s.copy(consecutiveFailures = 2, lastFailure = FailureKind.ServerError, lastSuccessAt = now - 3.minutes) }
        demo(DemoPhase.SlowServer, status(sources = sources), pulse(sources))
    }

    val offline: CommandCenterDemoState = run {
        val sources = healthy().mapValues { (_, s) -> s.copy(consecutiveFailures = 2, lastFailure = FailureKind.Offline, lastSuccessAt = now - 3.minutes) }
        demo(DemoPhase.Offline, status(sources = sources), pulse(sources))
    }

    val sessionExpired: CommandCenterDemoState = run {
        val sources = healthy().mapValues { (_, s) -> s.copy(lastSuccessAt = now - 4.minutes) }
        demo(DemoPhase.SessionExpired, status(phase = LivePhase.SessionExpired, sources = sources), pulse(sources))
    }

    val dayLimit = demo(DemoPhase.DayLimit, status(tier = LiveTier.Idle, usedToday = 5_412, capReached = true, sources = healthy()), pulse(healthy()))

    val sourceRefused: CommandCenterDemoState = run {
        val sources = healthy() + (LiveSource.Comments to source(availability = SourceAvailability.Hidden))
        demo(DemoPhase.SourceRefused, status(sources = sources), pulse(sources), fast = true)
    }

    val paused: CommandCenterDemoState = demo(DemoPhase.Easing, status(phase = LivePhase.Paused, sources = healthy()), pulse(healthy()), userPaused = true)

    val all: Map<String, CommandCenterDemoState> = linkedMapOf(
        "surge" to surge,
        "loading" to loading,
        "rate-limited" to rateLimited,
        "stale" to stale,
        "offline" to offline,
        "session-expired" to sessionExpired,
        "day-limit" to dayLimit,
        "source-refused" to sourceRefused,
        "paused" to paused,
    )
}
