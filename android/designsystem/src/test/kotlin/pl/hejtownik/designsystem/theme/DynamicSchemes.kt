package pl.hejtownik.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal object DynamicSchemes {

    val Seeds: List<kotlin.Pair<Float, Float>> = listOf(
        0f to 0.85f, 38f to 0.95f, 95f to 0.7f, 150f to 0.55f, 200f to 0.9f, 240f to 0.8f, 285f to 0.65f, 330f to 0.85f, 215f to 0.08f,
    )

    private fun t(h: Float, s: Float, tone: Double): Color = TonalColors.tone(h, s, tone)

    fun light(hue: Float, sat: Float): ColorScheme {
        val n = sat * 0.2f
        val s2 = sat * 0.4f
        val s3 = sat * 0.6f
        return lightColorScheme(
            primary = t(hue, sat, 40.0), onPrimary = t(hue, sat, 100.0), primaryContainer = t(hue, sat, 90.0), onPrimaryContainer = t(hue, sat, 10.0),
            inversePrimary = t(hue, sat, 80.0),
            secondary = t(hue + 20, s2, 40.0), onSecondary = t(hue + 20, s2, 100.0), secondaryContainer = t(hue + 20, s2, 90.0), onSecondaryContainer = t(hue + 20, s2, 10.0),
            tertiary = t(hue + 60, s3, 40.0), onTertiary = t(hue + 60, s3, 100.0), tertiaryContainer = t(hue + 60, s3, 90.0), onTertiaryContainer = t(hue + 60, s3, 10.0),
            background = t(hue, n, 98.0), onBackground = t(hue, n, 10.0), surface = t(hue, n, 98.0), onSurface = t(hue, n, 10.0),
            surfaceVariant = t(hue, n * 2, 90.0), onSurfaceVariant = t(hue, n * 2, 30.0),
            outline = t(hue, n * 2, 50.0), outlineVariant = t(hue, n * 2, 80.0),
            inverseSurface = t(hue, n, 20.0), inverseOnSurface = t(hue, n, 95.0),
            surfaceDim = t(hue, n, 87.0), surfaceBright = t(hue, n, 98.0),
            surfaceContainerLowest = t(hue, n, 100.0), surfaceContainerLow = t(hue, n, 96.0), surfaceContainer = t(hue, n, 94.0),
            surfaceContainerHigh = t(hue, n, 92.0), surfaceContainerHighest = t(hue, n, 90.0),
        )
    }

    fun dark(hue: Float, sat: Float): ColorScheme {
        val n = sat * 0.2f
        val s2 = sat * 0.4f
        val s3 = sat * 0.6f
        return darkColorScheme(
            primary = t(hue, sat, 80.0), onPrimary = t(hue, sat, 20.0), primaryContainer = t(hue, sat, 30.0), onPrimaryContainer = t(hue, sat, 90.0),
            inversePrimary = t(hue, sat, 40.0),
            secondary = t(hue + 20, s2, 80.0), onSecondary = t(hue + 20, s2, 20.0), secondaryContainer = t(hue + 20, s2, 30.0), onSecondaryContainer = t(hue + 20, s2, 90.0),
            tertiary = t(hue + 60, s3, 80.0), onTertiary = t(hue + 60, s3, 20.0), tertiaryContainer = t(hue + 60, s3, 30.0), onTertiaryContainer = t(hue + 60, s3, 90.0),
            background = t(hue, n, 6.0), onBackground = t(hue, n, 90.0), surface = t(hue, n, 6.0), onSurface = t(hue, n, 90.0),
            surfaceVariant = t(hue, n * 2, 30.0), onSurfaceVariant = t(hue, n * 2, 80.0),
            outline = t(hue, n * 2, 60.0), outlineVariant = t(hue, n * 2, 30.0),
            inverseSurface = t(hue, n, 90.0), inverseOnSurface = t(hue, n, 20.0),
            surfaceDim = t(hue, n, 6.0), surfaceBright = t(hue, n, 24.0),
            surfaceContainerLowest = t(hue, n, 4.0), surfaceContainerLow = t(hue, n, 10.0), surfaceContainer = t(hue, n, 12.0),
            surfaceContainerHigh = t(hue, n, 17.0), surfaceContainerHighest = t(hue, n, 22.0),
        )
    }
}
