package pl.hejtownik.designsystem.markdown

internal const val EMOJI_TOKEN = """:(?<emoji>[a-z0-9_+\-]{1,64}):(?::skin-tone-(?<tone>[2-6]):)?"""

internal fun emojiFor(text: String, match: MatchResult): String? {
    val name = match.groups["emoji"]?.value ?: return null
    val emoji = EmojiShortcodes.resolve(name, match.groups["tone"]?.value?.toInt()) ?: return null
    if (name.length == 2) {
        val before = text.getOrNull(match.range.first - 1)
        val after = text.getOrNull(match.range.last + 1)
        if (before != null && before.isLetterOrDigit() || after != null && after.isLetterOrDigit()) return null
    }
    return emoji
}

private val Verbatim = Regex(
    """(?<code>``[^\n]{1,500}?``|`[^`\n]{1,500}`)""" +
        """|(?<link>!?\[[^\]\n]{0,300}]\([^)\n]{0,500}\))""" +
        """|(?<auto><[^>\s]{1,200}>)""" +
        """|(?<url>(?:https?://|www\.)[^\s<>]{0,2000})""" +
        """|(?<esc>\\.)""" +
        "|" + EMOJI_TOKEN,
)

private val Fence = Regex("""^ {0,3}(?:(`{3,})[^`]*|(~{3,}).*)$""")

private const val MAX_LINE = 10_000

fun replaceEmojiShortcodes(text: String): String {
    if (':' !in text) return text
    val out = StringBuilder(text.length)
    var fence: String? = null
    var first = true
    for (line in text.split('\n')) {
        if (!first) out.append('\n')
        first = false
        val open = fence
        if (open != null) {
            out.append(line)
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && trimmed.all { it == open[0] } && trimmed.length >= open.length) fence = null
            continue
        }
        val start = Fence.find(line)
        if (start != null) {
            fence = start.groupValues[1].ifEmpty { start.groupValues[2] }
            out.append(line)
        } else {
            out.append(replaceInLine(line))
        }
    }
    return out.toString()
}

private fun replaceInLine(line: String): String {
    if (':' !in line || line.length > MAX_LINE) return line
    val result = StringBuilder(line.length)
    var last = 0
    for (match in Verbatim.findAll(line)) {
        if (match.groups["emoji"] == null) continue
        val emoji = emojiFor(line, match) ?: continue
        result.append(line, last, match.range.first).append(emoji)
        last = match.range.last + 1
    }
    return result.append(line, last, line.length).toString()
}

private val CutShortcode = Regex("""(?<![\p{L}\p{N}_:/]):(?<name>[a-z0-9_+\-]{2,64})(?<dots>\.{3}|…)\s*$""")

private val StrayColon = Regex("""(?<=[\p{So}\uFE0F\uDC00-\uDFFF]):(?<dots>\.{3}|…)\s*$""")

private const val CUT_TAIL = 80

private const val CUT_NAME_MIN = 4

internal fun repairCutEmojiShortcode(text: String): String {
    val end = text.trimEnd()
    if (!end.endsWith("…") && !end.endsWith("...")) return text
    val from = maxOf(0, end.length - CUT_TAIL)
    val stray = StrayColon.find(text, from)
    if (stray != null) return text.substring(0, stray.range.first) + stray.groups["dots"]!!.value
    val match = CutShortcode.find(text, from) ?: return text
    val name = match.groups["name"]!!.value
    if (name.length < 3 && name.all { it.isLetter() }) return text
    val before = text.substring(0, match.range.first)
    val dots = match.groups["dots"]!!.value
    val emoji = EmojiShortcodes.resolve(name, null)
    return when {
        emoji != null -> before + emoji + dots
        before.isBlank() || name.length < CUT_NAME_MIN || name.none { it.isLetter() } -> text
        EmojiShortcodes.hasNameStartingWith(name) -> before.trimEnd() + dots
        else -> text
    }
}
