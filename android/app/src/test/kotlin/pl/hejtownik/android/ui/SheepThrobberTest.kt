package pl.hejtownik.android.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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

    private fun show(sheep: Boolean, content: @Composable () -> Unit) {
        compose.setContent { HejtownikTheme(sheepThrobbers = sheep) { Box { content() } } }
        compose.waitForIdle()
    }

    @Test
    fun withTheSwitchOffTheLoadingIndicatorKeepsItsOwnSize() {
        show(sheep = false) { HejtoLoadingIndicator() }
        compose.onNodeWithContentDescription("Wczytywanie").assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun withTheSwitchOnTheSheepIsOneAndAHalfTimesTheIndicatorAndStillSaysWczytywanie() {
        show(sheep = true) { HejtoLoadingIndicator() }
        compose.onNodeWithContentDescription("Wczytywanie").assertWidthIsEqualTo(72.dp).assertHeightIsEqualTo(72.dp)
    }

    @Test
    fun theHeroSheepIsDescribedOrDecorative() {
        show(sheep = false) { HejtoSheepHero() }
        compose.onNodeWithContentDescription("Tańcząca owca").assertWidthIsEqualTo(88.dp)
    }

    @Test
    fun aDecorativeSheepSaysNothing() {
        show(sheep = false) { HejtoSheepHero(decorative = true) }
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
    fun otherwiseTheSheepDances() {
        showSheep(reducedMotion = false)
        val first = frameAfter(0)
        assertFalse(first == frameAfter(225), "the frame a quarter of a loop later differs")
        assertTrue(first.isNotEmpty())
    }
}
