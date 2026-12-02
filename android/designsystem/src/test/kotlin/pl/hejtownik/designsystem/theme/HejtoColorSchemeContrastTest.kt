package pl.hejtownik.designsystem.theme

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HejtoColorSchemeContrastTest {

    private fun assertHolds(failed: List<String>) = assertTrue(failed.isEmpty(), "below the minimum: " + failed.joinToString("; "))

    @Test
    fun lightSchemeMeetsEveryPairOfTheTable() =
        assertHolds(failuresOf(HejtoLightColorScheme, HejtoLightAccent, "light"))

    @Test
    fun darkSchemeMeetsEveryPairOfTheTable() =
        assertHolds(failuresOf(HejtoDarkColorScheme, HejtoDarkAccent, "dark"))

    @Test
    fun theHexValuesOfTheTableAreTheOnesInTheScheme() {
        fun c(hex: Long) = Color(0xFF000000 or hex)
        val l = HejtoLightColorScheme
        assertEquals(c(0xEFE9E5), l.background)
        assertEquals(c(0xFFFFFF), l.surface)
        assertEquals(c(0xFFFFFF), l.surfaceContainerLowest)
        assertEquals(c(0xF6F2EF), l.surfaceContainer)
        assertEquals(c(0xDDD3CE), l.surfaceContainerHighest)
        assertEquals(c(0x1F1B19), l.onSurface)
        assertEquals(c(0x5A4F4B), l.onSurfaceVariant)
        assertEquals(c(0xB8381A), l.primary)
        assertEquals(c(0xFFFFFF), l.onPrimary)
        assertEquals(c(0xE04418), HejtoLightAccent.accent)
        assertEquals(c(0x1F0600), HejtoLightAccent.onAccent)
        assertEquals(c(0xF3DDD5), l.secondaryContainer)
        assertEquals(c(0x5E5000), l.tertiary)
        assertEquals(c(0x807069), l.outline)
        assertEquals(c(0xD9CFCA), l.outlineVariant)
        assertEquals(c(0xBA1A1A), l.error)
        val d = HejtoDarkColorScheme
        assertEquals(c(0x100D0C), d.background)
        assertEquals(c(0x1E1A18), d.surface)
        assertEquals(c(0x171312), d.surfaceContainer)
        assertEquals(c(0x3D3532), d.surfaceContainerHighest)
        assertEquals(c(0xECE0DB), d.onSurface)
        assertEquals(c(0xBFB1AB), d.onSurfaceVariant)
        assertEquals(c(0xFF9A7C), d.primary)
        assertEquals(c(0x4A1200), d.onPrimary)
        assertEquals(c(0xFF6A45), HejtoDarkAccent.accent)
        assertEquals(c(0x2B0A02), HejtoDarkAccent.onAccent)
        assertEquals(c(0x4A3A34), d.secondaryContainer)
        assertEquals(c(0x8F817B), d.outline)
        assertEquals(c(0x3A3331), d.outlineVariant)
        assertEquals(c(0xFFB4AB), d.error)
    }

    @Test
    fun theNumbersTheTablePrintsAreTheMeasuredOnes() {
        fun near(expected: Double, actual: Double, what: String) = assertTrue(Math.abs(expected - actual) < 0.006, "$what is ${"%.3f".format(actual)}, the table says $expected")
        val l = HejtoLightColorScheme
        near(1.20, contrast(l.surface, l.background), "light card on floor")
        near(3.48, contrast(HejtoLightAccent.accent, l.background), "light accent on the floor")
        near(4.19, contrast(HejtoLightAccent.accent, l.surface), "light accent on the card")
        near(3.77, contrast(HejtoLightAccent.accent, l.surfaceContainer), "light accent on the drawer")
        near(4.62, contrast(HejtoLightAccent.onAccent, HejtoLightAccent.accent), "light onAccent on accent")
        near(1.47, contrast(l.surfaceContainerHighest, l.surface), "light skeleton on the card")
        near(3.93, contrast(l.outline, l.background), "light outline on the floor")
        near(14.20, contrast(l.onSurface, l.background), "light text on the floor")
        val d = HejtoDarkColorScheme
        near(1.12, contrast(d.surface, d.background), "dark card on floor")
        near(6.45, contrast(HejtoDarkAccent.onAccent, HejtoDarkAccent.accent), "dark onAccent on accent")
        near(1.44, contrast(d.surfaceContainerHighest, d.surface), "dark skeleton on the card")
        near(5.16, contrast(d.outline, d.background), "dark outline on the floor")
        near(1.71, contrast(d.secondaryContainer, d.surfaceContainer), "dark selected row on the drawer")
        near(1.17, contrast(l.secondaryContainer, l.surfaceContainer), "light selected row on the drawer")
    }

    @Test
    fun aSelectedDrawerRowNeverReliesOnItsTintAlone() {

        assertTrue(contrast(HejtoLightColorScheme.secondaryContainer, HejtoLightColorScheme.surfaceContainer) < 3.0)
        assertTrue(contrast(HejtoLightAccent.accent, HejtoLightColorScheme.surfaceContainer) >= 3.0)
        assertTrue(contrast(HejtoDarkAccent.accent, HejtoDarkColorScheme.surfaceContainer) >= 3.0)
    }

    @Test
    fun seedIsTheHejtoCoral() {
        assertTrue(HejtoSeed.red > HejtoSeed.green && HejtoSeed.green > HejtoSeed.blue, "seed must be a warm coral-orange")
    }

    @Test
    fun wallpaperSchemesMeetTheSamePairsInLightAndDarkWithTheTertiaryAsTheAccent() {
        val failed = mutableListOf<String>()
        for ((hue, sat) in DynamicSchemes.Seeds) {
            for (dark in listOf(false, true)) {
                val scheme = if (dark) DynamicSchemes.dark(hue, sat) else DynamicSchemes.light(hue, sat)
                val accent = dynamicAccent(scheme)

                assertEquals(scheme.tertiary, accent.accent)
                assertEquals(scheme.onTertiary, accent.onAccent)

                failed += failuresOf(scheme, accent, "wallpaper hue $hue ${if (dark) "dark" else "light"}", skeleton = scheme.skeletonFill(), wallpaper = true)
            }
        }
        assertHolds(failed)
    }

    @Test
    fun theSkeletonFillOfAWallpaperSchemeIsKeptWhenItIsFarEnoughAndMovedWhenItIsNot() {

        val light = DynamicSchemes.light(240f, 0.8f)
        assertTrue(contrast(light.surfaceContainerHighest, light.surface) < SkeletonMin, "the premise: the raw fill is too close")
        assertTrue(contrast(light.skeletonFill(), light.surface) >= SkeletonMin)

        assertEquals(HejtoLightColorScheme.surfaceContainerHighest, HejtoLightColorScheme.skeletonFill())
        assertEquals(HejtoDarkColorScheme.surfaceContainerHighest, HejtoDarkColorScheme.skeletonFill())
    }

    @Test
    fun theWallpaperBranchOfTheGuardFlagsAFillThatVanishesAndACardWithoutItsHairline() {

        val light = DynamicSchemes.light(240f, 0.8f)
        val accent = dynamicAccent(light)

        val rawFill = failuresOf(light, accent, "raw", skeleton = light.surfaceContainerHighest, wallpaper = true)
        assertTrue(rawFill.any { "skeleton" in it }, "$rawFill")
        assertTrue(failuresOf(light, accent, "own", skeleton = light.skeletonFill(), wallpaper = true).isEmpty())

        val noEdge = failuresOf(light.copy(outlineVariant = light.surface), accent, "noEdge", skeleton = light.skeletonFill(), wallpaper = true)
        assertTrue(noEdge.any { "hairline" in it }, "$noEdge")

        assertTrue(failuresOf(HejtoLightColorScheme, HejtoLightAccent, "hejto").none { "hairline" in it })
    }

    @Test
    fun theGuardFlagsASchemeThatBreaksAPairOfTheTable() {
        val bad = HejtoLightColorScheme.copy(onSurface = Color(0xFFCCCCCC), outline = Color(0xFFF5F5F5), surfaceContainerHighest = HejtoLightColorScheme.surface)
        val flagged = failuresOf(bad, HejtoLightAccent.copy(accent = Color(0xFFFFD0C0)), "bad")
        assertTrue(flagged.any { "onSurface/surface " in it }, "$flagged")
        assertTrue(flagged.any { "outline/surface " in it }, "$flagged")
        assertTrue(flagged.any { "accent/surface " in it }, "a pale accent on the card: $flagged")
        assertTrue(flagged.any { "skeleton" in it }, "a skeleton that vanishes on the card: $flagged")
    }
}
