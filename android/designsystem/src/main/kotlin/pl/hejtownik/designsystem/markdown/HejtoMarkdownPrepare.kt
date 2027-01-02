package pl.hejtownik.designsystem.markdown

import pl.hejtownik.designsystem.text.stripInvisibleChars
import java.net.URLEncoder

const val SPOILER_REVEAL_URI = "hejto-spoiler:reveal"

const val SPOILER_HIDE_URI = "hejto-spoiler:hide"

internal const val BLANK_PARAGRAPH = "\u00A0"

fun prepareHejtoMarkdown(content: String, spoilerLabel: String?, hideLabel: String? = null): String {
    val lines = stripInvisibleChars(content).replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val out = ArrayList<String>(lines.size + 8)
    var fence: String? = null
    var blanks = 0
    var afterListItem = false

    fun gap() {
        if (out.isEmpty()) return
        if (blanks >= 2) {
            out += ""
            out += BLANK_PARAGRAPH
            out += ""
        } else {
            repeat(blanks) { out += "" }
        }
    }

    for ((index, raw) in lines.withIndex()) {
        val open = fence
        val line = if (open == null) withoutDanglingBackslash(raw, lines.getOrNull(index + 1)) else raw
        if (open != null) {
            out += line
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && trimmed.all { it == open[0] } && trimmed.length >= open.length) fence = null
            continue
        }
        if (line.all { it == ' ' || it == '\t' }) {

            if (!(line.isNotEmpty() && afterListItem)) {
                blanks++
                afterListItem = false
            }
            continue
        }
        gap()
        blanks = 0
        afterListItem = ListItemLine.containsMatchIn(line)
        val start = FenceStart.find(line)
        if (start != null) {
            fence = start.groupValues[1].ifEmpty { start.groupValues[2] }
            out += line
        } else {
            out += rewriteInline(line, spoilerLabel, hideLabel)
        }
    }
    return out.joinToString("\n")
}

private val BACKSLASH = 92.toChar()

private fun withoutDanglingBackslash(line: String, next: String?): String {
    if (next != null && next.isNotBlank()) return line
    val slashes = line.length - line.trimEnd(BACKSLASH).length
    return if (slashes % 2 == 1) line.dropLast(1) else line
}

internal val ListItemLine = Regex("""^ {0,3}(?:[-*+]|\d{1,9}[.)])[ \t]""")

private val FenceStart = Regex("""^ {0,3}(?:(`{3,})[^`]*|(~{3,}).*)$""")

private const val NAME = """[\p{L}\p{N}_]"""

private const val ESC_NAME = """(?:[\p{L}\p{N}_]|\\_)"""
private const val ESC_SEP = """\\?[.\-]"""

private val Inline = Regex(

    """(?<code>``[^\n]{1,500}?``|`[^`\n]{1,500}`)""" +
        """|(?<link>!?\[[^\]\n]{0,300}]\([^)\n]{0,500}\))""" +
        """|(?<auto><[^>\s]{1,200}>)""" +
        """|(?<url>(?:https?://|www\.)[^\s<>]{0,2000})""" +
        """|(?<esc>\\.)""" +

        """|(?<![~])~(?=[^\s~])(?<strike>(?:(?!://)[^~`\n]){1,500}?)(?<=[^\s~])~(?!~)""" +
        """|\|\|(?=\S)(?<spoiler>.{1,500}?)(?<=\S)\|\|""" +
        "|" + EMOJI_TOKEN +
        """|(?<![&/#])#(?<tag>(?=(?:[\p{N}_]|\\_){0,100}\p{L})$ESC_NAME{1,100})(?!$ESC_NAME)""" +
        """|(?<![\p{L}\p{N}_@.])@(?<user>$ESC_NAME{1,64}(?:$ESC_SEP$ESC_NAME{1,64}){0,4})(?!$ESC_NAME)""",
)

private const val MAX_REWRITE_LINE = 10_000

private fun rewriteInline(line: String, spoilerLabel: String?, hideLabel: String? = null): String {
    if (line.length > MAX_REWRITE_LINE) return line
    if ('#' !in line && '@' !in line && ':' !in line && '|' !in line && '~' !in line) return line
    val result = StringBuilder(line.length + 32)
    var last = 0
    var lastTagEnd = -1
    var escapeEnd = -1
    for (match in Inline.findAll(line)) {
        result.append(line, last, match.range.first)
        last = match.range.last + 1
        val groups = match.groups
        val spoiler = groups["spoiler"]
        val strike = groups["strike"]
        val emoji = groups["emoji"]
        val tag = groups["tag"]
        val user = groups["user"]
        if (tag != null) {
            val hash = match.range.first


            if (hash > 0 && isNameChar(line[hash - 1]) && hash != lastTagEnd) {
                result.append(match.value)
                continue
            }
            lastTagEnd = match.range.last + 1
        }
        val inner = if (spoiler != null && spoilerLabel == null) rewriteInline(spoiler.value, null) + hideLink(hideLabel) else null
        if ((inner?.startsWith('[') ?: (spoiler != null || tag != null || user != null)) && result.isNotEmpty() && result.last() == '!' && result.length != escapeEnd) {

            result.insert(result.length - 1, '\\')
        }
        if (inner != null) {
            result.append(inner)
            continue
        }
        when {
            strike != null -> result.append("~~").append(rewriteInline(strike.value, spoilerLabel, hideLabel)).append("~~")
            spoiler != null -> result.append("[").append(escapeLabel(spoilerLabel.orEmpty())).append("](").append(SPOILER_REVEAL_URI).append(")")
            emoji != null -> result.append(emojiFor(line, match) ?: match.value)
            tag != null -> result.append("[\\#").append(escapeLabel(unescapeName(tag.value))).append("](https://www.hejto.pl/tag/").append(encodeSegment(unescapeName(tag.value))).append(")")
            user != null -> result.append("[@").append(escapeLabel(unescapeName(user.value))).append("](/uzytkownik/").append(encodeSegment(unescapeName(user.value))).append(")")
            else -> {
                result.append(match.value)
                if (groups["esc"] != null) escapeEnd = result.length
            }
        }
    }
    result.append(line, last, line.length)
    return result.toString()
}

private fun isNameChar(c: Char) = c.isLetterOrDigit() || c == '_'

private fun unescapeName(raw: String): String = raw.replace("\\", "")

private fun escapeLabel(text: String): String {
    val sb = StringBuilder(text.length + 4)
    for (c in text) {
        if (c in "\\`*_{}[]()#+-.!|<>~&:") sb.append('\\')
        sb.append(c)
    }
    return sb.toString()
}

private fun encodeSegment(segment: String): String = URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

private fun hideLink(hideLabel: String?): String =
    if (hideLabel == null) "" else " [" + escapeLabel(hideLabel) + "](" + SPOILER_HIDE_URI + ")"
