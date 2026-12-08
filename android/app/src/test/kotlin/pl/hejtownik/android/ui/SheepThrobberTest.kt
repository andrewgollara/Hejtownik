package pl.hejtownik.android.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoProgressButton
import pl.hejtownik.designsystem.component.HejtoThrobber
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.designsystem.component.drawStillSheep
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.assertEquals
import pl.hejtownik.designsystem.component.HejtoSheep
import pl.hejtownik.designsystem.component.HejtoSheepHero
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SheepThrobberTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun show(style: ThrobberStyle, content: @Composable () -> Unit) {
        compose.setContent { HejtownikTheme(throbber = style) { Box { content() } } }
        compose.waitForIdle()
    }

    @Test
    fun withTheStandardChoiceTheLoadingIndicatorKeepsItsOwnSize() {
        show(ThrobberStyle.Standard) { HejtoLoadingIndicator() }
        compose.onNodeWithContentDescription("Wczytywanie").assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun theSheepIsOneAndAHalfTimesTheIndicatorAndStillSaysWczytywanie() {
        show(ThrobberStyle.Sheep) { HejtoLoadingIndicator() }
        compose.onNodeWithContentDescription("Wczytywanie").assertWidthIsEqualTo(72.dp).assertHeightIsEqualTo(72.dp)
    }

    @Test
    fun theAstronautIsOneAndAHalfTimesTheIndicatorAndStillSaysWczytywanie() {
        show(ThrobberStyle.Astronaut) { HejtoLoadingIndicator() }
        compose.onNodeWithContentDescription("Wczytywanie").assertWidthIsEqualTo(72.dp).assertHeightIsEqualTo(72.dp)
    }

    @Test
    fun aThrobberInAButtonSlotKeepsTheSlotWhateverTheChoice() {
        var style by mutableStateOf(ThrobberStyle.Standard)
        compose.setContent { HejtownikTheme(throbber = style) { Box { HejtoThrobber(Modifier.testTag("slot"), slot = 24.dp, overflow = true) } } }
        for (choice in ThrobberStyle.entries) {
            compose.runOnIdle { style = choice }
            compose.waitForIdle()
            compose.onNodeWithTag("slot").assertWidthIsEqualTo(24.dp).assertHeightIsEqualTo(24.dp)
        }
    }

    @Test
    fun theLoadingButtonDoesNotGrowForTheThrobberWhateverTheChoice() {
        var style by mutableStateOf(ThrobberStyle.Standard)
        compose.setContent {
            HejtownikTheme(throbber = style) {
                Box { HejtoProgressButton(text = "Zaloguj się", onClick = {}, loading = true, modifier = Modifier.testTag("button")) }
            }
        }
        val sizes = ThrobberStyle.entries.map { choice ->
            compose.runOnIdle { style = choice }
            compose.waitForIdle()
            compose.onNodeWithTag("button").fetchSemanticsNode().size
        }
        assertEquals(1, sizes.toSet().size, "the button is as big with every throbber: $sizes")
    }

    private fun blackLensPixels(calm: Boolean): Int {
        val side = 600
        val image = ImageBitmap(side, side)
        CanvasDrawScope().draw(Density(3f), LayoutDirection.Ltr, Canvas(image), Size(side.toFloat(), side.toFloat())) {
            drawRect(Color.White)
            drawStillSheep(side.toFloat(), calm = calm)
        }
        val bitmap = image.asAndroidBitmap()
        val pixels = IntArray(side * side).also { bitmap.getPixels(it, 0, side, 0, 0, side, side) }
        return pixels.count { it == 0xFF000000.toInt() }
    }

    @Test
    fun theSheepWearsBlackSunglassesInEveryPose() {

        assertTrue(blackLensPixels(calm = false) > 3000, "the dancing sheep has sunglasses")
        assertTrue(blackLensPixels(calm = true) > 3000, "the calm sheep has sunglasses")
    }

    @Test
    fun theHeroSheepIsDescribedOrDecorative() {
        show(ThrobberStyle.Standard) { HejtoSheepHero() }
        compose.onNodeWithContentDescription("Tańcząca owca").assertWidthIsEqualTo(88.dp)
    }

    @Test
    fun aDecorativeSheepSaysNothing() {
        show(ThrobberStyle.Standard) { HejtoSheepHero(decorative = true) }
        compose.onAllNodesWithContentDescription("Tańcząca owca").assertCountEquals(0)
    }

    private fun frameAfter(millis: Long): List<Int> {
        compose.mainClock.advanceTimeBy(millis)
        val bitmap = compose.onNodeWithTag("sheep").captureToImage().asAndroidBitmap()
        return IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }.toList()
    }

    private fun showSheep(reducedMotion: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                HejtoSheep(Modifier.testTag("sheep"), animated = true)
            }
        }
    }

    @Test
    fun underReducedMotionTheSheepStandsStill() {
        showSheep(reducedMotion = true)
        val first = frameAfter(0)
        assertContentEquals(first, frameAfter(300))
    }

    @Test
    fun theCalmSheepMovesOnlySlowlyAndStandsStillUnderReducedMotion() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) { HejtoSheep(Modifier.testTag("sheep"), calm = true) }
        }
        val first = frameAfter(0)
        assertContentEquals(first, frameAfter(1500))
    }

    @Test
    fun otherwiseTheCalmSheepSlidesItsElbow() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotion provides false) { HejtoSheep(Modifier.testTag("sheep"), calm = true) }
        }
        val first = frameAfter(0)
        assertFalse(first == frameAfter(1500), "the elbow has moved")
    }

    @Test
    fun otherwiseTheSheepDances() {
        showSheep(reducedMotion = false)
        val first = frameAfter(0)
        assertFalse(first == frameAfter(225), "the frame a quarter of a loop later differs")
        assertTrue(first.isNotEmpty())
    }
}
