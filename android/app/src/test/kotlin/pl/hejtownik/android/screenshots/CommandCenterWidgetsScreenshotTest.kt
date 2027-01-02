package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import pl.hejtownik.android.commandcenter.CommandCenterWidgetFixtures
import pl.hejtownik.android.commandcenter.LiveWidgets
import pl.hejtownik.android.commandcenter.healthySource
import pl.hejtownik.android.ui.commandcenter.CommandCenterLinks
import pl.hejtownik.android.ui.commandcenter.NewContentStreamWidget
import pl.hejtownik.android.ui.commandcenter.ReportQueueWidget
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.source.ReportsState
import pl.hejtownik.core.livewatch.source.StreamState
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h1500dp-xxhdpi")
class CommandCenterWidgetsScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)
    private val fixtures = CommandCenterWidgetFixtures

    private fun ok() = healthySource(now)

    private fun failing(failure: FailureKind = FailureKind.Offline, last: kotlin.time.Duration? = null) = healthySource(now, last = last, failures = 2, failure = failure)

    @Composable
    private fun Panel(
        widgets: LiveWidgets,
        reports: SourceStatus = ok(),
        posts: SourceStatus = ok(),
        comments: SourceStatus = ok(),
        showQueue: Boolean = true,
        showStream: Boolean = true,
    ) {
        Column(Modifier.fillMaxWidth().padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
            if (showQueue) ReportQueueWidget(widgets.reports, reports, LivePhase.Running, now, CommandCenterLinks.None, {})
            if (showStream) {
                NewContentStreamWidget(widgets.posts, widgets.comments, posts, comments, LivePhase.Running, now, CommandCenterLinks(canModerate = { true }), {})
            }
        }
    }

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
            compose.onRoot().shoot("commandcenter-widgets-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun normal() = capture("normal") { Panel(fixtures.widgets(now)) }

    @Test
    fun loading() = capture("loading") {
        val none = healthySource(now, last = null)
        Panel(LiveWidgets.Empty, reports = none, posts = none, comments = none)
    }

    @Test
    fun empty() = capture("empty") {
        Panel(LiveWidgets(ReportsState(total = 0, updatedAt = now), StreamState(updatedAt = now), StreamState(updatedAt = now)))
    }

    @Test
    fun error() = capture("error") {
        Panel(LiveWidgets.Empty, reports = failing(), posts = failing(), comments = failing())
    }

    @Test
    fun stale() = capture("stale") {
        val old = failing(FailureKind.ServerError, last = 3.minutes)
        Panel(fixtures.widgets(now), reports = old, posts = old, comments = old)
    }

    @Test
    fun commentsRefused() = capture("comments-refused") {
        Panel(fixtures.widgets(now), comments = healthySource(now, availability = SourceAvailability.Hidden))
    }

    @Test
    fun streamRefusedHidesTheWidget() = capture("stream-forbidden") {
        val hidden = healthySource(now, availability = SourceAvailability.Hidden)
        Panel(fixtures.widgets(now), posts = hidden, comments = hidden)
    }

    @Test
    fun cleanStream() = capture("stream-clean") {
        val clean = LiveWidgets(
            fixtures.queue(now),
            StreamState(items = listOf(fixtures.livePost("q1", now - 1.minutes)), updatedAt = now),
            StreamState(items = listOf(fixtures.liveComment("q2", now - 2.minutes)), updatedAt = now),
        )
        Panel(clean, showQueue = false)
    }

    @Test
    fun pillWithNewItems() {
        var posts by mutableStateOf(fixtures.posts(now))
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Panel(LiveWidgets(fixtures.queue(now), posts, fixtures.comments(now)), showQueue = false)
                }
            }
        }
        compose.waitForIdle()
        posts = StreamState(
            items = List(3) { fixtures.livePost("n$it", now + (it + 1).seconds, title = "Świeży wpis $it") } + posts.items,
            updatedAt = now,
            revision = 2,
        )
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("commandcenter-widgets-pill-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun largeFont() = capture("large-font", DisplayScale(fontScale = 2f)) { Panel(fixtures.widgets(now)) }
}
