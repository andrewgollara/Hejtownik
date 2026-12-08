@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

enum class ThrobberStyle(val stored: String) {

    Standard("standard"),

    Sheep("sheep"),

    Astronaut("astronaut"),
    ;

    companion object {

        fun fromStored(value: String?, legacySheep: Boolean?): ThrobberStyle =
            entries.firstOrNull { it.stored == value } ?: if (value == null && legacySheep == false) Standard else Sheep
    }
}

val LocalThrobberStyle = compositionLocalOf { ThrobberStyle.Standard }

object ThrobberMetrics {
    const val Scale: Float = 1.5f

    fun artSide(slot: Dp): Dp = slot * Scale
}

@Composable
fun HejtoThrobber(
    modifier: Modifier = Modifier,
    slot: Dp = SheepMetrics.indicator,
    color: Color = MaterialTheme.colorScheme.primary,
    overflow: Boolean = false,
    animated: Boolean = true,
) {
    val style = LocalThrobberStyle.current
    if (style == ThrobberStyle.Standard) {
        LoadingIndicator(modifier = modifier.size(slot), color = color)
        return
    }
    val side = ThrobberMetrics.artSide(slot)
    Box(modifier = modifier.size(if (overflow) slot else side), contentAlignment = Alignment.Center) {
        val art = Modifier.requiredSize(side)
        when (style) {
            ThrobberStyle.Sheep -> HejtoSheep(art, size = side, animated = animated)
            else -> HejtoAstronautThrobber(art, size = side, animated = animated)
        }
    }
}
