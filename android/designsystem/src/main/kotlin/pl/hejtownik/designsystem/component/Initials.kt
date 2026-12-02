package pl.hejtownik.designsystem.component

import kotlin.math.min

private const val InitialsMaxCircleFraction = 0.45f

private val NamePartSeparators = Regex("[\\s_.\\-]+")

fun initialsOf(name: String): String {
    val parts = name.trim().split(NamePartSeparators).filter { it.isNotEmpty() }
    return when (parts.size) {
        0 -> "?"
        1 -> parts[0].take(2).uppercase()
        else -> (parts[0].take(1) + parts[1].take(1)).uppercase()
    }
}

fun initialsFontSizeSp(styleSp: Float, circleDp: Float, fontScale: Float): Float {
    val scale = if (fontScale > 0f) fontScale else 1f
    return min(styleSp, circleDp * InitialsMaxCircleFraction / scale)
}
