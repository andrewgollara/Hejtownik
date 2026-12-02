package pl.hejtownik.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class HejtoElevation(val shadow: Dp, val hairline: Dp, val scrim: Float) {
    Floor(shadow = 0.dp, hairline = 0.dp, scrim = 0f),
    Card(shadow = 0.dp, hairline = 1.dp, scrim = 0f),
    Sticky(shadow = 0.dp, hairline = 0.dp, scrim = 0f),
    Floating(shadow = 3.dp, hairline = 0.dp, scrim = 0f),
    Sheet(shadow = 0.dp, hairline = 0.dp, scrim = 0.32f),
    ;

    fun container(scheme: ColorScheme): Color = when (this) {
        Floor -> scheme.background
        Card -> scheme.surface
        Sticky -> scheme.surfaceContainer
        Floating -> scheme.surfaceContainerHigh
        Sheet -> scheme.surfaceContainer
    }

    @Composable
    fun container(): Color = container(MaterialTheme.colorScheme)
}

@Composable
fun Modifier.hejtoLayer(level: HejtoElevation, shape: Shape): Modifier {
    val outline = MaterialTheme.colorScheme.outlineVariant
    var m = this
    if (level.shadow > 0.dp) m = m.shadow(level.shadow, shape, clip = false, spotColor = Color.Transparent)
    m = m.background(level.container(), shape)

    if (level.hairline > 0.dp) m = m.border(level.hairline, outline, shape)
    return m
}
