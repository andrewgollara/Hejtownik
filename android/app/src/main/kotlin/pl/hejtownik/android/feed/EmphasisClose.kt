package pl.hejtownik.android.feed

private const val EMPHASIS_SCAN_LIMIT = 20_000

private const val MARKS = "*_~|"

internal class EmphasisSpan(val open: Int, val mark: String, val close: Int) {
    val openEnd: Int get() = open + mark.length
    val closeEnd: Int get() = close + mark.length
}

private class OpenMark(val start: Int, val mark: String)

private fun Char.isPunctuation() = !isLetterOrDigit() && !isWhitespace()

internal fun emphasisSpans(text: String, atoms: List<IntRange>): List<EmphasisSpan> {
    val n = minOf(text.length, EMPHASIS_SCAN_LIMIT)
    val spans = ArrayList<EmphasisSpan>()
    val stack = ArrayList<OpenMark>()
    var atom = 0
    var i = 0
    while (i < n) {
        while (atom < atoms.size && atoms[atom].last < i) atom++
        val inside = atoms.getOrNull(atom)
        if (inside != null && inside.first <= i) {
            i = inside.last + 1
            continue
        }
        val c = text[i]
        if (c == '\n') {
            if (i + 1 < n && text[i + 1] == '\n') stack.clear() else stack.removeAll { it.mark[0] == '|' }
            i++
            continue
        }
        if (c !in MARKS) {
            i++
            continue
        }
        var run = 1
        while (i + run < n && text[i + run] == c) run++
        val prev = if (i > 0) text[i - 1] else ' '
        val next = if (i + run < text.length) text[i + run] else ' '
        val canOpen = !next.isWhitespace() &&
            (c == '~' || c == '|' || !next.isPunctuation() || prev.isWhitespace() || prev.isPunctuation()) &&
            (c != '_' || !prev.isLetterOrDigit())
        val canClose = !prev.isWhitespace() &&
            (c == '~' || c == '|' || !prev.isPunctuation() || next.isWhitespace() || next.isPunctuation()) &&
            (c != '_' || !next.isLetterOrDigit())
        val usable = when (c) {
            '|' -> run >= 2
            '~' -> run <= 2
            else -> true
        }
        var pos = i
        var rest = run
        while (usable && rest > 0) {
            val width = if (c == '|') 2 else minOf(rest, 2)
            if (rest < width) break
            val match = if (canClose) stack.indexOfLast { it.mark[0] == c && it.mark.length <= rest } else -1
            if (match >= 0) {
                val opener = stack[match]
                while (stack.size > match) stack.removeAt(stack.lastIndex)
                spans += EmphasisSpan(opener.start, opener.mark, pos)
                pos += opener.mark.length
                rest -= opener.mark.length
            } else if (canOpen) {
                stack += OpenMark(pos, c.toString().repeat(width))
                pos += width
                rest -= width
            } else {
                break
            }
        }
        i += run
    }
    return spans
}

internal fun withClosedEmphasis(prefix: String, spans: List<EmphasisSpan>): String {
    var end = prefix.trimEnd().length
    while (true) {
        var cutAt = -1
        val open = ArrayList<EmphasisSpan>()
        for (span in spans) {
            if (span.open >= end || span.closeEnd <= end) continue
            if (span.openEnd >= end) {
                cutAt = span.open
                break
            }
            if (span.close < end) {
                cutAt = span.close
                break
            }
            open += span
        }
        if (cutAt < 0) {
            val closers = open.sortedByDescending { it.open }.joinToString("") { it.mark }
            return prefix.substring(0, end) + closers
        }
        end = prefix.substring(0, cutAt).trimEnd().length
    }
}
