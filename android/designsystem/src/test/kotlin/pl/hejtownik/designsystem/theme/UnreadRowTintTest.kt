package pl.hejtownik.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertTrue

class UnreadRowTintTest {

    private fun check(scheme: ColorScheme, accent: HejtoAccent, what: String) {
        val read = scheme.background
        val tint = unreadRowTint(read, accent.accent)
        val rowVsRow = TonalColors.contrast(tint, read)
        assertTrue(rowVsRow >= 1.3, "$what: the unread row is only $rowVsRow:1 from a read row")
        assertTrue(rowVsRow >= UnreadTintMinContrast, "$what: $rowVsRow:1 is below the design floor $UnreadTintMinContrast")
        val title = TonalColors.contrast(scheme.onSurface, tint)
        val meta = TonalColors.contrast(scheme.onSurfaceVariant, tint)
        val dot = TonalColors.contrast(scheme.primary, tint)
        assertTrue(title >= 4.5, "$what: the title on an unread row is $title:1")
        assertTrue(meta >= 4.5, "$what: the excerpt and age on an unread row are $meta:1")
        assertTrue(dot >= 3.0, "$what: the unread dot is $dot:1 on the tint")
    }

    @Test
    fun theHejtoPaletteKeepsTheUnreadRowApartAndReadable() {
        check(HejtoLightColorScheme, HejtoLightAccent, "Hejto light")
        check(HejtoDarkColorScheme, HejtoDarkAccent, "Hejto dark")
    }

    @Test
    fun theWallpaperSchemesToo() {
        for ((hue, sat) in DynamicSchemes.Seeds) {
            val light = DynamicSchemes.light(hue, sat)
            val dark = DynamicSchemes.dark(hue, sat)
            check(light, dynamicAccent(light), "wallpaper light $hue")
            check(dark, dynamicAccent(dark), "wallpaper dark $hue")
        }
    }

    @Test
    fun theTintDiffersFromTheRowAndIsPalerThanTheAccent() {
        val read = Color(0xFFEFE9E5)
        val accent = Color(0xFFE04418)
        val tint = unreadRowTint(read, accent)
        assertTrue(tint != read, "a tint that is the read colour is no tint")

        val back = TonalColors.contrast(tint, read)
        assertTrue(back < TonalColors.contrast(accent, read), "the tint is paler than the accent itself")
    }

    @Test
    fun aRowThatAlreadyContrastsWithItsAccentStillGetsATintNotThePlainAccent() {
        val read = Color(0xFF000000)
        val accent = Color(0xFFFFFFFF)
        val tint = unreadRowTint(read, accent)
        assertTrue(TonalColors.contrast(tint, read) >= UnreadTintMinContrast)
        assertTrue(tint != accent)
    }
}
