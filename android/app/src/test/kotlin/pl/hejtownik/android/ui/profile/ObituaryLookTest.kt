package pl.hejtownik.android.ui.profile

import android.app.Application
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ObituaryLookTest {

    private fun draw(background: Color): android.graphics.Bitmap {
        val bitmap = ImageBitmap(200, 200)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(200f, 200f)) {
            drawObituary { drawRect(background) }
        }
        return bitmap.asAndroidBitmap()
    }

    @Test
    fun colourFadesToGrey() {
        val bitmap = draw(Color(0xFFE53935))
        val p = bitmap.getPixel(50, 150)
        val (r, g, b) = Triple(android.graphics.Color.red(p), android.graphics.Color.green(p), android.graphics.Color.blue(p))
        assertTrue(abs(r - g) <= 2 && abs(g - b) <= 2, "grey expected, got $r,$g,$b")
        assertTrue(r in 40..200, "a mid grey, not black or white: $r")
    }

    @Test
    fun theRibbonCrossesTheTopEndCornerAndTheRestIsThePage() {
        val bitmap = draw(Color.White)

        assertEquals(Color.Black.toArgb(), bitmap.getPixel(200 - 30, 30), "the ribbon is black")

        assertTrue(android.graphics.Color.red(bitmap.getPixel(198, 2)) > 200)
        assertTrue(android.graphics.Color.red(bitmap.getPixel(10, 190)) > 200)
    }
}
