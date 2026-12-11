package pl.hejtownik.core.markup

import kotlin.math.max
import kotlin.math.min

enum class InlineMark(val ch: Char, val open: String) {
    Bold('*', "**"),
    Italic('*', "*"),
    Strike('~', "~~"),
    Spoiler('|', "||"),
    Code('`', "`"),
}

object MarkupFormat {
    private const val SPOILER_MAX = 500

    fun toggle(text: String, start: Int, end: Int, mark: InlineMark): MarkupEdit {
        val (t, s, e, back) = prepare(text, start, end)
        return back(toggleInline(t, s, e, mark))
    }

    fun toggleBold(text: String, start: Int, end: Int) = toggle(text, start, end, InlineMark.Bold)
    fun toggleItalic(text: String, start: Int, end: Int) = toggle(text, start, end, InlineMark.Italic)
    fun toggleStrike(text: String, start: Int, end: Int) = toggle(text, start, end, InlineMark.Strike)
    fun toggleSpoiler(text: String, start: Int, end: Int) = toggle(text, start, end, InlineMark.Spoiler)
    fun toggleInlineCode(text: String, start: Int, end: Int) = toggle(text, start, end, InlineMark.Code)

    private fun toggleInline(t: String, s: Int, e: Int, mark: InlineMark): MarkupEdit {
        if (s == e) return caretToggle(t, s, mark)
        val ls = lineStart(t, s)
        val lastLine = lineStart(t, if (e > s && t[e - 1] == '\n') e - 1 else e)
        val segments = ArrayList<IntArray>()
        var line = ls
        while (line <= lastLine) {
            val le = lineEnd(t, line)
            var a = max(s, line)
            val b = min(e, le)
            if (s != e && (lastLine != ls)) a = max(a, line + blockPrefixLength(t.substring(line, le)))
            a = skipBlank(t, a, b)
            val bb = trimEnd(t, a, b)
            if (a < bb) segments += intArrayOf(a, bb)
            line = le + 1
        }
        if (segments.isEmpty()) return unchanged(t, s, e)
        val allActive = segments.all { detect(t, it[0], it[1], mark) != null }
        var text = t
        var shift = 0
        var first = -1
        var last = -1
        var notice: MarkupNotice? = null
        for (seg in segments) {
            val a = seg[0] + shift
            val b = seg[1] + shift
            val active = detect(text, a, b, mark) != null
            if (active != allActive) continue
            val r = applyRange(text, a, b, mark)
            if (r.notice != null) notice = r.notice
            if (!r.changed) continue
            val grew = r.text.length - text.length
            shift += grew
            text = r.text

            val outerStart = if (grew > 0) a else r.start
            val outerEnd = if (grew > 0) b + grew else r.end
            if (first < 0) first = if (segments.size > 1) outerStart else r.start
            last = if (segments.size > 1) outerEnd else r.end
        }
        if (first < 0) return MarkupEdit(t, s, e, notice, changed = false)
        if (mark == InlineMark.Spoiler && segments.size > 1 && notice == null) notice = MarkupNotice.SpoilerPerLine
        return MarkupEdit(text, first, last, notice)
    }

    private fun applyRange(t: String, s: Int, e: Int, mark: InlineMark): MarkupEdit {
        val hit = detect(t, s, e, mark)
        if (hit != null) {
            val k = hit.count
            return if (hit.inside) {
                MarkupEdit(t.substring(0, s) + t.substring(s + k, e - k) + t.substring(e), s, e - 2 * k)
            } else {
                MarkupEdit(t.substring(0, s - k) + t.substring(s, e) + t.substring(e + k), s - k, e - k)
            }
        }
        val content = t.substring(s, e)
        if (mark == InlineMark.Spoiler) {
            if (content.length > SPOILER_MAX) return MarkupEdit(t, s, e, MarkupNotice.SpoilerTooLong, changed = false)
            if ("||" in content) return MarkupEdit(t, s, e, MarkupNotice.SpoilerHasMarker, changed = false)
        }
        val open = if (mark == InlineMark.Code) codeFence(content) else mark.open
        val pad = if (mark == InlineMark.Code && (content.startsWith('`') || content.endsWith('`'))) " " else ""
        val wrapped = open + pad + content + pad + open
        return MarkupEdit(t.substring(0, s) + wrapped + t.substring(e), s + open.length + pad.length, e + open.length + pad.length)
    }

    private fun codeFence(content: String): String {
        var run = 0
        var longest = 0
        for (c in content) {
            run = if (c == '`') run + 1 else 0
            longest = max(longest, run)
        }
        return "`".repeat(longest + 1)
    }

    private class Hit(val count: Int, val inside: Boolean)

    private fun effective(mark: InlineMark, n: Int): Boolean = when (mark) {
        InlineMark.Bold, InlineMark.Strike, InlineMark.Spoiler -> n >= 2
        InlineMark.Italic -> n % 2 == 1
        InlineMark.Code -> n >= 1
    }

    private fun removeCount(mark: InlineMark, n: Int): Int = when (mark) {
        InlineMark.Bold, InlineMark.Strike, InlineMark.Spoiler -> 2
        InlineMark.Italic -> 1
        InlineMark.Code -> n
    }

    private fun detect(t: String, s: Int, e: Int, mark: InlineMark): Hit? {
        val ch = mark.ch
        var a = 0
        while (s + a < e && t[s + a] == ch) a++
        if (a < e - s) {
            var b = 0
            while (e - 1 - b >= s + a && t[e - 1 - b] == ch) b++
            val n = min(a, b)
            if (n > 0 && effective(mark, n) && (mark != InlineMark.Code || a == b)) return Hit(removeCount(mark, n), true)
        }
        var before = 0
        while (s - 1 - before >= 0 && t[s - 1 - before] == ch) before++
        var after = 0
        while (e + after < t.length && t[e + after] == ch) after++
        val n = min(before, after)
        if (n > 0 && effective(mark, n) && (mark != InlineMark.Code || before == after)) return Hit(removeCount(mark, n), false)
        return null
    }

    private fun caretToggle(t: String, c: Int, mark: InlineMark): MarkupEdit {

        detect(t, c, c, mark)?.let { return applyRangeRemoval(t, c, it) }

        if (mark != InlineMark.Code) enclosing(t, c, mark)?.let { (open, close) ->
            val k = removeCount(mark, 0)
            val text = t.substring(0, open.first) + t.substring(open.first + k, close.first) + t.substring(close.first + k)
            val caret = max(open.first, c - k)
            return MarkupEdit(text, caret, caret)
        }

        var ws = c
        var we = c
        while (ws > 0 && isWordChar(t[ws - 1])) ws--
        while (we < t.length && isWordChar(t[we])) we++
        if (ws < we) return applyRange(t, ws, we, mark)
        val open = mark.open
        return MarkupEdit(t.substring(0, c) + open + open + t.substring(c), c + open.length, c + open.length)
    }

    private fun applyRangeRemoval(t: String, c: Int, hit: Hit): MarkupEdit {
        val k = hit.count
        return MarkupEdit(t.substring(0, c - k) + t.substring(c + k), c - k, c - k)
    }

    private fun enclosing(t: String, c: Int, mark: InlineMark): Pair<Pair<Int, Int>, Pair<Int, Int>>? {
        val ls = lineStart(t, c)
        val le = lineEnd(t, c)
        var i = ls
        var open: Pair<Int, Int>? = null
        while (i < le) {
            if (t[i] == '\\') {
                i += 2
                continue
            }
            if (t[i] != mark.ch) {
                i++
                continue
            }
            var j = i
            while (j < le && t[j] == mark.ch) j++
            val len = j - i
            val toggles = when (mark) {
                InlineMark.Bold -> len >= 2
                InlineMark.Italic -> len % 2 == 1
                else -> len >= 2
            }
            if (toggles) {
                val o = open
                if (o == null) {
                    open = i to len
                } else {
                    if (o.first + o.second <= c && i >= c) return o to (i to len)
                    open = null
                }
            }
            i = j
        }
        return null
    }

    private val QuoteOnce = Regex("""^ {0,3}> ?""")
    private val ListMarker = Regex("""^([ \t]*)(?:([-*+])|(\d{1,9})[.)])[ \t]+""")

    fun toggleQuote(text: String, start: Int, end: Int): MarkupEdit {
        val (t, s, e, back) = prepare(text, start, end)
        return back(blockEdit(t, s, e) { lines ->
            val nonBlank = lines.filter { it.isNotBlank() }
            if (nonBlank.isNotEmpty() && nonBlank.all { QuoteOnce.containsMatchIn(it) }) {
                lines.map { l -> QuoteOnce.replaceFirst(l, "") }
            } else {
                val firstNonBlank = lines.indexOfFirst { it.isNotBlank() }
                val lastNonBlank = lines.indexOfLast { it.isNotBlank() }
                lines.mapIndexed { i, l ->
                    when {
                        l.isNotBlank() -> "> $l"
                        i in firstNonBlank..lastNonBlank -> if (l.isEmpty()) ">" else "> $l"
                        else -> l
                    }
                }
            }
        })
    }

    fun toggleBullets(text: String, start: Int, end: Int): MarkupEdit = toggleList(text, start, end, numbered = false)
    fun toggleNumbers(text: String, start: Int, end: Int): MarkupEdit = toggleList(text, start, end, numbered = true)

    private fun toggleList(text: String, start: Int, end: Int, numbered: Boolean): MarkupEdit {
        val (t, s, e, back) = prepare(text, start, end)
        return back(blockEdit(t, s, e) { lines ->
            val nonBlank = lines.filter { it.isNotBlank() }
            fun body(l: String) = l.substring(quotePrefixLength(l))
            val active = nonBlank.isNotEmpty() && nonBlank.all {
                val m = ListMarker.find(body(it))
                m != null && (if (numbered) m.groups[3] != null else m.groups[2] != null)
            }
            var n = 0
            lines.map { l ->
                if (l.isBlank()) return@map l
                val q = quotePrefixLength(l)
                val rest = l.substring(q)
                val m = ListMarker.find(rest)
                val indent = m?.groupValues?.get(1) ?: rest.takeWhile { it == ' ' || it == '\t' }
                val content = if (m != null) rest.substring(m.range.last + 1) else rest.substring(indent.length)
                if (active) {
                    l.substring(0, q) + indent + content
                } else {
                    n++
                    l.substring(0, q) + indent + (if (numbered) "$n. " else "- ") + content
                }
            }
        })
    }

    private fun blockEdit(t: String, s: Int, e: Int, change: (List<String>) -> List<String>): MarkupEdit {
        val ls = lineStart(t, s)
        val le = lineEnd(t, if (e > s && t[e - 1] == '\n') e - 1 else e)
        val old = t.substring(ls, le)
        val new = change(old.split('\n')).joinToString("\n")
        if (new == old) return unchanged(t, s, e)
        return MarkupEdit(t.substring(0, ls) + new + t.substring(le), ls, ls + new.length)
    }

    fun toggleCodeBlock(text: String, start: Int, end: Int): MarkupEdit {
        val (t, s, e, back) = prepare(text, start, end)
        val ls = lineStart(t, s)
        val le = lineEnd(t, if (e > s && t[e - 1] == '\n') e - 1 else e)

        for (blockEnd in listOf(lineEnd(t, e), le).distinct()) {
            if (ls > 0 && blockEnd < t.length) {
                val prevStart = lineStart(t, ls - 1)
                val prev = t.substring(prevStart, ls - 1)
                val nextEnd = lineEnd(t, blockEnd + 1)
                val next = t.substring(blockEnd + 1, nextEnd)
                if (isFenceOpen(prev) && isFenceClose(next)) {
                    val content = t.substring(ls, blockEnd)
                    val text2 = t.substring(0, prevStart) + content + t.substring(nextEnd)
                    return back(MarkupEdit(text2, prevStart, prevStart + content.length))
                }
            }
        }
        val content = t.substring(ls, le)
        val fence = codeFence(content).let { if (it.length < 3) "```" else it }
        val block = fence + "\n" + content + "\n" + fence
        val from = ls + fence.length + 1
        return back(MarkupEdit(t.substring(0, ls) + block + t.substring(le), from, from + content.length))
    }

    private fun isFenceOpen(line: String): Boolean {
        val l = line.trim()
        return l.length >= 3 && (l.startsWith("```") || l.startsWith("~~~")) && (l[0] != '`' || '`' !in l.dropWhile { it == '`' })
    }

    private fun isFenceClose(line: String): Boolean {
        val l = line.trim()
        return l.length >= 3 && (l.all { it == '`' } || l.all { it == '~' })
    }

    data class LinkSpan(val start: Int, val end: Int, val label: String, val url: String)

    private val LinkRegex = Regex("""\[((?:\\.|[^\]\\\n]){0,300})]\(([^)\s\n]{0,2000})\)""")

    private fun overlapsLink(t: String, s: Int, e: Int): Boolean {
        val ls = lineStart(t, s)
        val le = lineEnd(t, s)
        if (le - ls > 10_000) return true
        return LinkRegex.findAll(t.substring(ls, le)).any { s < ls + it.range.last + 1 && e > ls + it.range.first }
    }

    fun linkAt(text: String, start: Int, end: Int): LinkSpan? {
        val (t, s, e, _) = prepare(text, start, end)
        val ls = lineStart(t, s)
        val le = lineEnd(t, s)
        if (e > le) return null
        return LinkRegex.findAll(t.substring(ls, le)).map { LinkSpan(ls + it.range.first, ls + it.range.last + 1, unescapeLabel(it.groupValues[1]), it.groupValues[2]) }
            .firstOrNull { s >= it.start && e <= it.end && !(it.start > 0 && t[it.start - 1] == '!') }
    }

    fun insertLink(text: String, start: Int, end: Int, rawUrl: String, label: String? = null): MarkupEdit? {
        val target = LinkTarget.validate(rawUrl) as? LinkTarget.Valid ?: return null
        val (t, s, e, back) = prepare(text, start, end)
        val existing = linkAt(t, s, e)
        val from = existing?.start ?: s
        val to = existing?.end ?: e
        val picked = label?.takeIf { it.isNotBlank() } ?: if (existing == null) t.substring(s, e).takeIf { it.isNotBlank() } else null
        val shown = cleanLabel(picked ?: existing?.label ?: target.url.removePrefix("https://").removePrefix("http://").removePrefix("mailto:"))
        val link = "[" + escapeLabel(shown) + "](" + target.url + ")"
        val result = MarkupEdit(t.substring(0, from) + link + t.substring(to), from + link.length, from + link.length)
        return back(result)
    }

    fun unlink(text: String, start: Int, end: Int): MarkupEdit {
        val (t, s, e, back) = prepare(text, start, end)
        val span = linkAt(t, s, e) ?: return back(unchanged(t, s, e))
        val label = span.label
        return back(MarkupEdit(t.substring(0, span.start) + label + t.substring(span.end), span.start, span.start + label.length))
    }

    private fun cleanLabel(raw: String): String = MarkupSanitizer.stripBidi(raw).map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(300)

    private fun escapeLabel(label: String): String {
        val sb = StringBuilder(label.length + 4)
        for (c in label) {
            if (c == '[' || c == ']' || c == '\\') sb.append('\\')
            sb.append(c)
        }
        return sb.toString()
    }

    private fun unescapeLabel(label: String): String {
        val sb = StringBuilder(label.length)
        var i = 0
        while (i < label.length) {
            if (label[i] == '\\' && i + 1 < label.length && label[i + 1] in "[]\\") i++
            sb.append(label[i])
            i++
        }
        return sb.toString()
    }

    private val PasteableUrl = Regex("""^(?:https?://|www\.)\S+$""", RegexOption.IGNORE_CASE)
    private const val PASTE_LABEL_MAX = 300

    fun continueList(text: String, caret: Int): MarkupEdit? {
        if (caret !in 1..text.length || text[caret - 1] != '\n') return null
        val newline = caret - 1
        val lineBegin = lineStart(text, newline)
        val line = text.substring(lineBegin, newline)
        if (line.length > 10_000 || insideFence(text, lineBegin)) return null
        val q = quotePrefixLength(line)
        val marker = ListMarker.find(line.substring(q)) ?: return null
        val content = line.substring(q + marker.value.length)
        val rest = text.substring(caret, lineEnd(text, caret))
        val indent = marker.groupValues[1]
        if (content.isBlank() && rest.isEmpty()) {

            val kept = line.substring(0, q) + if (indent.isEmpty()) "" else indent.dropLastLevel() + marker.value.substring(indent.length).trimEnd() + " "
            val result = text.substring(0, lineBegin) + kept + text.substring(caret)
            val at = lineBegin + kept.length
            return MarkupEdit(result, at, at)
        }
        if (content.isBlank()) {

            val above = line.substring(0, q)
            val next = marker.value
            val result = text.substring(0, lineBegin) + above + "\n" + line.substring(0, q) + next + text.substring(caret)
            val at = lineBegin + above.length + 1 + q + next.length
            return MarkupEdit(result, at, at)
        }
        val next = if (marker.groups[3] != null) {
            val number = marker.groupValues[3].toLongOrNull() ?: return null
            val delimiter = marker.value.trimEnd().last()
            "${number + 1}$delimiter "
        } else {
            marker.groupValues[2] + " "
        }
        val insert = line.substring(0, q) + indent + next
        val result = text.substring(0, caret) + insert + text.substring(caret)
        val at = caret + insert.length
        return MarkupEdit(result, at, at)
    }

    fun linkOnPaste(text: String, start: Int, end: Int, pasted: String): MarkupEdit? {
        val (t, s, e, back) = prepare(text, start, end)
        if (s == e || e - s > PASTE_LABEL_MAX) return null
        val selected = t.substring(s, e)
        if (selected.isBlank() || '\n' in selected) return null
        val address = pasted.trim()
        if (!PasteableUrl.matches(address)) return null
        if (LinkTarget.validate(selected) is LinkTarget.Valid && PasteableUrl.matches(selected.trim())) return null
        if (linkAt(t, s, e) != null || insideFence(t, s) || overlapsLink(t, s, e)) return null
        if ('`' in selected || (s > 0 && t[s - 1] == '!') || insideInlineCode(t, s, e)) return null
        return insertLink(t, s, e, address)?.let(back)
    }

    private fun insideInlineCode(t: String, s: Int, e: Int): Boolean {
        val before = t.substring(lineStart(t, s), s).count { it == '`' }
        val after = t.substring(e, lineEnd(t, e)).count { it == '`' }
        return before % 2 == 1 && after > 0
    }

    private fun String.dropLastLevel(): String = if (endsWith('\t')) dropLast(1) else dropLast(minOf(2, length))

    private data class Prepared(val text: String, val start: Int, val end: Int, val back: (MarkupEdit) -> MarkupEdit)

    private fun prepare(text: String, start: Int, end: Int): Prepared {
        val hasCr = '\r' in text
        val t = if (hasCr) text.replace("\r\n", "\n").replace('\r', '\n') else text
        fun fold(i: Int): Int {
            val clamped = i.coerceIn(0, text.length)
            if (!hasCr) return clamped
            var removed = 0
            var k = 0
            while (k < clamped) {
                if (text[k] == '\r' && k + 1 < text.length && text[k + 1] == '\n') removed++
                k++
            }
            return clamped - removed
        }
        var s = fold(min(start, end))
        var e = fold(max(start, end))
        if (s in 1 until t.length && t[s - 1].isHighSurrogate() && t[s].isLowSurrogate()) s--
        if (e in 1 until t.length && t[e - 1].isHighSurrogate() && t[e].isLowSurrogate()) e++

        return Prepared(t, s, e) { it }
    }

    private operator fun Prepared.component1() = text
    private operator fun Prepared.component2() = start
    private operator fun Prepared.component3() = end
    private operator fun Prepared.component4() = back

    private fun unchanged(t: String, s: Int, e: Int) = MarkupEdit(t, s, e, changed = false)

    private fun lineStart(t: String, i: Int): Int = if (i <= 0) 0 else t.lastIndexOf('\n', i - 1) + 1

    private fun lineEnd(t: String, i: Int): Int = t.indexOf('\n', i.coerceAtMost(t.length)).let { if (it < 0) t.length else it }

    private fun skipBlank(t: String, a: Int, b: Int): Int {
        var i = a
        while (i < b && t[i].isWhitespace()) i++
        return i
    }

    private fun trimEnd(t: String, a: Int, b: Int): Int {
        var i = b
        while (i > a && t[i - 1].isWhitespace()) i--
        return i
    }

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_' || c.isSurrogate()

    private fun quotePrefixLength(line: String): Int {
        var i = 0
        while (true) {
            val m = QuoteOnce.find(line.substring(i)) ?: return i
            i += m.value.length
        }
    }

    private fun blockPrefixLength(line: String): Int {
        val q = quotePrefixLength(line)
        val m = ListMarker.find(line.substring(q))
        return q + (m?.value?.length ?: 0)
    }

    fun stateAt(text: String, start: Int, end: Int): MarkupState {
        val (t, s, e, _) = prepare(text, start, end)
        val lines = run {
            val ls = lineStart(t, s)
            val le = lineEnd(t, if (e > s && t[e - 1] == '\n') e - 1 else e)
            t.substring(ls, le).split('\n').filter { it.isNotBlank() }
        }
        fun marker(l: String) = ListMarker.find(l.substring(quotePrefixLength(l)))
        val inline = InlineMark.entries.associateWith { markActiveAt(t, s, e, it) }
        return MarkupState(
            bold = inline.getValue(InlineMark.Bold),
            italic = inline.getValue(InlineMark.Italic),
            strike = inline.getValue(InlineMark.Strike),
            spoiler = inline.getValue(InlineMark.Spoiler),
            code = inline.getValue(InlineMark.Code),
            quote = lines.isNotEmpty() && lines.all { QuoteOnce.containsMatchIn(it) },
            bullets = lines.isNotEmpty() && lines.all { marker(it)?.groups?.get(2) != null },
            numbers = lines.isNotEmpty() && lines.all { marker(it)?.groups?.get(3) != null },
            codeBlock = insideFence(t, s),
            link = linkAt(t, s, e) != null,
        )
    }

    private fun markActiveAt(t: String, s0: Int, e0: Int, mark: InlineMark): Boolean {
        var s = s0
        var e = e0
        if (s != e) {
            s = skipBlank(t, s, e)
            e = trimEnd(t, s, e)
            if (s < e && detect(t, s, e, mark) != null) return true
        }
        if (detect(t, s, s, mark) != null && s == e) return true

        val ls = lineStart(t, s)
        var p = s
        if (s != e) while (p < e && t[p] == mark.ch) p++
        var i = ls
        var open = false
        var code: Int? = null
        while (i < p) {
            if (t[i] == '\\' && mark != InlineMark.Code) {
                i += 2
                continue
            }
            if (t[i] != mark.ch) {
                i++
                continue
            }
            var j = i
            while (j < lineEnd(t, ls) && t[j] == mark.ch) j++
            val len = j - i
            if (j > p) break
            when (mark) {
                InlineMark.Bold -> if (len >= 2) open = !open
                InlineMark.Italic -> if (len % 2 == 1) open = !open
                InlineMark.Strike, InlineMark.Spoiler -> if (len >= 2) open = !open
                InlineMark.Code -> if (code == null) code = len else if (code == len) code = null
            }
            i = j
        }
        return if (mark == InlineMark.Code) code != null else open
    }

    private fun insideFence(t: String, s: Int): Boolean {
        val caretLine = lineStart(t, s)
        var inside = false
        var line = 0
        while (line < caretLine) {
            val le = lineEnd(t, line)
            val l = t.substring(line, le)
            if (!inside && isFenceOpen(l)) inside = true else if (inside && isFenceClose(l)) inside = false
            line = le + 1
        }
        return inside && !isFenceClose(t.substring(caretLine, lineEnd(t, caretLine)))
    }
}

data class MarkupState(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val spoiler: Boolean = false,
    val code: Boolean = false,
    val quote: Boolean = false,
    val bullets: Boolean = false,
    val numbers: Boolean = false,
    val codeBlock: Boolean = false,
    val link: Boolean = false,
)
