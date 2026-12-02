package pl.hejtownik.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class HejtoAccent(val accent: Color, val onAccent: Color)

val HejtoLightAccent = HejtoAccent(accent = Color(0xFFE04418), onAccent = Color(0xFF1F0600))

val HejtoDarkAccent = HejtoAccent(accent = Color(0xFFFF6A45), onAccent = Color(0xFF2B0A02))

fun dynamicAccent(scheme: ColorScheme): HejtoAccent = HejtoAccent(accent = scheme.tertiary, onAccent = scheme.onTertiary)

val LocalHejtoAccent = staticCompositionLocalOf { HejtoLightAccent }

object HejtoTheme {

    val look: HejtoLook
        @Composable
        @ReadOnlyComposable
        get() = LocalHejtoLook.current

    val accent: HejtoAccent
        @Composable
        @ReadOnlyComposable
        get() = LocalHejtoAccent.current
}

private const val SkeletonMinContrast = 1.35

fun ColorScheme.skeletonFill(): Color {
    val card = surface
    var fill = surfaceContainerHighest
    var step = 0
    while (TonalColors.contrast(fill, card) < SkeletonMinContrast && step < 40) {
        step++
        fill = androidx.compose.ui.graphics.lerp(surfaceContainerHighest, onSurface, step * 0.02f)
    }
    return fill
}

private const val SkeletonBandShare = 0.1f

fun ColorScheme.skeletonBand(): Color = androidx.compose.ui.graphics.lerp(skeletonFill(), surface, SkeletonBandShare)
