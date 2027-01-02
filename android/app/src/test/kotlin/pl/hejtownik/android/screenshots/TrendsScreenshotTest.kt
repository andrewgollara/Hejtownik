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
import pl.hejtownik.android.ui.commandcenter.TrendsCard
import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.TrendPeriod
import pl.hejtownik.core.livewatch.Trends
import pl.hejtownik.core.livewatch.TrendsSnapshot
import pl.hejtownik.core.livewatch.demo.DemoHistory
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.time.ZoneId
import kotlin.math.sin
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal val TrendsNow: Instant = Instant.fromEpochMilliseconds(1_800_000_000_000L)
internal val TrendsZone: ZoneId = ZoneId.of("Europe/Warsaw")

internal fun trendsHistory(): LiveHistory = LiveHistory(object : Clock {
    override fun now(): Instant = TrendsNow
}).also { it.restore(DemoHistory.snapshot(TrendsNow)) }

internal fun gappedHistory(): LiveHistory {
    val history = LiveHistory(object : Clock {
        override fun now(): Instant = TrendsNow
    })
    fun session(ago: Duration, length: Duration) {
        var t = TrendsNow - ago
        var i = 0
        while (t < TrendsNow - ago + length) {
            val wave = sin(i / 5.0)
            history.record(HistoryMetric.Posts, (2 + 2 * wave).toInt().coerceAtLeast(0) + 1, at = t)
            history.record(HistoryMetric.Comments, (7 + 5 * wave).toInt().coerceAtLeast(0) + 2, at = t)
            history.record(HistoryMetric.PendingReports, 9 + (3 * wave).toInt() + i / 12, at = t)
            t += 5.minutes
            i++
        }
    }
    session(22.hours, 6.hours)
    session(10.hours, 3.hours)
    session(100.minutes, 95.minutes)
    return history
}

internal fun justStartedHistory(): LiveHistory {
    val history = LiveHistory(object : Clock {
        override fun now(): Instant = TrendsNow
    })
    for (i in 0 until 2) {
        val at = TrendsNow - 10.minutes + (i * 5).minutes
        history.record(HistoryMetric.Posts, 1, at = at)
        history.record(HistoryMetric.Comments, 4, at = at)
        history.record(HistoryMetric.PendingReports, 6, at = at)
    }
    return history
}

private fun LiveHistory.trends(): TrendsSnapshot = Trends.compute(this, TrendsNow)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h1500dp-xxhdpi")
class TrendsScreenshotTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(name: String, trends: TrendsSnapshot, period: TrendPeriod, scale: DisplayScale = DisplayScale.Default) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = scale) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Card(trends, period)
                }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("commandcenter-trends-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Composable
    private fun Card(trends: TrendsSnapshot, period: TrendPeriod) {
        TrendsCard(trends = trends, period = period, onPeriod = {}, now = TrendsNow, modifier = Modifier.fillMaxWidth().padding(HejtoSpacing.l), zone = TrendsZone)
    }

    @Test
    fun day() = capture("day", trendsHistory().trends(), TrendPeriod.Day)

    @Test
    fun week() = capture("week", trendsHistory().trends(), TrendPeriod.Week)

    @Test
    fun month() = capture("month", trendsHistory().trends(), TrendPeriod.Month)

    @Test
    fun gaps() = capture("gaps", gappedHistory().trends(), TrendPeriod.Day)

    @Test
    fun empty() = capture("empty", LiveHistory(object : Clock {
        override fun now(): Instant = TrendsNow
    }).trends(), TrendPeriod.Day)

    @Test
    fun justStarted() = capture("just-started", justStartedHistory().trends(), TrendPeriod.Day)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h3400dp-xxhdpi")
class TrendsLargeFontScreenshotTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    @Test
    fun largeFont() {
        var mode by mutableStateOf(ThemeMode.Light)
        val trends = trendsHistory().trends()
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = DisplayScale(fontScale = 2f)) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    TrendsCard(trends = trends, period = TrendPeriod.Day, onPeriod = {}, now = TrendsNow, modifier = Modifier.fillMaxWidth().padding(HejtoSpacing.l), zone = TrendsZone)
                }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("commandcenter-trends-large-font-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }
}
