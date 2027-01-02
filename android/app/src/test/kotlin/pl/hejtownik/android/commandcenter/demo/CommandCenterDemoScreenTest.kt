package pl.hejtownik.android.commandcenter.demo

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.activity.ComponentActivity
import android.view.WindowManager
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.ui.commandcenter.CommandCenterActions
import pl.hejtownik.android.ui.commandcenter.demo.CommandCenterDemoContent
import pl.hejtownik.android.ui.commandcenter.demo.CommandCenterDemoScreen
import pl.hejtownik.designsystem.theme.HejtoDarkColorScheme
import pl.hejtownik.designsystem.theme.HejtoLightColorScheme
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi")
class CommandCenterDemoScreenTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val banner = "Tryb pokazowy: dane syntetyczne"

    @Test
    fun theBannerIsOnEveryStateOfTheDemo() {
        var shown by mutableStateOf(DemoStates.surge)
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                CommandCenterDemoContent(
                    state = shown,
                    now = DemoStates.now,
                    nowMillis = { DemoStates.now.toEpochMilliseconds() },
                    actions = CommandCenterActions(),
                    sheetOpen = false,
                    onSheetOpen = {},
                    onFast = {},
                    onBack = {},
                )
            }
        }
        for (state in DemoStates.all.values) {
            shown = state
            compose.waitForIdle()
            compose.onNodeWithText(banner).assertIsDisplayed()
            compose.onNodeWithText("Nic nie jest pobierane z hejto.pl ani wysyłane.").assertIsDisplayed()
        }
    }

    @Test
    fun theExampleActionOpensASheetThatSaysNothingIsSentAndOnlyCloses() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                CommandCenterDemoContent(
                    state = DemoStates.surge,
                    now = DemoStates.now,
                    nowMillis = { DemoStates.now.toEpochMilliseconds() },
                    actions = CommandCenterActions(),
                    sheetOpen = open,
                    onSheetOpen = { open = it },
                    onFast = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("W trybie pokazowym nic nie jest wysyłane").assertDoesNotExist()
        compose.onNodeWithText("Przykładowa akcja").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("W trybie pokazowym nic nie jest wysyłane").assertExists()
        compose.onNodeWithText(banner).assertExists()
        compose.onNodeWithText("Odrzuć zgłoszenie").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("W trybie pokazowym nic nie jest wysyłane").assertDoesNotExist()
    }

    @Test
    fun everyTapOnTheListsOnlyOpensTheExampleSheet() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                CommandCenterDemoContent(
                    state = DemoStates.surge,
                    now = DemoStates.now,
                    nowMillis = { DemoStates.now.toEpochMilliseconds() },
                    actions = CommandCenterActions(),
                    sheetOpen = open,
                    onSheetOpen = { open = it },
                    onFast = {},
                    onBack = {},
                )
            }
        }
        val inert = "W trybie pokazowym nic nie jest wysyłane"
        fun closeSheet() {
            compose.onNodeWithText("Odrzuć zgłoszenie").performClick()
            compose.waitForIdle()
            compose.onNodeWithText(inert).assertDoesNotExist()
        }

        compose.onNodeWithContentDescription("Wszystkie zgłoszenia, otwiera pełną kolejkę").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(inert).assertExists()
        closeSheet()
        compose.onAllNodesWithContentDescription("Powody:", substring = true)[0].performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(inert).assertExists()
        closeSheet()
        compose.onAllNodesWithContentDescription("Moderuj wpis")[0].performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(inert).assertExists()
        compose.onNodeWithText(banner).assertExists()
        closeSheet()
    }

    @Test
    @Config(application = Application::class, qualifiers = "w800dp-h360dp-xxhdpi")
    fun inLandscapeAtLargeFontOnlyTheBannerStaysPinnedAndTheControlsScrollAway() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false, displayScale = DisplayScale(fontScale = 2f)) {
                CommandCenterDemoContent(
                    state = DemoStates.surge,
                    now = DemoStates.now,
                    nowMillis = { DemoStates.now.toEpochMilliseconds() },
                    actions = CommandCenterActions(),
                    sheetOpen = false,
                    onSheetOpen = {},
                    onFast = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText(banner).assertIsDisplayed()
        compose.onNodeWithText("Przyspiesz").assertExists()
        compose.onNodeWithText("Kolejka zgłoszeń").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(banner).assertIsDisplayed()
        compose.onNodeWithText("Przyspiesz").assertIsNotDisplayed()
        compose.onNodeWithText("Nowa treść").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theStageAndTheSwitchAreShown() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                CommandCenterDemoContent(
                    state = DemoStates.sourceRefused,
                    now = DemoStates.now,
                    nowMillis = { DemoStates.now.toEpochMilliseconds() },
                    actions = CommandCenterActions(),
                    sheetOpen = false,
                    onSheetOpen = {},
                    onFast = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("Etap 9 z 9: Jedno źródło odmawia dostępu").assertIsDisplayed()
        compose.onNodeWithText("Przyspiesz").assertIsDisplayed()
        compose.onNodeWithText("1 s ekranu to 1 min scenariusza").assertIsDisplayed()
    }

    @Test
    fun theRealScreenOpensTheDemoForAnyoneWithTheBannerAndASecureWindow() {
        val started = mutableListOf<DemoRun>()
        val vm = CommandCenterDemoViewModel { profile -> SyntheticDemoRuns().start(profile).also { started += it } }
        compose.setContent { HejtownikTheme(dynamicColor = false) { CommandCenterDemoScreen(onBack = {}, viewModel = vm) } }
        compose.waitForIdle()
        compose.onNodeWithText(banner).assertIsDisplayed()
        compose.onNodeWithText("Etap 1 z 9: Spokojny początek").assertIsDisplayed()
        val activity = (compose as AndroidComposeTestRule<*, *>).activity as ComponentActivity
        assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0, "FLAG_SECURE is on")
        started.forEach { it.close() }
    }

    private fun contrast(a: Color, b: Color): Double {
        fun lum(c: Color): Double = c.luminance().toDouble()
        val (hi, lo) = lum(a).coerceAtLeast(lum(b)) to lum(a).coerceAtMost(lum(b))
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun theBannerAndTheBarColoursAreReadableInLightAndDark() {
        for ((name, scheme) in listOf("light" to HejtoLightColorScheme, "dark" to HejtoDarkColorScheme)) {
            val ratio = contrast(scheme.onTertiaryContainer, scheme.tertiaryContainer)
            assertTrue(ratio >= 4.5, "$name: banner text is $ratio:1 on its strip")
            val onSheet = contrast(scheme.tertiary, scheme.surfaceContainer)
            assertTrue(onSheet >= 4.5, "$name: the inert note is $onSheet:1 on the sheet")
        }
    }
}
