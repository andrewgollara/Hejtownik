package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.tinder.TinderCard
import pl.hejtownik.android.tinder.TinderLoad
import pl.hejtownik.android.tinder.TinderMatch
import pl.hejtownik.android.tinder.TinderUiState
import pl.hejtownik.android.ui.tinder.TinderActions
import pl.hejtownik.android.ui.tinder.TinderContent
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class TinderScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val anna = TinderCard("anna_test", "anna_test", "Gwiazda", null, "Cześć, widziałaś ten wpis o kotach? Padłem.")
    private val deck = TinderUiState(
        load = TinderLoad.Ready,
        deck = listOf(anna, TinderCard("bartek_test", "bartek_test", null, null, "Do jutra")),
        matches = listOf(TinderMatch("celina_test", null), TinderMatch("darek_test", null)),
        canUndo = true,
        hasPasses = true,
    )

    private fun capture(mode: ThemeMode, name: String, state: TinderUiState, open: () -> Unit = {}) {
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface { Screen(state) } }
        }
        compose.waitForIdle()
        open()
        compose.waitForIdle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Composable
    private fun Screen(state: TinderUiState) = TinderContent(state = state, actions = TinderActions(), onBack = {})

    @Test
    fun deckLight() = capture(ThemeMode.Light, "tinder-card", deck)

    @Test
    fun deckDark() = capture(ThemeMode.Dark, "tinder-card", deck)

    @Test
    fun endOfDeckLight() = capture(ThemeMode.Light, "tinder-end", deck.copy(deck = emptyList()))

    @Test
    fun matchesLight() = capture(ThemeMode.Light, "tinder-matches", deck) { compose.onNodeWithContentDescription("Dopasowania: 2").performClick() }
}
