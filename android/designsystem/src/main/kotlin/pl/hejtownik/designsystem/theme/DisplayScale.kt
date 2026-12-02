package pl.hejtownik.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class DisplayScale(val fontScale: Float? = null, val interfaceScale: Float = 1f) {

    fun apply(base: Density): Density {
        val ui = interfaceScale.coerceIn(MinInterfaceScale, MaxInterfaceScale)
        val font = (fontScale ?: base.fontScale).coerceIn(MinFontScale, MaxFontScale)

        return Density(density = base.density * ui, fontScale = font / ui)
    }

    fun minTouchTarget(): Dp = (MinTargetDp / interfaceScale.coerceIn(MinInterfaceScale, MaxInterfaceScale)).dp

    companion object {
        val Default = DisplayScale()

        const val MinFontScale = 0.7f
        const val MaxFontScale = 2.0f
        const val MinInterfaceScale = 0.5f
        const val MaxInterfaceScale = 2.0f

        const val MinTargetDp = 48f
    }
}

val LocalDisplayScale = staticCompositionLocalOf { DisplayScale.Default }

val MinTouchTarget: Dp
    @Composable
    @ReadOnlyComposable
    get() = LocalDisplayScale.current.minTouchTarget()
