package pl.hejtownik.android.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RankColorTest {

    private val black = 0x000000
    private val white = 0xFFFFFF

    @Test
    fun contrastRatioMatchesTheWcagDefinition() {
        assertEquals(21.0, contrastRatio(black, white), 0.001)
        assertEquals(1.0, contrastRatio(0x777777, 0x777777), 0.001)
        assertEquals(contrastRatio(0x123456, white), contrastRatio(white, 0x123456), 0.0001, "the order does not matter")

        assertEquals(4.54, contrastRatio(0x767676, white), 0.01)
    }

    @Test
    fun darkColoursGetWhiteTextAndLightOnesBlack() {
        assertEquals(white, onColorFor(0x000000))
        assertEquals(white, onColorFor(0x1A237E))
        assertEquals(black, onColorFor(0xFFFFFF))
        assertEquals(black, onColorFor(0x9FEE03))
        assertEquals(black, onColorFor(0xB266FF), "the purple of 'Lider' reads better with black than with white")
    }

    @Test
    fun theTextOnAnyRankColourPassesAA() {

        val colours = listOf(
            0xB266FF, 0x9FEE03, 0xFF9034, 0x3399FF, 0xE53935, 0x808080, 0x777777, 0x767676, 0x757575, 0xFF0000, 0x00FF00,
            0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0x595959, 0x949494,
        )
        for (colour in colours) {
            val ratio = contrastRatio(onColorFor(colour), colour)
            assertTrue(ratio >= 4.5, "#${colour.toString(16)}: $ratio")
        }
    }

    @Test
    fun everyColourOfASweepOfTheCubePassesAA() {
        for (r in 0..255 step 17) for (g in 0..255 step 17) for (b in 0..255 step 17) {
            val colour = (r shl 16) or (g shl 8) or b
            assertTrue(contrastRatio(onColorFor(colour), colour) >= 4.5, "#${colour.toString(16).padStart(6, '0')}")
        }
    }

    @Test
    fun aHexStringIsParsedOnlyWhenItIsSixDigits() {
        assertEquals(0xB266FF, parseRgbHex("#B266FF"))
        assertEquals(0xb266ff, parseRgbHex("#b266ff"))
        for (bad in listOf(null, "", "#12345", "#1234567", "B266FF", "#GGGGGG", "red", " #B266FF")) assertEquals(null, parseRgbHex(bad), "[$bad]")
    }
}
