package pl.hejtownik.designsystem.text

import kotlin.math.abs

fun compactCount(count: Int): String {
    val n = abs(count)
    val sign = if (count < 0) "-" else ""
    val body = when {
        n < 1_000 -> n.toString()
        n < 10_000 -> "${oneDecimal(n, 1_000)} tys."
        n < 1_000_000 -> "${n / 1_000} tys."
        n < 10_000_000 -> "${oneDecimal(n, 1_000_000)} mln"
        else -> "${n / 1_000_000} mln"
    }
    return sign + body
}

private fun oneDecimal(n: Int, unit: Int): String {
    val whole = n / unit
    val tenth = (n % unit) * 10 / unit
    return if (tenth == 0) "$whole" else "$whole,$tenth"
}

fun pillCount(count: Int, showCounters: Boolean): String? = if (showCounters && count > 0) compactCount(count) else null
