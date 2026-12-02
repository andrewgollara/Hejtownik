package pl.hejtownik.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal class Seed(
    val hue: Float,
    val secondaryHue: Float,
    val tertiaryHue: Float,

    val saturation: Float,

    val neutralSaturation: Float,
)

private fun HejtoPalette.seed(): Seed? = when (this) {
    HejtoPalette.Hejto -> null
    HejtoPalette.Amber -> Seed(hue = 36f, secondaryHue = 20f, tertiaryHue = 80f, saturation = 0.85f, neutralSaturation = 0.30f)
    HejtoPalette.Forest -> Seed(hue = 145f, secondaryHue = 100f, tertiaryHue = 190f, saturation = 0.60f, neutralSaturation = 0.20f)
    HejtoPalette.Sea -> Seed(hue = 212f, secondaryHue = 195f, tertiaryHue = 255f, saturation = 0.75f, neutralSaturation = 0.25f)
    HejtoPalette.Violet -> Seed(hue = 268f, secondaryHue = 285f, tertiaryHue = 325f, saturation = 0.60f, neutralSaturation = 0.22f)
    HejtoPalette.Graphite -> Seed(hue = 215f, secondaryHue = 215f, tertiaryHue = 215f, saturation = 0.12f, neutralSaturation = 0.06f)
}

fun HejtoPalette.colorScheme(dark: Boolean): ColorScheme {
    val seed = seed() ?: return if (dark) HejtoDarkColorScheme else HejtoLightColorScheme
    return recipeScheme(seed, dark)
}

fun HejtoPalette.accent(dark: Boolean): HejtoAccent {
    val seed = seed() ?: return if (dark) HejtoDarkAccent else HejtoLightAccent
    return recipeAccent(seed, dark)
}

class PaletteSwatch(val accent: Color, val container: Color)

fun HejtoPalette.swatch(dark: Boolean): PaletteSwatch {
    val scheme = colorScheme(dark)
    return PaletteSwatch(accent = scheme.primary, container = scheme.primaryContainer)
}

private fun recipeAccent(seed: Seed, dark: Boolean): HejtoAccent =
    if (dark) {
        HejtoAccent(accent = TonalColors.tone(seed.hue, seed.saturation, 62.0), onAccent = TonalColors.tone(seed.hue, seed.saturation, 10.0))
    } else {
        HejtoAccent(accent = TonalColors.tone(seed.hue, seed.saturation, 56.0), onAccent = TonalColors.tone(seed.hue, seed.saturation, 8.0))
    }

private fun recipeScheme(seed: Seed, dark: Boolean): ColorScheme {
    val h = seed.hue
    val s = seed.saturation
    val h2 = seed.secondaryHue
    val h3 = seed.tertiaryHue
    fun neutral(tone: Double) = TonalColors.tone(h, seed.neutralSaturation, tone)
    fun own(tone: Double, saturation: Float = s) = TonalColors.tone(h, saturation, tone)
    fun second(tone: Double, saturation: Float) = TonalColors.tone(h2, saturation, tone)
    fun third(tone: Double, saturation: Float) = TonalColors.tone(h3, saturation, tone)
    return if (dark) {
        darkColorScheme(
            primary = own(80.0),
            onPrimary = own(20.0),
            primaryContainer = own(30.0, s * 0.8f),
            onPrimaryContainer = own(90.0),
            inversePrimary = own(38.0),
            secondary = second(80.0, s * 0.5f),
            onSecondary = second(20.0, s * 0.5f),
            secondaryContainer = second(26.0, s * 0.4f),
            onSecondaryContainer = second(92.0, s * 0.5f),
            tertiary = third(80.0, s * 0.6f),
            onTertiary = third(12.0, s * 0.6f),
            tertiaryContainer = third(26.0, s * 0.5f),
            onTertiaryContainer = third(92.0, s * 0.6f),
            error = HejtoDarkColorScheme.error,
            onError = HejtoDarkColorScheme.onError,
            errorContainer = HejtoDarkColorScheme.errorContainer,
            onErrorContainer = HejtoDarkColorScheme.onErrorContainer,
            background = neutral(4.0),
            onBackground = neutral(90.0),
            surface = neutral(10.5),
            onSurface = neutral(90.0),
            surfaceVariant = neutral(24.0),
            onSurfaceVariant = neutral(75.0),
            outline = neutral(58.0),
            outlineVariant = neutral(22.0),
            inverseSurface = neutral(90.0),
            inverseOnSurface = neutral(16.0),
            surfaceDim = neutral(4.0),
            surfaceBright = neutral(24.0),
            surfaceContainerLowest = neutral(4.0),
            surfaceContainerLow = neutral(10.5),
            surfaceContainer = neutral(7.5),
            surfaceContainerHigh = neutral(15.0),
            surfaceContainerHighest = neutral(23.0),
        )
    } else {
        lightColorScheme(
            primary = own(40.0),
            onPrimary = Color.White,
            primaryContainer = own(90.0),
            onPrimaryContainer = own(10.0),
            inversePrimary = own(80.0),
            secondary = second(30.0, s * 0.5f),
            onSecondary = Color.White,
            secondaryContainer = second(90.0, s * 0.5f),
            onSecondaryContainer = second(10.0, s * 0.6f),
            tertiary = third(30.0, s * 0.6f),
            onTertiary = Color.White,
            tertiaryContainer = third(90.0, s * 0.6f),
            onTertiaryContainer = third(10.0, s * 0.7f),
            error = HejtoLightColorScheme.error,
            onError = HejtoLightColorScheme.onError,
            errorContainer = HejtoLightColorScheme.errorContainer,
            onErrorContainer = HejtoLightColorScheme.onErrorContainer,
            background = neutral(93.0),
            onBackground = neutral(10.0),
            surface = Color.White,
            onSurface = neutral(10.0),
            surfaceVariant = neutral(89.0),
            onSurfaceVariant = neutral(35.0),
            outline = neutral(50.0),
            outlineVariant = neutral(80.0),
            inverseSurface = neutral(18.0),
            inverseOnSurface = neutral(94.0),
            surfaceDim = neutral(87.0),
            surfaceBright = Color.White,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color.White,
            surfaceContainer = neutral(96.0),
            surfaceContainerHigh = neutral(93.0),
            surfaceContainerHighest = neutral(86.0),
        )
    }
}
