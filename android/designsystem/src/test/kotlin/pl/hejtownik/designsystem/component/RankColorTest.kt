package pl.hejtownik.designsystem.component

import androidx.compose.ui.graphics.Color
import pl.hejtownik.designsystem.theme.HejtoDarkColorScheme
import pl.hejtownik.designsystem.theme.HejtoLightColorScheme
import pl.hejtownik.designsystem.theme.TonalColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RankColorTest {

    private val lightCard = HejtoLightColorScheme.surface
    private val darkCard = HejtoDarkColorScheme.surface

    private fun solid(rgb: Int) = Color(0xFF000000.toInt() or rgb)

    @Test
    fun aColourThatAlreadyReadsIsKeptExactly() {
        val green = 0x2E7D32
        assertEquals(solid(green), rankColorOn(green, lightCard, RankTextMinContrast))
        val peach = 0xFFB59E
        assertEquals(solid(peach), rankColorOn(peach, darkCard, RankTextMinContrast))
    }

    @Test
    fun aPaleColourOnTheLightCardIsDarkenedUntilItHolds() {
        val yellow = 0xFFEB3B
        val ring = rankColorOn(yellow, lightCard, RankRingMinContrast)
        val text = rankColorOn(yellow, lightCard, RankTextMinContrast)
        assertTrue(TonalColors.contrast(ring, lightCard) >= RankRingMinContrast, "ring ${TonalColors.contrast(ring, lightCard)}")
        assertTrue(TonalColors.contrast(text, lightCard) >= RankTextMinContrast, "text ${TonalColors.contrast(text, lightCard)}")

        assertTrue(TonalColors.contrast(text, lightCard) >= TonalColors.contrast(ring, lightCard))
        assertTrue(text.red > text.blue && text.green > text.blue, "$text")
    }

    @Test
    fun aDarkColourOnTheDarkCardIsLightenedUntilItHolds() {
        val navy = 0x0D1B4C
        val text = rankColorOn(navy, darkCard, RankTextMinContrast)
        assertTrue(TonalColors.contrast(text, darkCard) >= RankTextMinContrast, "text ${TonalColors.contrast(text, darkCard)}")
        assertTrue(text.blue > text.red, "$text")
    }

    @Test
    fun anyColourHoldsOnBothCardsAtBothLevels() {
        val steps = listOf(0x00, 0x40, 0x80, 0xC0, 0xFF)
        for (r in steps) for (g in steps) for (b in steps) {
            val rgb = (r shl 16) or (g shl 8) or b
            for (card in listOf(lightCard, darkCard)) for (min in listOf(RankRingMinContrast, RankTextMinContrast)) {
                val shown = rankColorOn(rgb, card, min)
                assertTrue(TonalColors.contrast(shown, card) >= min, "#%06x on $card needs $min, got ${TonalColors.contrast(shown, card)}".format(rgb))
            }
        }
    }

    @Test
    fun theMinimaAreTheOnesOfTheDirection() {
        assertEquals(3.0, RankRingMinContrast)
        assertEquals(4.5, RankTextMinContrast)
    }
}
