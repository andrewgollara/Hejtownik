package pl.hejtownik.designsystem.theme

import androidx.compose.material3.ColorScheme
import kotlin.test.Test
import kotlin.test.assertTrue

class SkeletonBandTest {

    private fun check(scheme: ColorScheme, what: String) {
        val fill = TonalColors.contrast(scheme.skeletonFill(), scheme.surface)
        val band = TonalColors.contrast(scheme.skeletonBand(), scheme.surface)
        assertTrue(band >= 1.3, "$what: the lightest point of the shimmer is $band:1 from the card")
        assertTrue(fill >= band, "$what: the band ($band) is never further from the card than the fill ($fill)")
    }

    @Test
    fun theHejtoSchemesKeepTheirShimmerVisible() {
        check(HejtoLightColorScheme, "Hejto light")
        check(HejtoDarkColorScheme, "Hejto dark")
    }

    @Test
    fun theWallpaperSchemesKeepTheirShimmerVisible() {
        for ((hue, sat) in DynamicSchemes.Seeds) {
            check(DynamicSchemes.light(hue, sat), "wallpaper light $hue")
            check(DynamicSchemes.dark(hue, sat), "wallpaper dark $hue")
        }
    }
}
