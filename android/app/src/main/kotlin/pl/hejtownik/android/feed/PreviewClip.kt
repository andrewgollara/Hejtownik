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

internal fun clipPreview(text: String, max: Int, maxLines: Int = PREVIEW_MAX_LINES, markdown: Boolean = true): String {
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
    val full = kept.joinToString("\n")
    val joined = if (cutByLines) kept.take(maxLines).joinToString("\n") else full
    if (joined.length <= max && !cutByLines) return joined
    val spans = if (markdown && full.any { it in EMPHASIS_CHARS }) emphasisSpans(full, Atom.findAll(full.take(ATOM_SCAN_LIMIT)).map { it.range }.toList()) else emptyList()
    if (joined.length <= max) return withClosedEmphasis(joined, spans) + "…"
    var reserve = 0
    var result = ""
    repeat(3) {
        val end = boundaryBefore(joined, (max - reserve).coerceAtLeast(1), markdown)
        result = withClosedEmphasis(joined.substring(0, end), spans)
        if (result.length <= max) return result + "…"
        reserve += result.length - max
    }
    return result + "…"
}

private const val ATOM_SCAN_LIMIT = 20_000
private const val EMPHASIS_CHARS = "*_~|"

private fun boundaryBefore(text: String, max: Int, markdown: Boolean): Int {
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
        if (markdown && end in 1 until text.length && text[end] in EMPHASIS_CHARS && text[end - 1] == text[end]) {
            var start = end - 1
            while (start > 0 && text[start - 1] == text[end]) start--
            if (start > 0) {
                end = start
                return@repeat
            }
        }
        val midWord = end < text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace() && !(markdown && text[end] in EMPHASIS_CHARS)
        if (!midWord) return end
        val space = text.lastIndexOfAny(charArrayOf(' ', '\n'), end - 1)
        if (space <= 0 || space <= end - WORD_REACH) return end
        end = space
    }
    return end
}
