package pl.hejtownik.android.profile

import kotlin.math.pow

private val SixHexDigits = Regex("^#[0-9a-fA-F]{6}$")

internal fun parseRgbHex(hex: String?): Int? =
    hex?.takeIf { SixHexDigits.matches(it) }?.substring(1)?.toInt(16)

private fun luminance(rgb: Int): Double {
    fun channel(shift: Int): Double {
        val c = ((rgb shr shift) and 0xFF) / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

internal fun contrastRatio(a: Int, b: Int): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

internal fun onColorFor(background: Int): Int {
    val black = 0x000000
    val white = 0xFFFFFF
    return if (contrastRatio(black, background) >= contrastRatio(white, background)) black else white
}
