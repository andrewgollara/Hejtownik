package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.summon.SummonPhase
import pl.hejtownik.android.summon.SummonUiState
import pl.hejtownik.android.ui.summon.SummonContent
import pl.hejtownik.core.repo.EngagedPartial
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SummonScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(name: String, mode: ThemeMode, state: SummonUiState) {
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false) {
                Surface { Body(state) }
            }
        }
        compose.waitForIdle()
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Composable
    private fun Body(state: SummonUiState) {
        SummonContent(state, onToggle = {}, onStart = {}, onCancel = {}, onBack = {}, onCopy = {}, onShare = {}, onClose = {})
    }

    private val result = SummonUiState(
        phase = SummonPhase.Done,
        count = 34,
        strings = listOf((1..30).joinToString(" ") { "@osoba_$it" }, (31..34).joinToString(" ") { "@osoba-$it" }),
        partial = EngagedPartial.RequestCap,
    )

    @Test
    fun choosingLight() = capture("summon-choosing", ThemeMode.Light, SummonUiState())

    @Test
    fun choosingDark() = capture("summon-choosing", ThemeMode.Dark, SummonUiState())

    @Test
    fun resultLight() = capture("summon-result", ThemeMode.Light, result)

    @Test
    fun resultDark() = capture("summon-result", ThemeMode.Dark, result)
}
