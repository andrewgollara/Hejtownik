package pl.hejtownik.core.markup

data class QuoteDraft(val text: String, val caret: Int)

object QuoteReply {

    const val MAX_QUOTE = 1_000

    const val REPLY_ROOM = 300

    private const val ELLIPSIS = "…"
    private const val SCAN_FACTOR = 4

    private val HeadingStart = Regex("""^#{1,6}(?:\s|$)""")
    private val BulletStart = Regex("""^[-+](?:\s|$)""")
    private val NumberStart = Regex("""^(\d{1,9})([.)])(?:\s|$)""")
    private val RuleStart = Regex("""^(?:-+|=+)\s*$""")

    private val BareUrl = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)

    private fun urlMask(line: String): BooleanArray? {
        if ('/' !in line && '.' !in line) return null
        var mask: BooleanArray? = null
        for (m in BareUrl.findAll(line)) {
            val on = mask ?: BooleanArray(line.length).also { mask = it }
            for (i in m.range) on[i] = true
        }
        return mask
    }

    fun block(selected: String, maxChars: Int = MAX_QUOTE): String? {
        if (maxChars < MIN_USEFUL) return null
        val scan = maxChars * SCAN_FACTOR
        val cutInput = selected.length > scan
        val clean = MarkupSanitizer.normalise(selected.take(scan).let { if (cutInput && it.last().isHighSurrogate()) it.dropLast(1) else it })
        val lines = ArrayList<String>()
        for (raw in clean.split('\n')) {
            val line = raw.trim()
            if (line.isEmpty()) {
                if (lines.isNotEmpty() && lines.last().isNotEmpty()) lines += ""
            } else {
                lines += line
            }
        }
        while (lines.isNotEmpty() && lines.last().isEmpty()) lines.removeAt(lines.lastIndex)
        if (lines.isEmpty()) return null
        val whole = lines.joinToString("\n") { quoted(it) }
        if (!cutInput && whole.length <= maxChars) return whole
        return cut(lines, maxChars)
    }

    private fun cut(lines: List<String>, maxChars: Int): String? {
        val budget = maxChars - ELLIPSIS.length
        val out = StringBuilder()
        for (line in lines) {
            val sep = if (out.isEmpty()) 0 else 1
            val piece = quoted(line)
            if (out.length + sep + piece.length <= budget) {
                if (sep == 1) out.append('\n')
                out.append(piece)
                continue
            }
            val room = budget - out.length - sep
            var part = ""
            if (line.isNotEmpty()) {
                var r = room - 2
                while (r > 0) {
                    part = fit(line, r)
                    if (quoted(part).length <= room) break
                    part = ""
                    r--
                }
            }
            if (part.isNotEmpty()) {
                if (sep == 1) out.append('\n')
                out.append(quoted(part))
            }
            break
        }
        if (out.isEmpty()) return null
        while (out.endsWith("\n") || out.endsWith(" ")) out.setLength(out.length - 1)
        if (out.endsWith(">")) return null
        return out.append(ELLIPSIS).toString()
    }

    private fun fit(line: String, room: Int): String {
        if (room <= 0) return ""
        val mask = urlMask(line)
        var end = 0
        var lastSpace = -1
        var used = 0
        var i = 0
        while (i < line.length) {
            val step = if (line[i].isHighSurrogate() && i + 1 < line.length) 2 else 1
            val cost = escapedCost(line, i, step, mask)
            if (used + cost > room) break
            used += cost
            i += step
            end = i
            if (i < line.length && line[i] == ' ') lastSpace = i
        }
        if (end >= line.length) return line
        val head = if (lastSpace > 0 && lastSpace >= end / 3) line.substring(0, lastSpace) else line.substring(0, end)
        return head.trimEnd()
    }

    private fun escapedCost(line: String, at: Int, step: Int, mask: BooleanArray?): Int {
        if (step == 2) return 2
        return if (needsEscape(line, at, mask)) 2 else 1
    }

    private fun quoted(line: String): String = if (line.isEmpty()) ">" else "> " + escape(line)

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit()

    private fun needsEscape(line: String, i: Int, mask: BooleanArray?): Boolean = if (mask != null && mask[i]) false else when (line[i]) {
        '\\', '*', '`', '[', ']', '<', '~', '@' -> true
        '_' -> !(i > 0 && i + 1 < line.length && isWordChar(line[i - 1]) && isWordChar(line[i + 1]))
        '|' -> (i > 0 && line[i - 1] == '|') || (i + 1 < line.length && line[i + 1] == '|')
        else -> false
    }

    internal fun escape(line: String): String {
        val sb = StringBuilder(line.length + 8)
        val mask = urlMask(line)
        var start = 0
        when {
            HeadingStart.containsMatchIn(line) || BulletStart.containsMatchIn(line) || RuleStart.containsMatchIn(line) || line.startsWith(">") -> {
                sb.append('\\')
            }
            else -> NumberStart.find(line)?.let { m ->
                val digits = m.groupValues[1]
                sb.append(digits).append('\\').append(m.groupValues[2])
                start = digits.length + 1
            }
        }
        for (i in start until line.length) {
            if (needsEscape(line, i, mask)) sb.append('\\')
            sb.append(line[i])
        }
        return sb.toString()
    }

    private const val MIN_USEFUL = 8

    private fun isMentionName(name: String): Boolean = name.isNotEmpty() && name.all { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }

    fun draftWith(existing: String, author: String?, selected: String, mention: Boolean = true, limit: Int = MarkupLimits.COMMENT): QuoteDraft? {
        val before = if (existing.isBlank()) "" else existing
        val sep = when {
            before.isEmpty() -> ""
            before.endsWith("\n\n") -> ""
            before.endsWith("\n") -> "\n"
            else -> "\n\n"
        }
        val head = if (mention && author != null && isMentionName(author)) "@$author\n\n" else ""
        val tail = "\n\n"
        val room = limit - REPLY_ROOM - before.length - sep.length - head.length - tail.length
        val block = block(selected, minOf(MAX_QUOTE, room)) ?: return null
        val text = before + sep + head + block + tail
        return QuoteDraft(text, text.length)
    }
}
