@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.hejtownik.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import pl.hejtownik.designsystem.component.LocalThrobberStyle
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.motion.rememberReducedMotion

enum class ThemeMode { System, Light, Dark }

val DynamicColorSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun HejtownikTheme(
    themeMode: ThemeMode = ThemeMode.System,
    amoled: Boolean = false,
    dynamicColor: Boolean = false,
    displayScale: DisplayScale = DisplayScale.Default,
    look: HejtoLook = HejtoLook.Default,
    throbber: ThrobberStyle = ThrobberStyle.Standard,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val context = LocalContext.current
    val wallpaper = dynamicColor && DynamicColorSupported

    val pureBlack = amoled && dark
    val paletteScheme = remember(look.palette, dark, pureBlack) { look.palette.colorScheme(dark).let { if (pureBlack) it.asAmoled() else it } }
    val paletteAccent = remember(look.palette, dark) { look.palette.accent(dark) }
    val colorScheme: ColorScheme = when {
        wallpaper -> if (dark) dynamicDarkColorScheme(context).let { if (pureBlack) it.asAmoled() else it } else dynamicLightColorScheme(context)
        else -> paletteScheme
    }

    val accent = if (wallpaper) dynamicAccent(colorScheme) else paletteAccent

    val phoneDensity = LocalDensity.current
    val density = remember(phoneDensity, displayScale) { displayScale.apply(phoneDensity) }
    CompositionLocalProvider(
        LocalReducedMotion provides rememberReducedMotion(),
        LocalDensity provides density,
        LocalDisplayScale provides displayScale,
        LocalHejtoLook provides look,
        LocalThrobberStyle provides throbber,
        LocalHejtoAccent provides accent,

        LocalMinimumInteractiveComponentSize provides displayScale.minTouchTarget(),
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = hejtoShapes(look.corners),
            typography = HejtoTypography,
            content = content,
        )
    }
}
