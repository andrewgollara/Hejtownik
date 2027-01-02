package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.commandcenter.CommandCenterNotice
import pl.hejtownik.android.commandcenter.CommandCenterScreenState
import pl.hejtownik.android.commandcenter.CommandCenterState
import pl.hejtownik.android.commandcenter.CommandCenterWidgetFixtures
import pl.hejtownik.android.commandcenter.LiveWidgets
import pl.hejtownik.android.commandcenter.PulseState
import pl.hejtownik.android.commandcenter.PulseTile
import pl.hejtownik.android.ui.commandcenter.CommandCenterActions
import pl.hejtownik.android.ui.commandcenter.CommandCenterContent
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.LiveStatus
import pl.hejtownik.core.livewatch.LiveTier
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.designsystem.component.HejtoDataVizSamples
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi")
class CommandCenterScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)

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
        sources: Map<LiveSource, SourceStatus>,
    ) = LiveStatus(
        phase = phase, tier = tier, profile = LiveProfile.Zwykly, routeSlow = false, day = 20_000L,
        usedToday = usedToday, dayCap = 2_000, dayCapReached = capReached, rateLimited = false, sources = sources,
    )

    private fun healthy() = mapOf(
        LiveSource.Reports to source(),
        LiveSource.Posts to source(lastAgo = 9.seconds, interval = 25.seconds),
        LiveSource.Comments to source(lastAgo = 11.seconds, interval = 25.seconds),
    )

    private fun pulse(
        pending: PulseTile,
        posts: PulseTile,
        comments: PulseTile,
    ) = PulseState(pending, posts, comments, watch = PulseTile(value = 0, series = emptyList()))

    private fun normalPulse(sources: Map<LiveSource, SourceStatus> = healthy()) = pulse(
        pending = PulseTile(14, deltaSinceOpen = 1, deltaHour = 3, series = HejtoDataVizSamples.Rising, source = sources[LiveSource.Reports]),
        posts = PulseTile(38, deltaHour = 5, series = HejtoDataVizSamples.Falling, source = sources[LiveSource.Posts]),
        comments = PulseTile(212, atLeast = true, deltaHour = null, series = HejtoDataVizSamples.WithGaps, source = sources[LiveSource.Comments]),
    )

    private fun ready(
        status: LiveStatus,
        pulse: PulseState,
        userPaused: Boolean = false,
        refreshing: Boolean = false,
        notice: CommandCenterNotice? = null,
    ) = CommandCenterScreenState.Ready(CommandCenterState(status, userPaused, refreshing, pulse), notice, profile = LiveProfile.Zwykly)

    private fun capture(
        name: String,
        screen: CommandCenterScreenState.Ready,
        displayScale: DisplayScale = DisplayScale.Default,
        widgets: LiveWidgets = CommandCenterWidgetFixtures.widgets(now),
    ) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = displayScale) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Panel(screen, widgets)
                }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("commandcenter-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Composable
    private fun Panel(screen: CommandCenterScreenState.Ready, widgets: LiveWidgets) {
        CommandCenterContent(screen = screen, now = now, nowMillis = { now.toEpochMilliseconds() }, actions = CommandCenterActions(), modifier = Modifier.fillMaxSize(), widgets = widgets)
    }

    @Test
    fun live() = capture("live", ready(status(sources = healthy()), normalPulse()))

    @Test
    fun loading() {
        val sources = mapOf(LiveSource.Reports to source(lastAgo = null), LiveSource.Posts to source(lastAgo = null), LiveSource.Comments to source(lastAgo = null))
        capture(
            "loading",
            ready(
                status(usedToday = 0, sources = sources),
                pulse(
                    PulseTile(null, source = sources[LiveSource.Reports]),
                    PulseTile(null, source = sources[LiveSource.Posts]),
                    PulseTile(null, source = sources[LiveSource.Comments]),
                ),
            ),
            widgets = LiveWidgets.Empty,
        )
    }

    @Test
    fun empty() {
        val quiet = List(14) { 0f }
        capture(
            "empty",
            ready(
                status(tier = LiveTier.Warm, sources = healthy()),
                pulse(
                    PulseTile(0, deltaSinceOpen = 0, deltaHour = 0, series = quiet, source = healthy()[LiveSource.Reports]),
                    PulseTile(0, deltaHour = 0, series = quiet, source = healthy()[LiveSource.Posts]),
                    PulseTile(0, deltaHour = 0, series = quiet, source = healthy()[LiveSource.Comments]),
                ),
            ),
        )
    }

    @Test
    fun errorBeforeTheFirstAnswer() {
        val failing = source(lastAgo = null, failures = 2, failure = FailureKind.Offline)
        val sources = mapOf(LiveSource.Reports to failing, LiveSource.Posts to failing, LiveSource.Comments to source(lastAgo = null))
        capture(
            "error",
            ready(
                status(sources = sources),
                pulse(
                    PulseTile(null, source = failing),
                    PulseTile(null, source = failing),
                    PulseTile(null, source = sources[LiveSource.Comments]),
                ),
            ),
            widgets = LiveWidgets.Empty,
        )
    }

    @Test
    fun staleAfterMissedTicks() {
        val old = source(lastAgo = 3.minutes, failures = 1, failure = FailureKind.ServerError)
        val sources = mapOf(LiveSource.Reports to old, LiveSource.Posts to old, LiveSource.Comments to old)
        capture("stale", ready(status(sources = sources), normalPulse(sources)))
    }

    @Test
    fun aRefusedSourceHidesItsTileAndSaysSo() {
        val sources = healthy() + (LiveSource.Comments to source(availability = SourceAvailability.Hidden))
        capture("comments-refused", ready(status(sources = sources), normalPulse(sources)))
    }

    @Test
    fun sessionExpiredKeepsTheLastDataGreyed() {
        val sources = healthy().mapValues { (_, s) -> s.copy(lastSuccessAt = now - 4.minutes) }
        capture("session-expired", ready(status(phase = LivePhase.SessionExpired, sources = sources), normalPulse(sources)))
    }

    @Test
    fun pausedByTheModerator() = capture("paused", ready(status(phase = LivePhase.Paused, sources = healthy()), normalPulse(), userPaused = true))

    @Test
    fun dayLimitReached() = capture("day-limit", ready(status(tier = LiveTier.Idle, usedToday = 2_000, capReached = true, sources = healthy()), normalPulse()))

    @Test
    fun refreshingWithTheJustRefreshedNotice() =
        capture("refreshing", ready(status(sources = healthy()), normalPulse(), refreshing = true, notice = CommandCenterNotice.JustRefreshed))

    @Test
    fun largeFontIsOneColumn() = capture("large-font", ready(status(sources = healthy()), normalPulse()), DisplayScale(fontScale = 2f))
}
