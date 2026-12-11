package pl.hejtownik.core.markup

enum class CompletionKind(val trigger: Char) { Mention('@'), Tag('#') }

data class CompletionWord(val kind: CompletionKind, val start: Int, val end: Int, val query: String)

object Completion {

    const val MIN_QUERY = 2

    private const val OPENERS = "({\"'>*~|„“”«»"

    private val Link = Regex("""\[(?:\\.|[^\]\\\n])*]\([^)\s\n]*\)""")

    fun at(text: String, caret: Int): CompletionWord? {
        if (caret < 0 || caret > text.length) return null
        var begin = caret
        while (begin > 0 && isNameChar(text[begin - 1])) begin--
        if (begin == 0) return null
        val kind = CompletionKind.entries.firstOrNull { it.trigger == text[begin - 1] } ?: return null
        val start = begin - 1
        if (start > 0 && !text[start - 1].isWhitespace() && text[start - 1] !in OPENERS) return null
        if (kind == CompletionKind.Tag && (start + 1 until caret).any { !isTagChar(text[it]) }) return null
        var end = start + 1
        while (end < text.length && isWordChar(kind, text[end])) end++

        while (end > start + 1 && (text[end - 1] == '.' || text[end - 1] == '-')) end--
        if (caret > end) return null
        if (isLiteral(text, start)) return null
        return CompletionWord(kind, start, end, text.substring(start + 1, caret))
    }

    fun insertion(kind: CompletionKind, value: String): String? {
        if (value.isEmpty() || !value.all { isWordChar(kind, it) }) return null
        return "${kind.trigger}$value "
    }

    fun apply(text: String, word: CompletionWord, value: String): MarkupEdit {
        val unchanged = MarkupEdit(text, word.end.coerceIn(0, text.length), word.end.coerceIn(0, text.length), changed = false)
        val written = insertion(word.kind, value) ?: return unchanged
        if (word.start < 0 || word.end > text.length || word.start >= word.end || text[word.start] != word.kind.trigger) return unchanged
        val next = text.getOrNull(word.end)

        val glued = next != null && next in ".,;:!?)"
        val inserted = if (glued) written.trimEnd() else written
        val tail = if (next == ' ') word.end + 1 else word.end
        val result = text.substring(0, word.start) + inserted + text.substring(tail)
        val caret = word.start + inserted.length
        return MarkupEdit(result, caret, caret)
    }

    private fun isTagChar(c: Char) = c.isLetterOrDigit() || c == '_'

    private fun isNameChar(c: Char) = isTagChar(c) || c == '.' || c == '-'

    private fun isWordChar(kind: CompletionKind, c: Char) = if (kind == CompletionKind.Mention) isNameChar(c) else isTagChar(c)

    private fun isLiteral(text: String, at: Int): Boolean {
        val lineStart = if (at <= 0) 0 else text.lastIndexOf('\n', at - 1) + 1
        val lineEnd = text.indexOf('\n', at).let { if (it < 0) text.length else it }
        return insideFence(text, lineStart) || inCode(text, lineStart, lineEnd, at) || inLink(text.substring(lineStart, lineEnd), at - lineStart)
    }

    private fun insideFence(text: String, upTo: Int): Boolean {
        var fence: Pair<Char, Int>? = null
        var line = 0
        while (line < upTo) {
            val end = text.indexOf('\n', line).let { if (it < 0) text.length else it }
            val marker = fenceOf(text.substring(line, end))
            val open = fence
            if (open == null) {
                if (marker != null && marker.second >= 3 && (marker.first == '~' || !text.substring(line, end).trimStart().drop(marker.second).contains('`'))) fence = marker
            } else if (marker != null && marker.first == open.first && marker.second >= open.second && text.substring(line, end).trim().all { it == marker.first }) {
                fence = null
            }
            line = end + 1
        }
        return fence != null
    }

    private fun fenceOf(line: String): Pair<Char, Int>? {
        val indent = line.takeWhile { it == ' ' }.length
        if (indent > 3 || indent >= line.length) return null
        val c = line[indent]
        if (c != '`' && c != '~') return null
        return c to line.drop(indent).takeWhile { it == c }.length
    }

    private fun inCode(text: String, from: Int, to: Int, at: Int): Boolean {
        val starts = ArrayList<Int>()
        val lengths = ArrayList<Int>()
        var i = from
        while (i < to) {
            if (text[i] != '`') {
                i++
                continue
            }
            var j = i
            while (j < to && text[j] == '`') j++
            starts += i
            lengths += j - i
            i = j
        }
        var k = 0
        while (k < starts.size) {
            if (starts[k] > at) return false
            val close = (k + 1 until starts.size).firstOrNull { lengths[it] == lengths[k] }
            if (close == null) return true
            if (at < starts[close] + lengths[close]) return true
            k = close + 1
        }
        return false
    }

    private fun inLink(line: String, at: Int): Boolean {
        if (Link.findAll(line).any { at > it.range.first && at < it.range.last }) return true
        val open = line.lastIndexOf('[', at)
        if (open >= 0 && line.indexOf(']', open).let { it < 0 || it >= at }) return true
        val address = line.lastIndexOf("](", at)
        return address >= 0 && line.indexOf(')', address).let { it < 0 || it >= at }
    }
}
