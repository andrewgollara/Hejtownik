package pl.hejtownik.designsystem.component

import androidx.compose.material3.ColorScheme
import pl.hejtownik.designsystem.theme.ContrastPair
import pl.hejtownik.designsystem.theme.DynamicSchemes
import pl.hejtownik.designsystem.theme.HejtoAccent
import pl.hejtownik.designsystem.theme.HejtoPalette
import pl.hejtownik.designsystem.theme.ShapeMin
import pl.hejtownik.designsystem.theme.TextMin
import pl.hejtownik.designsystem.theme.accent
import pl.hejtownik.designsystem.theme.asAmoled
import pl.hejtownik.designsystem.theme.colorScheme
import pl.hejtownik.designsystem.theme.contrast
import pl.hejtownik.designsystem.theme.dynamicAccent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DataVizContrastTest {

    private fun surfaces(s: ColorScheme) = listOf(
        "background" to s.background,
        "surface" to s.surface,
        "surfaceContainerLowest" to s.surfaceContainerLowest,
        "surfaceContainerLow" to s.surfaceContainerLow,
        "surfaceContainer" to s.surfaceContainer,
    )

    private fun usedTones(): Set<HejtoTone> =
        HejtoTone.entries.toSet() +
            HejtoAgeStep.entries.map { it.tone() } +
            HejtoSeverity.entries.map { it.tone() } +
            HejtoFreshnessState.entries.map { it.tone() }

    private fun pairs(s: ColorScheme, accent: HejtoAccent): List<ContrastPair> {
        val out = mutableListOf<ContrastPair>()
        for (tone in usedTones()) {
            val c = toneColors(tone, s)
            out += ContrastPair("$tone: chip text on its container", c.onContainer, c.container, TextMin)
            for ((name, surface) in surfaces(s)) {
                out += ContrastPair("$tone: line and marks on $name", c.graphic, surface, ShapeMin)
            }
        }
        out += ContrastPair("new-items pill: onAccent on accent", accent.onAccent, accent.accent, TextMin)
        for ((name, surface) in surfaces(s)) {
            out += ContrastPair("new-items pill edge: accent on $name", accent.accent, surface, ShapeMin)
            out += ContrastPair("tile label and note: onSurfaceVariant on $name", s.onSurfaceVariant, surface, TextMin)
            out += ContrastPair("tile value: onSurface on $name", s.onSurface, surface, TextMin)
            out += ContrastPair("empty and stale sparkline: outline on $name", s.outline, surface, ShapeMin)
        }
        return out
    }

    private fun failures(s: ColorScheme, accent: HejtoAccent, name: String): List<String> =
        pairs(s, accent).mapNotNull { p ->
            val ratio = contrast(p.a, p.b)
            if (ratio >= p.min) null else "$name ${p.label} = ${"%.2f".format(ratio)}:1 (needs ${p.min})"
        }

    private fun assertHolds(failed: List<String>) = assertTrue(failed.isEmpty(), "below the minimum: " + failed.joinToString("; "))

    @Test
    fun everyPaletteHoldsEveryPairInLightAndDark() = assertHolds(
        HejtoPalette.entries.flatMap { p ->
            listOf(false, true).flatMap { dark -> failures(p.colorScheme(dark), p.accent(dark), "${p.stored} ${if (dark) "dark" else "light"}") }
        },
    )

    @Test
    fun everyPaletteHoldsEveryPairOnAmoled() = assertHolds(
        HejtoPalette.entries.flatMap { p -> failures(p.colorScheme(dark = true).asAmoled(), p.accent(dark = true), "${p.stored} amoled") },
    )

    @Test
    fun wallpaperSchemesHoldEveryPair() {
        val failed = mutableListOf<String>()
        for ((hue, sat) in DynamicSchemes.Seeds) {
            for (dark in listOf(false, true)) {
                val scheme = if (dark) DynamicSchemes.dark(hue, sat) else DynamicSchemes.light(hue, sat)
                failed += failures(scheme, dynamicAccent(scheme), "wallpaper hue $hue ${if (dark) "dark" else "light"}")
            }
        }
        assertHolds(failed)
    }

    @Test
    fun theCheckSeesAFailingPair() {
        val light = HejtoPalette.Hejto.colorScheme(dark = false)
        val bad = light.copy(onSecondaryContainer = light.secondaryContainer)
        assertTrue(failures(bad, HejtoPalette.Hejto.accent(false), "bad").isNotEmpty())
        assertEquals(emptyList(), failures(light, HejtoPalette.Hejto.accent(false), "good"))
    }
}
