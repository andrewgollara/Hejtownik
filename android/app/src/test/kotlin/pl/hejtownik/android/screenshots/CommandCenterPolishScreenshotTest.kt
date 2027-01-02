package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.commandcenter.LiveWidgets
import pl.hejtownik.android.commandcenter.PanelMarks
import pl.hejtownik.android.commandcenter.PolishFixtures
import pl.hejtownik.android.commandcenter.StaffAccess
import pl.hejtownik.android.commandcenter.demo.DemoStates
import pl.hejtownik.android.commandcenter.handledKeyOf
import pl.hejtownik.android.ui.commandcenter.CommandCenterActions
import pl.hejtownik.android.ui.commandcenter.CommandCenterContent
import pl.hejtownik.android.ui.commandcenter.CommandCenterLinks
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h1400dp-xxhdpi")
class CommandCenterPolishScreenshotTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val handled = PanelMarks.None.withSeen(listOf("post:p2", "comment:c1")).withHandled(handledKeyOf(false, "wpis-p1"))

    private fun capture(name: String, displayScale: DisplayScale = DisplayScale.Default, marks: PanelMarks = handled, reducedMotion: Boolean = false) {
        val (screen, widgets) = PolishFixtures.fullState()
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = displayScale) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        CommandCenterContent(
                            screen = screen,
                            now = PolishFixtures.now,
                            nowMillis = { PolishFixtures.now.toEpochMilliseconds() },
                            actions = CommandCenterActions(),
                            modifier = Modifier.fillMaxSize(),
                            widgets = widgets,
                            links = CommandCenterLinks(canModerate = { true }),
                            staffAccess = StaffAccess(ModeratorLevel.Admin, breakdownOptIn = false),
                            onOpenActionLog = {},
                            panelMarks = marks,
                        )
                    }
                }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("commandcenter-polish-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun phone() = capture("phone")

    @Test
    fun largeFont() = capture("large-font", DisplayScale(fontScale = 2f))

    @Test
    @Config(qualifiers = "w840dp-h900dp-xxhdpi")
    fun tabletTwoPanes() = capture("tablet")

    @Test
    @Config(qualifiers = "w800dp-h360dp-xxhdpi")
    fun phoneOnItsSide() = capture("landscape")

    private fun frames(reduced: Boolean, loading: Boolean): Pair<android.graphics.Bitmap, android.graphics.Bitmap> {
        val (full, widgets) = PolishFixtures.fullState()
        val screen = if (loading) DemoStates.loading.panel else full
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {

                CompositionLocalProvider(LocalReducedMotion provides reduced) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        CommandCenterContent(
                            screen = screen,
                            now = PolishFixtures.now,
                            nowMillis = { PolishFixtures.now.toEpochMilliseconds() },
                            actions = CommandCenterActions(),
                            modifier = Modifier.fillMaxSize(),
                            widgets = if (loading) LiveWidgets.Empty else widgets,
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(300)

        compose.onRoot().captureToImage()
        compose.mainClock.advanceTimeByFrame()
        val first = compose.onRoot().captureToImage().asAndroidBitmap().copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        compose.mainClock.advanceTimeBy(1_700)
        val second = compose.onRoot().captureToImage().asAndroidBitmap().copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        return first to second
    }

    @Test
    fun withAnimationsOffTheFullPanelStandsStill() {
        val (first, second) = frames(reduced = true, loading = false)
        assertTrue(first.sameAs(second), "with animations off the panel is still at 300 ms and at 2 s")
    }

    @Test
    fun withAnimationsOffTheLoadingPanelStandsStill() {
        val (first, second) = frames(reduced = true, loading = true)
        assertTrue(first.sameAs(second), "with animations off the loading panel is still at 300 ms and at 2 s")
    }
}
