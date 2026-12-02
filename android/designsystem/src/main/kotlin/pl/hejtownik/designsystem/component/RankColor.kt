package pl.hejtownik.designsystem.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import pl.hejtownik.designsystem.theme.TonalColors

const val RankRingMinContrast = 3.0

const val RankTextMinContrast = 4.5

private const val RankColorSteps = 40

fun rankColorOn(rgb: Int, background: Color, minContrast: Double): Color {
    val base = Color(0xFF000000.toInt() or (rgb and 0xFFFFFF))
    if (TonalColors.contrast(base, background) >= minContrast) return base
    val target = if (TonalColors.contrast(Color.Black, background) >= TonalColors.contrast(Color.White, background)) Color.Black else Color.White
    for (step in 1..RankColorSteps) {
        val moved = lerp(base, target, step / RankColorSteps.toFloat())
        if (TonalColors.contrast(moved, background) >= minContrast) return moved
    }
    return target
}
