package pl.hejtownik.core.repo

import pl.hejtownik.core.model.TagRef

class EditableText private constructor(

    val text: String,
    private val wrappers: Map<String, List<String>>,
) {

    fun toStored(edited: String): String {
        if (wrappers.isEmpty()) return edited
        val used = HashMap<String, Int>()
        return Marked.replace(edited) { match ->
            val queue = wrappers[match.value] ?: return@replace match.value
            val index = used[match.value] ?: 0
            used[match.value] = index + 1
            queue[minOf(index, queue.lastIndex)]
        }
    }

    override fun equals(other: Any?): Boolean = other is EditableText && other.text == text && other.wrappers == wrappers

    override fun hashCode(): Int = 31 * text.hashCode() + wrappers.hashCode()

    companion object {

        private val Wrapper = Regex("""\[\\?([@#])((?:\\\S|[^\]\s\\])+)\]\((?:https://www\.hejto\.pl)?/(?:uzytkownik|tag)/[^)\s]+\)""")

        private val Unescape = Regex("""\\(\S)""")

        fun of(stored: String): EditableText {
            val wrappers = LinkedHashMap<String, MutableList<String>>()
            val text = Wrapper.replace(stored) { match ->
                val key = match.groupValues[1] + Unescape.replace(match.groupValues[2]) { it.groupValues[1] }
                wrappers.getOrPut(key) { mutableListOf() }.add(match.value)
                key
            }
            return EditableText(text, wrappers)
        }

        fun withMissingTags(text: String, tags: List<TagRef>): String {
            val missing = tags.map { it.name }.filter { it.isNotBlank() && !text.contains("#$it", ignoreCase = true) }.distinct()
            if (missing.isEmpty()) return text
            return text + "\n\n" + missing.joinToString(" ") { "[#$it](/tag/$it)" }
        }
    }

    private object Marked {
        private val Mention = Regex("""@[A-Za-z0-9_.-]*[A-Za-z0-9_]""")
        private val Hashtag = Regex("""#[\p{L}\p{N}_]+""")

        private fun codeRanges(text: String): List<IntRange> {
            if ('`' !in text && '~' !in text) return emptyList()
            val ranges = ArrayList<IntRange>()
            var fence: Pair<Char, Int>? = null
            var fenceStart = 0
            var lineStart = 0
            while (lineStart <= text.length) {
                var lineEnd = text.indexOf('\n', lineStart)
                if (lineEnd < 0) lineEnd = text.length
                val indent = run { var i = lineStart; while (i < lineEnd && i - lineStart < 4 && text[i] == ' ') i++; i }
                val marker = if (indent - lineStart <= 3 && indent < lineEnd && (text[indent] == '`' || text[indent] == '~')) text[indent] else null
                var runLength = 0
                if (marker != null) while (indent + runLength < lineEnd && text[indent + runLength] == marker) runLength++
                val open = fence
                if (open == null) {
                    if (marker != null && runLength >= 3 && (marker == '~' || text.indexOf('`', indent + runLength).let { it < 0 || it >= lineEnd })) {
                        fence = marker to runLength
                        fenceStart = lineStart
                    } else {
                        inlineCode(text, lineStart, lineEnd, ranges)
                    }
                } else if (marker == open.first && runLength >= open.second && text.substring(indent + runLength, lineEnd).isBlank()) {
                    ranges += fenceStart until lineEnd
                    fence = null
                }
                lineStart = lineEnd + 1
            }
            if (fence != null) ranges += fenceStart until text.length
            return ranges
        }

        private fun inlineCode(text: String, from: Int, to: Int, into: MutableList<IntRange>) {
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
            if (starts.size < 2) return
            val next = IntArray(starts.size) { -1 }
            val lastOfLength = HashMap<Int, Int>()
            for (k in starts.indices.reversed()) {
                next[k] = lastOfLength[lengths[k]] ?: -1
                lastOfLength[lengths[k]] = k
            }
            var k = 0
            while (k < starts.size) {
                val close = next[k]
                if (close >= 0) {
                    into += starts[k] until (starts[close] + lengths[close])
                    k = close + 1
                } else {
                    k++
                }
            }
        }

        private const val OPENERS = "([{\"'>*~|„“”«»"

        fun replace(text: String, change: (MatchResult) -> String): String {
            val code = codeRanges(text)
            val found = (Mention.findAll(text) + Hashtag.findAll(text))
                .filter { it.range.first == 0 || text[it.range.first - 1].let { before -> before.isWhitespace() || before in OPENERS } }
                .filter { match -> code.none { match.range.first in it } }
                .sortedBy { it.range.first }
            val out = StringBuilder()
            var from = 0
            for (match in found) {
                if (match.range.first < from) continue
                out.append(text, from, match.range.first).append(change(match))
                from = match.range.last + 1
            }
            return out.append(text, from, text.length).toString()
        }
    }
}
