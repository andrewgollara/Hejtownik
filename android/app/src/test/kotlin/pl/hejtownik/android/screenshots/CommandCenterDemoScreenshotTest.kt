package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.commandcenter.demo.CommandCenterDemoState
import pl.hejtownik.android.commandcenter.demo.DemoStates
import pl.hejtownik.android.ui.commandcenter.CommandCenterActions
import pl.hejtownik.android.ui.commandcenter.demo.CommandCenterDemoContent
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h1800dp-xxhdpi")
class CommandCenterDemoScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(name: String, state: CommandCenterDemoState, sheetOpen: Boolean = false, displayScale: DisplayScale = DisplayScale.Default) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = displayScale) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    CommandCenterDemoContent(
                        state = state,
                        now = DemoStates.now,
                        nowMillis = { DemoStates.now.toEpochMilliseconds() },
                        actions = CommandCenterActions(),
                        sheetOpen = sheetOpen,
                        onSheetOpen = {},
                        onFast = {},
                        onBack = {},
                    )
                }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("commandcenter-demo-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun surge() = capture("surge", DemoStates.surge)

    @Test
    fun loading() = capture("loading", DemoStates.loading)

    @Test
    fun rateLimited() = capture("rate-limited", DemoStates.rateLimited)

    @Test
    fun slowServerGoesStale() = capture("stale", DemoStates.stale)

    @Test
    fun offline() = capture("offline", DemoStates.offline)

    @Test
    fun sessionExpired() = capture("session-expired", DemoStates.sessionExpired)

    @Test
    fun dayLimit() = capture("day-limit", DemoStates.dayLimit)

    @Test
    fun aRefusedSourceWithPrzyspieszOn() = capture("source-refused", DemoStates.sourceRefused)

    @Test
    fun theExampleConfirmationSheet() = capture("sheet", DemoStates.surge, sheetOpen = true)

    @Test
    fun largeFont() = capture("large-font", DemoStates.surge, displayScale = DisplayScale(fontScale = 2f))
}
