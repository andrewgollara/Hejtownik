package pl.hejtownik.android.commandcenter

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.ui.commandcenter.CommandCenterActions
import pl.hejtownik.android.ui.commandcenter.CommandCenterContent
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
class CommandCenterPerformanceTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    @Test
    fun oneUpdateOfTheWholePanelIsCheapAndTheFirstCompositionIsMeasured() {
        val (first, widgets) = PolishFixtures.fullState()
        var screen by mutableStateOf(first)
        compose.mainClock.autoAdvance = false
        val openStart = System.nanoTime()
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    CommandCenterContent(
                        screen = screen,
                        now = PolishFixtures.now,
                        nowMillis = { PolishFixtures.now.toEpochMilliseconds() },
                        actions = CommandCenterActions(),
                        modifier = Modifier.fillMaxSize(),
                        widgets = widgets,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        val firstDrawMillis = (System.nanoTime() - openStart) / 1_000_000.0

        val warm = 10
        val runs = 60
        val millis = DoubleArray(runs)
        repeat(warm + runs) { n ->
            val tile = first.state.pulse.pending
            val next = first.copy(state = first.state.copy(pulse = first.state.pulse.copy(pending = tile.copy(value = (tile.value ?: 0) + n))))
            val start = System.nanoTime()
            compose.runOnUiThread { screen = next }
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeByFrame()
            if (n >= warm) millis[n - warm] = (System.nanoTime() - start) / 1_000_000.0
        }
        val sorted = millis.sorted()
        val median = sorted[runs / 2]
        val p95 = sorted[(runs * 95 / 100).coerceAtMost(runs - 1)]
        println("CC_PERF first composition and draw of the full panel: ${"%.1f".format(firstDrawMillis)} ms (JVM, cold, includes class loading)")
        println("CC_PERF one pending-count update of the full panel, $runs runs after $warm warm-ups: median ${"%.1f".format(median)} ms, P95 ${"%.1f".format(p95)} ms, max ${"%.1f".format(sorted.last())} ms (JVM, host CPU)")
        assertTrue(p95 < 400.0, "one update of the panel should not cost hundreds of milliseconds of host CPU: P95 $p95 ms")
    }
}
