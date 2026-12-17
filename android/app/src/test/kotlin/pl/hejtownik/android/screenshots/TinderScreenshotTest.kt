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
import pl.hejtownik.android.tinder.TinderMatchSheet
import pl.hejtownik.android.tinder.TinderNotice
import pl.hejtownik.android.tinder.TinderNoticeKind
import pl.hejtownik.android.tinder.TinderPost
import pl.hejtownik.android.tinder.TinderPosts
import pl.hejtownik.android.tinder.TinderUiState
import pl.hejtownik.android.ui.tinder.MatchSheetContent
import pl.hejtownik.android.ui.tinder.TinderActions
import pl.hejtownik.android.ui.tinder.TinderContent
import pl.hejtownik.core.repo.SessionStep
import pl.hejtownik.core.words.MatchLevel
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

    private val anna = TinderCard("anna_test", "Gwiazdor", null, MatchLevel.Strong, listOf("rower", "kawa", "ogródek"))
    private val deck = TinderUiState(
        load = TinderLoad.Ready,
        deck = listOf(anna, TinderCard("bartek_test", null, null, MatchLevel.Some, emptyList())),
        matches = listOf(TinderMatch("celina_test", null, "Mistrz", listOf("kuchnia")), TinderMatch("darek_test", null, null, emptyList())),
        canUndo = true,
        hasPasses = true,
    )

    private fun capture(mode: ThemeMode, name: String, content: @Composable () -> Unit, open: () -> Unit = {}) {
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface { content() } }
        }
        compose.waitForIdle()
        open()
        compose.waitForIdle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    private fun capture(mode: ThemeMode, name: String, state: TinderUiState, open: () -> Unit = {}) =
        capture(mode, name, { TinderContent(state = state, actions = TinderActions(), onBack = {}) }, open)

    @Test
    fun deckLight() = capture(ThemeMode.Light, "tinder-card", deck)

    @Test
    fun deckDark() = capture(ThemeMode.Dark, "tinder-card", deck)

    @Test
    fun endOfDeckLight() = capture(ThemeMode.Light, "tinder-end", deck.copy(deck = emptyList(), canSearchFurther = true))

    @Test
    fun matchesLight() = capture(ThemeMode.Light, "tinder-matches", deck) { compose.onNodeWithContentDescription("Dopasowania: 2").performClick() }

    @Test
    fun matchSheetLight() = capture(
        ThemeMode.Light,
        "tinder-match",
        {
            MatchSheetContent(
                TinderMatchSheet(
                    TinderMatch("anna_test", null, "Gwiazdor", listOf("rower", "kawa")),
                    TinderPosts.Loaded(listOf(TinderPost("a", "Jak naprawić łańcuch w rowerze", 1_700_000_000_000, listOf("rower")), TinderPost("b", "Kawa z ekspresu czy z kawiarki", 1_690_000_000_000, emptyList()))),
                ),
                TinderActions(),
            )
        },
    )

    @Test
    fun buildingLight() = capture(ThemeMode.Light, "tinder-building", TinderUiState(load = TinderLoad.Building(SessionStep.Comparing, 12)))

    @Test
    fun coldStartLight() = capture(ThemeMode.Light, "tinder-cold-start", deck.copy(notice = TinderNotice(TinderNoticeKind.ColdStart)))
}
