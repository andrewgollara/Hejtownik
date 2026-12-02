package pl.hejtownik.designsystem.theme

import androidx.compose.ui.graphics.Color

internal object TonalColors {

    private fun linear(c: Float): Double = if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)

    fun luminance(color: Color): Double = 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)

    fun luminanceOfTone(tone: Double): Double = if (tone > 8.0) Math.pow((tone + 16.0) / 116.0, 3.0) else tone / 903.3

    fun contrast(a: Color, b: Color): Double {
        val l1 = luminance(a)
        val l2 = luminance(b)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    fun tone(hue: Float, saturation: Float, tone: Double): Color {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val target = luminanceOfTone(tone.coerceIn(0.0, 100.0))
        var low = 0f
        var high = 1f
        repeat(40) {
            val mid = (low + high) / 2f
            if (luminance(Color.hsl(h, s, mid)) < target) low = mid else high = mid
        }
        return Color.hsl(h, s, (low + high) / 2f)
    }
}
