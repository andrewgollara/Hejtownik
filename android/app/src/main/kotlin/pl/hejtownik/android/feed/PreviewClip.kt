package pl.hejtownik.android.feed

internal const val PREVIEW_MAX_LINES = 8

private const val WORD_REACH = 40

private val Atom = Regex(
    """!?\[[^\]\n]{0,300}]\([^)\n]{0,500}\)""" +
        """|`[^`\n]{1,500}`""" +
        """|(?:https?://|www\.)[^\s<>]{0,2000}""" +
        """|\\.""" +
        """|#[\p{L}\p{N}_]+""" +
        """|@[\p{L}\p{N}_]+""" +
        """|:[a-z0-9_+\-]{1,64}:""" +
        """|&(?:#\d{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});""",
)

internal fun clipPreview(text: String, max: Int, maxLines: Int = PREVIEW_MAX_LINES): String {
    val lines = text.replace("\r\n", "\n").replace('\r', '\n').trim().split('\n')
    val kept = ArrayList<String>(lines.size)
    var blank = false
    for (line in lines) {
        if (line.isBlank()) {
            blank = true
            continue
        }
        if (blank && kept.isNotEmpty()) kept += ""
        blank = false
        kept += line.trimEnd()
    }
    val cutByLines = kept.size > maxLines
    val joined = (if (cutByLines) kept.take(maxLines) else kept).joinToString("\n")
    if (joined.length <= max) return if (cutByLines) joined.trimEnd() + "…" else joined
    return joined.substring(0, boundaryBefore(joined, max)).trimEnd() + "…"
}

private fun boundaryBefore(text: String, max: Int): Int {
    var end = max
    val atoms = Atom.findAll(text).map { it.range }.takeWhile { it.first < end + 3000 }.toList()
    repeat(8) {
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) end--
        val inside = atoms.firstOrNull { it.first < end && end <= it.last }
        if (inside != null) {

            end = if (inside.first == 0) inside.last + 1 else inside.first
            if (inside.first == 0) return end
            return@repeat
        }
        val midWord = end < text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace()
        if (!midWord) return end
        val space = text.lastIndexOfAny(charArrayOf(' ', '\n'), end - 1)
        if (space <= 0 || space <= end - WORD_REACH) return end
        end = space
    }
    return end
}
