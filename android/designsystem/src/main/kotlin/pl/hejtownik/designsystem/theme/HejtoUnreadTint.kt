package pl.hejtownik.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

const val UnreadTintMinContrast = 1.35

private const val UnreadShareStart = 0.08f
private const val UnreadShareStep = 0.02f
private const val UnreadShareMax = 0.5f

fun unreadRowTint(read: Color, accent: Color): Color {
    var share = UnreadShareStart
    var tint = lerp(read, accent, share)
    while (TonalColors.contrast(tint, read) < UnreadTintMinContrast && share < UnreadShareMax) {
        share += UnreadShareStep
        tint = lerp(read, accent, share)
    }
    return tint
}
