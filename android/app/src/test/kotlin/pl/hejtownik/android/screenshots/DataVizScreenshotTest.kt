package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.HejtoAgeBadge
import pl.hejtownik.designsystem.component.HejtoDataVizSamples
import pl.hejtownik.designsystem.component.HejtoDeltaBaseline
import pl.hejtownik.designsystem.component.HejtoDeltaChip
import pl.hejtownik.designsystem.component.HejtoFreshnessLine
import pl.hejtownik.designsystem.component.HejtoFreshnessState
import pl.hejtownik.designsystem.component.HejtoNewItemsPill
import pl.hejtownik.designsystem.component.HejtoSeverity
import pl.hejtownik.designsystem.component.HejtoSeverityChip
import pl.hejtownik.designsystem.component.HejtoSparkline
import pl.hejtownik.designsystem.component.HejtoStatTile
import pl.hejtownik.designsystem.component.HejtoStatTileState
import pl.hejtownik.designsystem.component.HejtoTone
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h1400dp-xxhdpi")
class DataVizScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val now = 1_000_000_000L

    private fun capture(name: String, displayScale: DisplayScale = DisplayScale.Default, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = displayScale) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
                }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun sparklines() = capture("dataviz-sparklines") {
        val wide = Modifier.fillMaxWidth()
        HejtoSparkline(HejtoDataVizSamples.Rising, wide)
        HejtoSparkline(HejtoDataVizSamples.Falling, wide, tone = HejtoTone.Bad)
        HejtoSparkline(HejtoDataVizSamples.WithGaps, wide, tone = HejtoTone.Good)
        HejtoSparkline(HejtoDataVizSamples.Steady, wide)
        HejtoSparkline(HejtoDataVizSamples.Single, wide)
        HejtoSparkline(HejtoDataVizSamples.Empty, wide)
        HejtoSparkline(HejtoDataVizSamples.Rising, wide, stale = true)
    }

    @Test
    fun deltaChips() = capture("dataviz-delta-chips") {
        HejtoDeltaChip(3, HejtoDeltaBaseline.HourAgo, tone = HejtoTone.Bad)
        HejtoDeltaChip(-2, HejtoDeltaBaseline.SinceOpen, tone = HejtoTone.Good)
        HejtoDeltaChip(0, HejtoDeltaBaseline.YesterdaySameTime)
        HejtoDeltaChip(null, HejtoDeltaBaseline.SinceOpen)
        HejtoDeltaChip(12, HejtoDeltaBaseline.HourAgo, tone = HejtoTone.Good, stale = true)
    }

    @Test
    fun periodDeltaChips() = capture("dataviz-delta-chips-periods") {
        HejtoDeltaChip(5, HejtoDeltaBaseline.YesterdaySameTime, tone = HejtoTone.Bad)
        HejtoDeltaChip(-4, HejtoDeltaBaseline.WeekAgo, tone = HejtoTone.Good)
        HejtoDeltaChip(0, HejtoDeltaBaseline.MonthAgo)
        HejtoDeltaChip(null, HejtoDeltaBaseline.WeekAgo)
    }

    @Test
    fun tallSparklines() = capture("dataviz-sparklines-tall") {
        val wide = Modifier.fillMaxWidth()
        HejtoSparkline(HejtoDataVizSamples.WithGaps, wide, tone = HejtoTone.Good, height = 72.dp)
        HejtoSparkline(HejtoDataVizSamples.Rising, wide, height = 72.dp)
        HejtoSparkline(HejtoDataVizSamples.Empty, wide, height = 72.dp)
    }

    @Test
    fun statTileStates() = capture("dataviz-stat-tile-states") {
        HejtoStatTile("Oczekujące zgłoszenia", "14", baseline = HejtoDeltaBaseline.HourAgo, delta = 3, deltaTone = HejtoTone.Bad, series = HejtoDataVizSamples.Rising)
        HejtoStatTile("Nowe komentarze na godzinę", "212", baseline = HejtoDeltaBaseline.YesterdaySameTime, delta = -9, deltaTone = HejtoTone.Good, series = HejtoDataVizSamples.WithGaps)
        HejtoStatTile("Trafienia obserwatora", "0", baseline = HejtoDeltaBaseline.SinceOpen, delta = null, series = HejtoDataVizSamples.Empty)
        HejtoStatTile("Oczekujące zgłoszenia", "", baseline = HejtoDeltaBaseline.HourAgo, series = HejtoDataVizSamples.Rising, state = HejtoStatTileState.Loading)
        HejtoStatTile(
            "Nowe wpisy na godzinę", "38", baseline = HejtoDeltaBaseline.HourAgo, delta = 5, series = HejtoDataVizSamples.Rising,
            state = HejtoStatTileState.Stale, staleNote = "dane sprzed 3 min",
        )
    }

    @Test
    fun freshnessStates() = capture("dataviz-freshness") {
        HejtoFreshnessState.entries.forEach { state ->
            val ago = if (state == HejtoFreshnessState.Live || state == HejtoFreshnessState.Calm) 12_000L else 3 * 60_000L
            HejtoFreshnessLine(state, lastUpdatedMillis = now - ago, nowMillis = { now }, onRefresh = {})
        }
        HejtoFreshnessLine(HejtoFreshnessState.Live, lastUpdatedMillis = now - 12_000L, nowMillis = { now }, refreshing = true, onRefresh = {})
        HejtoFreshnessLine(HejtoFreshnessState.Offline, lastUpdatedMillis = null, nowMillis = { now }, onRefresh = {})
    }

    @Test
    fun badgesAndPill() = capture("dataviz-badges") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HejtoAgeBadge(4 * 60_000L)
            HejtoAgeBadge(45 * 60_000L)
            HejtoAgeBadge(3 * 3_600_000L)
            HejtoAgeBadge(9 * 3_600_000L)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HejtoSeverity.entries.forEach { HejtoSeverityChip(it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HejtoNewItemsPill(1, onClick = {})
            HejtoNewItemsPill(3, onClick = {})
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HejtoNewItemsPill(12, onClick = {})
            HejtoNewItemsPill(240, onClick = {})
        }
    }

    @Composable
    private fun PulseStrip() {
        HejtoFreshnessLine(HejtoFreshnessState.Live, lastUpdatedMillis = now - 12_000L, nowMillis = { now }, onRefresh = {})
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HejtoStatTile("Oczekujące zgłoszenia", "14", baseline = HejtoDeltaBaseline.HourAgo, delta = 3, deltaTone = HejtoTone.Bad, series = HejtoDataVizSamples.Rising)
                HejtoStatTile("Nowe komentarze na godzinę", "212", baseline = HejtoDeltaBaseline.YesterdaySameTime, delta = -9, deltaTone = HejtoTone.Good, series = HejtoDataVizSamples.WithGaps)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HejtoStatTile("Nowe wpisy na godzinę", "38", baseline = HejtoDeltaBaseline.HourAgo, delta = 5, deltaTone = HejtoTone.Good, series = HejtoDataVizSamples.Falling)
                HejtoStatTile("Trafienia obserwatora", "0", baseline = HejtoDeltaBaseline.SinceOpen, delta = null, series = HejtoDataVizSamples.Empty)
            }
        }
    }

    @Test
    fun pulseStrip() = capture("dataviz-pulse-strip") { PulseStrip() }

    @Test
    fun pulseStripLargeFont() = capture("dataviz-pulse-strip-large-font", DisplayScale(fontScale = 2f)) { PulseStrip() }
}
