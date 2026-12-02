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

        private val Wrapper = Regex("""\[\\?([@#])([^\]\s\\]+)\]\((?:https://www\.hejto\.pl)?/(?:uzytkownik|tag)/[^)\s]+\)""")

        fun of(stored: String): EditableText {
            val wrappers = LinkedHashMap<String, MutableList<String>>()
            val text = Wrapper.replace(stored) { match ->
                val key = match.groupValues[1] + match.groupValues[2]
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

        private const val OPENERS = "([{\"'>*~|„“”«»"

        fun replace(text: String, change: (MatchResult) -> String): String {
            val found = (Mention.findAll(text) + Hashtag.findAll(text))
                .filter { it.range.first == 0 || text[it.range.first - 1].let { before -> before.isWhitespace() || before in OPENERS } }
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
