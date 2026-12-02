package pl.hejtownik.designsystem.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class HejtoPaletteContrastTest {

    private fun assertAllHold(dark: Boolean) {
        val failed = HejtoPalette.entries.flatMap {
            failuresOf(it.colorScheme(dark), it.accent(dark), "${it.stored} ${if (dark) "dark" else "light"}")
        }
        assertTrue(failed.isEmpty(), "below the minimum: " + failed.joinToString("; "))
    }

    @Test
    fun everyPaletteMeetsTheTableInTheLightScheme() = assertAllHold(dark = false)

    @Test
    fun everyPaletteMeetsTheTableInTheDarkScheme() = assertAllHold(dark = true)

    @Test
    fun theHejtoPaletteIsTheTableItself() {
        assertEquals(HejtoLightColorScheme, HejtoPalette.Hejto.colorScheme(dark = false))
        assertEquals(HejtoDarkColorScheme, HejtoPalette.Hejto.colorScheme(dark = true))
        assertEquals(HejtoLightAccent, HejtoPalette.Hejto.accent(dark = false))
        assertEquals(HejtoDarkAccent, HejtoPalette.Hejto.accent(dark = true))
    }

    @Test
    fun thePalettesAreDistinctAndLightIsNotDark() {
        val accents = HejtoPalette.entries.map { it.colorScheme(dark = false).primary }
        assertEquals(accents.size, accents.toSet().size, "every palette has its own primary")
        val coral = HejtoPalette.entries.map { it.accent(dark = false).accent }
        assertEquals(coral.size, coral.toSet().size, "every palette has its own accent")
        for (palette in HejtoPalette.entries) {
            assertNotEquals(palette.colorScheme(dark = false).surface, palette.colorScheme(dark = true).surface, palette.stored)
            assertTrue(luminance(palette.colorScheme(dark = false).surface) > luminance(palette.colorScheme(dark = true).surface), palette.stored)
        }
    }

    @Test
    fun aPresetIsMadeOfTheRecipeOnlyTheNeutralsTakeTheSeedHue() {

        val sea = HejtoPalette.Sea.colorScheme(dark = false)
        assertTrue(sea.background.blue > sea.background.red, "the sea floor leans blue")
        val hejto = HejtoPalette.Hejto.colorScheme(dark = false)
        assertTrue(hejto.background.red > hejto.background.blue, "the Hejto floor is warm")
    }

    @Test
    fun theSwatchesOfAPaletteAreItsAccentAndItsContainer() {
        for (palette in HejtoPalette.entries) {
            for (dark in listOf(false, true)) {
                val scheme = palette.colorScheme(dark)
                assertEquals(scheme.primary, palette.swatch(dark).accent)
                assertEquals(scheme.primaryContainer, palette.swatch(dark).container)
            }
        }
    }
}
