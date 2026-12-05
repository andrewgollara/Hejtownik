package pl.hejtownik.designsystem.theme

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AmoledSchemeTest {

    @Test
    fun theFloorAndTheCardArePureBlackAndTheInksAreKept() {
        for (palette in HejtoPalette.entries) {
            val dark = palette.colorScheme(dark = true)
            val amoled = dark.asAmoled()
            assertEquals(Color.Black, amoled.background, palette.stored)
            assertEquals(Color.Black, amoled.surface, palette.stored)
            assertEquals(dark.onSurface, amoled.onSurface)
            assertEquals(dark.primary, amoled.primary)
            assertNotEquals(Color.Black, amoled.surfaceContainerHighest, "the pills still read apart from the card")
        }
    }

    @Test
    fun everyPaletteStillMeetsTheContrastTableOnBlack() {
        val failed = HejtoPalette.entries.flatMap {
            failuresOf(it.colorScheme(dark = true).asAmoled(), it.accent(dark = true), "${it.stored} amoled")
        }

        val real = failed.filterNot { "card on the floor" in it }
        assertTrue(real.isEmpty(), "below the minimum: " + real.joinToString("; "))
    }
}
