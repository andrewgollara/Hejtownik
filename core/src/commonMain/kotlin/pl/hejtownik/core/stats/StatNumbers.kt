package pl.hejtownik.core.stats

internal class NumberToken(val value: Double, val start: Int, val end: Int)

internal object StatNumbers {
    const val MAX_TERMS = 100
    private const val MAX_DIGITS = 15
    private const val MAX_FRACTION_DIGITS = 9
    private const val MAX_NUMBERS = 64

    fun all(text: String): List<Double> = scan(text, signs = true).map { it.value }

    fun first(text: String): Double? = scan(text, signs = true, limit = 1).firstOrNull()?.value

    fun unitAfterFirst(text: String): String? {
        val token = scan(text, signs = true, limit = 1).firstOrNull() ?: return null
        val rest = text.substring(token.end).trim()
        if (rest.isEmpty() || rest.length > 12) return null
        return rest.takeIf { word -> word.all { it.isLetter() || it == '.' || it == '%' || it == '/' } }
    }

    fun equation(raw: String): Equation? {
        val text = raw.replace("\\", "")
        val eq = text.indexOf('=')
        if (eq <= 0) return null
        val left = text.substring(0, eq)
        val right = text.substring(eq + 1)
        val tokens = scan(left, signs = false, limit = MAX_TERMS + 2)
        val truncated = tokens.size == MAX_TERMS + 2
        if (tokens.size < 2) return null
        if (left.substring(0, tokens[0].start).any { !isBlank(it) }) return null
        val terms = ArrayList<Double>()
        for (k in 1 until tokens.size) {
            val gap = left.substring(tokens[k - 1].end, tokens[k].start).filterNot { isBlank(it) }
            val sign = when (gap) {
                "+" -> 1.0
                "-", "\u2212", "\u2013" -> -1.0
                else -> return null
            }
            if (terms.size < MAX_TERMS) terms.add(sign * tokens[k].value)
        }
        if (!truncated && left.substring(tokens.last().end).any { !isBlank(it) }) return null
        val end = scan(right, signs = false, limit = 1).firstOrNull() ?: return null
        if (right.substring(0, end.start).any { !isBlank(it) }) return null
        return Equation(start = tokens[0].value, terms = terms, end = end.value)
    }

    private fun isBlank(c: Char): Boolean = c.isWhitespace() || c == '\u00A0' || c == '\u202F' || c == '\u2009'

    private fun isSeparator(c: Char): Boolean = c == ' ' || c == '\u00A0' || c == '\u202F' || c == '\u2009' || c == '\''

    private fun isDigit(c: Char): Boolean = c in '0'..'9'

    internal fun scan(text: String, signs: Boolean, limit: Int = MAX_NUMBERS): List<NumberToken> {
        val out = ArrayList<NumberToken>()
        var i = 0
        val n = text.length
        while (i < n && out.size < limit) {
            if (!isDigit(text[i])) {
                i++
                continue
            }
            val start = i
            val digits = StringBuilder()
            while (i < n && isDigit(text[i])) digits.append(text[i++])

            while (i + 3 < n && isSeparator(text[i]) && isDigit(text[i + 1]) && isDigit(text[i + 2]) && isDigit(text[i + 3]) &&
                !(i + 4 < n && isDigit(text[i + 4]))
            ) {
                digits.appendRange(text, i + 1, i + 4)
                i += 4
            }
            var fraction = ""
            if (i + 1 < n && (text[i] == ',' || text[i] == '.') && isDigit(text[i + 1])) {
                var j = i + 1
                val f = StringBuilder()
                while (j < n && isDigit(text[j])) f.append(text[j++])
                fraction = f.toString()
                i = j
            }
            var negative = false
            var from = start
            if (signs && start > 0 && (text[start - 1] == '-' || text[start - 1] == '\u2212')) {
                val before = if (start >= 2) text[start - 2] else null
                if (before == null || !(before.isLetterOrDigit() || before == ',' || before == '.')) {
                    negative = true
                    from = start - 1
                }
            }
            if (digits.length > MAX_DIGITS) continue
            val value = "$digits.${fraction.take(MAX_FRACTION_DIGITS).ifEmpty { "0" }}".toDoubleOrNull() ?: continue
            out.add(NumberToken(if (negative) -value else value, from, i))
        }
        return out
    }
}
