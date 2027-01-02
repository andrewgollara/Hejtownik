package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import pl.hejtownik.android.commandcenter.HotFixtures
import pl.hejtownik.android.commandcenter.StaffAccess
import pl.hejtownik.android.commandcenter.healthySource
import pl.hejtownik.android.ui.commandcenter.CommandCenterLinks
import pl.hejtownik.android.ui.commandcenter.HotSpotsWidget
import pl.hejtownik.android.ui.commandcenter.HotThreadsWidget
import pl.hejtownik.android.ui.commandcenter.StaffActivityWidget
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.source.LiveDecision
import pl.hejtownik.core.livewatch.source.StreamState
import pl.hejtownik.core.livewatch.hot.HotSpotsSnapshot
import pl.hejtownik.core.livewatch.hot.HotThreadsSnapshot
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val Now = HotFixtures.now

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h1400dp-xxhdpi")
class HotWidgetsScreenshotTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(name: String, scale: DisplayScale = DisplayScale.Default, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = scale) {
                Surface(color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("commandcenter-hot-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    private val pad = Modifier.fillMaxWidth().padding(HejtoSpacing.l)
    private val links = CommandCenterLinks.None

    @Composable
    private fun Threads(snapshot: HotThreadsSnapshot, answered: Boolean = true, source: pl.hejtownik.core.livewatch.SourceStatus = healthySource(Now)) =
        HotThreadsWidget(snapshot, source, answered, LivePhase.Running, Now, links, onRetry = {}, modifier = pad)

    @Composable
    private fun Spots(snapshot: HotSpotsSnapshot, answered: Boolean = true, source: pl.hejtownik.core.livewatch.SourceStatus = healthySource(Now)) =
        HotSpotsWidget(snapshot, source, answered, LivePhase.Running, Now, links, onRetry = {}, modifier = pad)

    @Composable
    private fun Staff(
        decisions: StreamState<LiveDecision> = HotFixtures.decisions,
        access: StaffAccess = StaffAccess.Aggregates,
        source: pl.hejtownik.core.livewatch.SourceStatus = healthySource(Now),
    ) = StaffActivityWidget(decisions, access, source, LivePhase.Running, Now, links, onRetry = {}, modifier = pad)

    @Test
    fun threads() = capture("threads") { Threads(HotFixtures.threads) }

    @Test
    fun threadsEmpty() = capture("threads-empty") { Threads(HotThreadsSnapshot(emptyList(), atLeast = false)) }

    @Test
    fun threadsLoading() = capture("threads-loading") { Threads(HotThreadsSnapshot.Empty, answered = false, source = healthySource(Now, last = null)) }

    @Test
    fun threadsError() = capture("threads-error") {
        Threads(HotThreadsSnapshot.Empty, answered = false, source = healthySource(Now, last = null, failures = 3, failure = FailureKind.Offline))
    }

    @Test
    fun threadsStale() = capture("threads-stale") { Threads(HotFixtures.threads, source = healthySource(Now, last = 4.minutes)) }

    @Test
    fun spots() = capture("spots") { Spots(HotFixtures.spots) }

    @Test
    fun spotsNoBaseline() = capture("spots-no-baseline") { Spots(HotFixtures.spotsWithoutBaseline) }

    @Test
    fun spotsEmpty() = capture("spots-empty") { Spots(HotSpotsSnapshot(emptyList(), baselineKnown = true, observed = 3.minutes)) }

    @Test
    fun spotsLoading() = capture("spots-loading") { Spots(HotSpotsSnapshot.Empty, answered = false, source = healthySource(Now, last = null)) }

    @Test
    fun spotsError() = capture("spots-error") {
        Spots(HotSpotsSnapshot.Empty, answered = false, source = healthySource(Now, last = null, failures = 3, failure = FailureKind.Offline))
    }

    @Test
    fun staffAggregates() = capture("staff") { Staff(access = StaffAccess(ModeratorLevel.Moderator1, breakdownOptIn = true)) }

    @Test
    fun staffAdminBreakdown() = capture("staff-admin") { Staff(access = StaffAccess(ModeratorLevel.Admin, breakdownOptIn = true)) }

    @Test
    fun staffEmpty() = capture("staff-empty") { Staff(StreamState(items = emptyList(), updatedAt = Now - 5.seconds, revision = 1)) }

    @Test
    fun staffLoading() = capture("staff-loading") { Staff(StreamState(), source = healthySource(Now, last = null)) }

    @Test
    fun staffError() = capture("staff-error") {
        Staff(StreamState(), source = healthySource(Now, last = null, failures = 3, failure = FailureKind.Offline))
    }

    @Test
    fun staffStale() = capture("staff-stale") { Staff(source = healthySource(Now, last = 6.minutes)) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h3600dp-xxhdpi")
class HotWidgetsLargeFontScreenshotTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    @Test
    fun largeFont() {
        var mode by mutableStateOf(ThemeMode.Light)
        val pad = Modifier.fillMaxWidth().padding(HejtoSpacing.l)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = DisplayScale(fontScale = 2f)) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    androidx.compose.foundation.layout.Column {
                        HotThreadsWidget(HotFixtures.threads, healthySource(Now), true, LivePhase.Running, Now, CommandCenterLinks.None, onRetry = {}, modifier = pad)
                        HotSpotsWidget(HotFixtures.spots, healthySource(Now), true, LivePhase.Running, Now, CommandCenterLinks.None, onRetry = {}, modifier = pad)
                        StaffActivityWidget(
                            HotFixtures.decisions, StaffAccess(ModeratorLevel.Admin, breakdownOptIn = true), healthySource(Now), LivePhase.Running, Now,
                            CommandCenterLinks.None, onRetry = {}, modifier = pad,
                        )
                    }
                }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("commandcenter-hot-large-font-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }
}
