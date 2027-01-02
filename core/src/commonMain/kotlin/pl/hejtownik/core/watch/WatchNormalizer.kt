package pl.hejtownik.core.watch

import pl.hejtownik.core.words.WordFolding

internal class FoldedText(val chars: CharArray, val start: IntArray, val end: IntArray, val length: Int, val consumed: Int = 0) {
    fun substring(from: Int, to: Int): String = chars.concatToString(from, to)
}

internal class Position(val start: Int, val end: Int, val raw: String, val leet: String?)

internal class Cand(val text: String, val start: Int, val end: Int, val pos: Int)

internal class Ops(var n: Long = 0)

internal class Link(val host: String, val start: Int, val end: Int)

internal class ContentMarks(val excluded: List<IntRange>, val links: List<Link>)

internal object WatchNormalizer {

    const val BARRIER = '\u0001'
    private const val MAX_JOIN = 64

    private val latin: Map<Char, String> = buildMap {
        fun put(chars: String, plain: String) = chars.forEach { put(it, plain); put(it.uppercaseChar(), plain) }
        put("àáâãäåāăǎ", "a")
        put("çĉċč", "c")
        put("ďđ", "d")
        put("èéêëēĕėěȩ", "e")
        put("ĝğġģ", "g")
        put("ĥħ", "h")
        put("ìíîïĩīĭįıǐ", "i")
        put("ĵ", "j")
        put("ķ", "k")
        put("ĺļľŀ", "l")
        put("ñņň", "n")
        put("òôõöøōŏőǒ", "o")
        put("ŕŗř", "r")
        put("ŝşš", "s")
        put("ţťŧ", "t")
        put("ùúûüũūŭůűųǔ", "u")
        put("ŵ", "w")
        put("ýÿŷ", "y")
        put("ž", "z")
        put("æ", "ae")
        put("œ", "oe")
        put("ß", "ss")
        put('ſ', "s")
    }

    fun fold(source: String, excluded: List<IntRange> = emptyList(), barrierAt: Int = -1, maxChars: Int = Int.MAX_VALUE): FoldedText {
        var chars = CharArray(source.length + 2)
        var start = IntArray(chars.size)
        var end = IntArray(chars.size)
        var n = 0

        fun emit(c: Char, from: Int, to: Int) {
            if (n == chars.size) {
                val size = n * 2
                chars = chars.copyOf(size)
                start = start.copyOf(size)
                end = end.copyOf(size)
            }
            chars[n] = c
            start[n] = from
            end[n] = to
            n++
        }

        fun emitFolded(c: Char, from: Int, to: Int) {
            when {
                c in 'a'..'z' || c in '0'..'9' -> emit(c, from, to)
                c in 'A'..'Z' -> emit(c + 32, from, to)
                c.code < 0x80 -> emit(c, from, to)
                else -> {
                    val folded = WordFolding.fold(c.toString())
                    if (folded.isEmpty()) {
                        if (n > 0 && end[n - 1] == from) end[n - 1] = to
                    } else {
                        folded.forEach { emit(it, from, to) }
                    }
                }
            }
        }

        var i = 0
        var r = 0
        val size = source.length
        while (i < size && n < maxChars) {
            if (i == barrierAt) emit(BARRIER, i, i)
            if (r < excluded.size && excluded[r].first <= i) {
                var coverTo = -1
                while (r < excluded.size && excluded[r].first <= i) {
                    coverTo = maxOf(coverTo, excluded[r].last + 1)
                    r++
                }
                if (coverTo > i) {
                    emit(BARRIER, i, coverTo)
                    i = coverTo
                    continue
                }
            }
            val c = source[i]
            var cp = c.code
            var width = 1
            if (c.isHighSurrogate() && i + 1 < size && source[i + 1].isLowSurrogate()) {
                cp = 0x10000 + ((c.code - 0xD800) shl 10) + (source[i + 1].code - 0xDC00)
                width = 2
            }
            if (cp < 0x80) {

                if (cp >= 0x20 && cp != 0x7F || cp == 0x09 || cp == 0x0A || cp == 0x0B || cp == 0x0C || cp == 0x0D) emitFolded(c, i, i + 1)
            } else if (isInvisible(cp) || (width == 1 && isDroppedCategory(c))) {


                if (width == 1 && c.category != CharCategory.FORMAT && n > 0 && end[n - 1] == i) end[n - 1] = i + 1
            } else {
                val mapped = compat(cp)
                if (mapped != null) {
                    mapped.forEach { emitFolded(it, i, i + width) }
                } else {
                    for (k in 0 until width) emitFolded(source[i + k], i, i + width)
                }
            }
            i += width
        }
        unmixScripts(chars, n)
        return FoldedText(chars, start, end, n, i)
    }

    private fun isDroppedCategory(c: Char): Boolean {
        if (c.code in 0x80..0x9F) return c.code != 0x85
        return when (c.category) {
            CharCategory.NON_SPACING_MARK, CharCategory.ENCLOSING_MARK, CharCategory.FORMAT -> true
            else -> false
        }
    }

    private fun lookalike(c: Char): Char? = when (c) {
        '\u0430' -> 'a'
        '\u0432' -> 'b'
        '\u0435', '\u0451' -> 'e'
        '\u043A' -> 'k'
        '\u043C' -> 'm'
        '\u043D', '\u04BB' -> 'h'
        '\u043E' -> 'o'
        '\u0440' -> 'p'
        '\u0441' -> 'c'
        '\u0442' -> 't'
        '\u0443' -> 'y'
        '\u0445' -> 'x'
        '\u0456', '\u0457' -> 'i'
        '\u0458' -> 'j'
        '\u0455' -> 's'
        '\u0501' -> 'd'
        '\u051B' -> 'q'
        '\u051D' -> 'w'
        '\u03B1' -> 'a'
        '\u03BF' -> 'o'
        '\u03BD' -> 'v'
        '\u03C1' -> 'p'
        '\u03B9' -> 'i'
        '\u03BA' -> 'k'
        '\u03C5' -> 'u'
        '\u03C7' -> 'x'
        '\u03C9' -> 'w'
        '\u03B7' -> 'n'
        '\u03C4' -> 't'
        else -> null
    }

    private fun unmixScripts(chars: CharArray, n: Int) {
        var i = 0
        while (i < n) {
            if (!chars[i].isLetterOrDigit()) {
                i++
                continue
            }
            var j = i
            var latinLetter = false
            var other = false
            while (j < n && chars[j].isLetterOrDigit()) {
                val c = chars[j]
                if (c in 'a'..'z') latinLetter = true else if (c.code >= 0x370 && lookalike(c) != null) other = true
                j++
            }
            if (latinLetter && other) {
                for (k in i until j) lookalike(chars[k])?.let { chars[k] = it }
            }
            i = j
        }
    }

    fun tokens(text: String): List<String> {
        val ft = fold(text)
        return positions(ft).map { it.raw }
    }

    fun normalize(text: String): String = tokens(text).joinToString(" ")

    private fun isInvisible(cp: Int): Boolean =
        cp == 0xAD || cp == 0x061C || cp in 0x115F..0x1160 || cp in 0x17B4..0x17B5 || cp in 0x180B..0x180F || cp in 0x200B..0x200F ||
            cp in 0x202A..0x202E || cp in 0x2060..0x206F || cp == 0x3164 || cp in 0xFE00..0xFE0F || cp == 0xFEFF || cp == 0xFFA0 ||
            cp in 0xFFF0..0xFFFB || cp in 0x1BCA0..0x1BCA3 || cp in 0x1D173..0x1D17A || cp in 0xE0000..0xE0FFF ||
            cp == 0x110BD || cp == 0x110CD || cp in 0x13430..0x1343F ||

            cp in 0x1D165..0x1D169 || cp in 0x1D16D..0x1D172 || cp in 0x1D17B..0x1D182 || cp in 0x1D185..0x1D18B || cp in 0x1D1AA..0x1D1AD

    fun isBidiControl(c: Char): Boolean = c.code in 0x202A..0x202E || c.code in 0x2066..0x2069 || c.code == 0x200E || c.code == 0x200F || c.code == 0x061C

    fun withoutBidi(text: String): String = if (text.none { isBidiControl(it) }) text else buildString(text.length) {
        for (c in text) append(if (isBidiControl(c)) ' ' else c)
    }

    fun displayText(text: CharSequence): String = buildString(text.length) {
        for (c in text) append(if (c.isWhitespace() || isBidiControl(c)) ' ' else c)
    }

    private fun compat(cp: Int): String? {
        when {
            cp in 0xFF01..0xFF5E -> return (cp - 0xFEE0).toChar().toString()
            cp == 0x3000 || cp == 0xA0 || cp in 0x2000..0x200A || cp == 0x202F || cp == 0x205F -> return " "
            cp in 0x1D400..0x1D6A3 -> {
                val i = (cp - 0x1D400) % 52
                return (if (i < 26) 'A' + i else 'a' + (i - 26)).toString()
            }
            cp in 0x1D7CE..0x1D7FF -> return ('0' + (cp - 0x1D7CE) % 10).toString()
            cp in 0x24B6..0x24CF -> return ('A' + (cp - 0x24B6)).toString()
            cp in 0x24D0..0x24E9 -> return ('a' + (cp - 0x24D0)).toString()
            cp in 0x2460..0x2468 -> return ('1' + (cp - 0x2460)).toString()
            cp in 0xFB00..0xFB04 -> return listOf("ff", "fi", "fl", "ffi", "ffl")[cp - 0xFB00]
            cp in 0x1F130..0x1F149 -> return ('A' + (cp - 0x1F130)).toString()
            cp in 0x1F150..0x1F169 -> return ('A' + (cp - 0x1F150)).toString()
            cp in 0x1F170..0x1F189 -> return ('A' + (cp - 0x1F170)).toString()
            cp in 0x1F1E6..0x1F1FF -> return ('a' + (cp - 0x1F1E6)).toString()
            cp in 0x2080..0x2089 -> return ('0' + (cp - 0x2080)).toString()
            cp in 0x2074..0x2079 -> return ('4' + (cp - 0x2074)).toString()
            cp == 0x2070 -> return "0"
            cp == 0x2071 -> return "i"
            cp == 0x207F -> return "n"
            cp == 0x1E9E -> return "ss"
            cp == 0x0130 -> return "i"
            cp == 0x03C2 -> return "\u03C3"
            cp == 0x0251 -> return "a"
            cp == 0x0261 -> return "g"
            cp == 0xB2 -> return "2"
            cp == 0xB3 -> return "3"
            cp == 0xB9 -> return "1"
        }
        return if (cp <= 0xFFFF) latin[cp.toChar()] else null
    }

    fun positions(ft: FoldedText): List<Position> {
        val out = ArrayList<Position>()
        var i = 0
        while (i < ft.length) {
            if (!ft.chars[i].isLetterOrDigit()) {
                i++
                continue
            }
            var j = i
            var letters = false
            var digits = false
            while (j < ft.length && ft.chars[j].isLetterOrDigit()) {
                if (ft.chars[j].isLetter()) letters = true else digits = true
                j++
            }
            val raw = ft.substring(i, j)
            val leet = if (letters && digits) leet(raw) else null
            out += Position(i, j, raw, leet?.takeIf { it != raw })
            i = j
        }
        return out
    }

    fun leet(text: String): String {
        val b = StringBuilder(text.length)
        for (c in text) {
            b.append(
                when (c) {
                    '0' -> 'o'
                    '1' -> 'i'
                    '3' -> 'e'
                    '4' -> 'a'
                    '5' -> 's'
                    '7' -> 't'
                    '@' -> 'a'
                    '$' -> 's'
                    else -> c
                },
            )
        }
        return b.toString()
    }

    fun symbolRuns(ft: FoldedText): List<Cand> {
        val out = ArrayList<Cand>()
        var i = 0
        while (i < ft.length) {
            if (!isLeetChar(ft.chars[i])) {
                i++
                continue
            }
            var j = i
            var symbol = false
            var letter = false
            while (j < ft.length && isLeetChar(ft.chars[j])) {
                val c = ft.chars[j]
                if (c == '@' || c == '$') symbol = true
                if (c.isLetter()) letter = true
                j++
            }
            if (symbol && letter && j - i <= MAX_JOIN) out += Cand(leet(ft.substring(i, j)), i, j, -1)
            i = j
        }
        return out
    }

    private fun isLeetChar(c: Char) = c.isLetterOrDigit() || c == '@' || c == '$'

    fun joined(ft: FoldedText, positions: List<Position>, maxWindow: Int = MAX_JOIN, collapsing: Boolean = false): List<Cand> {
        val out = ArrayList<Cand>()
        val window = minOf(maxWindow, MAX_JOIN)
        var i = 0
        while (i < positions.size) {
            var j = i
            while (j + 1 < positions.size && gapIs(ft, positions[j].end, positions[j + 1].start, 1, JOIN_DOTS)) j++
            if (j > i) {
                addJoin(ft, positions, i, j, out)
                addWindows(positions, i, j, 2, window, collapsing, out)
            }
            i = j + 1
        }
        i = 0
        while (i < positions.size) {
            if (!isSingleLetter(positions[i])) {
                i++
                continue
            }
            var j = i
            while (j + 1 < positions.size && isSingleLetter(positions[j + 1]) &&
                gapIs(ft, positions[j].end, positions[j + 1].start, 3, JOIN_SPACES)
            ) {
                j++
            }
            if (j - i + 1 >= 4) {
                addJoin(ft, positions, i, j, out)
                addWindows(positions, i, j, 4, window, collapsing, out)
            }
            i = j + 1
        }
        return out
    }

    private const val JOIN_DOTS = ".-_*\u2010\u2011\u2012\u2013\u2014\u2212\u00B7\u2022~"
    private const val JOIN_SPACES = " .-_*\t\r\n\u2010\u2011\u2012\u2013\u2014\u2212\u00B7\u2022~"

    private fun addWindows(positions: List<Position>, from: Int, to: Int, minTokens: Int, maxLen: Int, collapsing: Boolean, out: MutableList<Cand>) {
        val b = StringBuilder()
        for (s in from..to) {
            b.setLength(0)
            var raw = 0
            var runChar = '\u0000'
            var runLen = 0
            var letter = false
            var pending: String? = null
            var pendingEnd = -1
            var pendingLetter = false
            fun flush() {
                val text = pending ?: return
                val e = pendingEnd
                pending = null
                if (e - s + 1 >= minTokens && pendingLetter && !(s == from && e == to)) out += Cand(text, positions[s].start, positions[e].end, -1)
            }
            for (e in s..to) {
                val token = positions[e].raw
                if (raw + token.length > MAX_JOIN) break
                var changed = false
                for (c in token) {
                    if (c == runChar) runLen++ else {
                        runChar = c
                        runLen = 1
                    }
                    if (collapsing && runLen >= 3 && c.isLetter()) {
                        if (runLen == 3) {
                            b.setLength(b.length - 1)
                            changed = true
                        }
                    } else {
                        b.append(c)
                        changed = true
                    }
                }
                if (b.length > maxLen) break
                raw += token.length
                if (!letter && token.any { it.isLetter() }) letter = true
                if (changed || pending == null) {
                    flush()
                    pending = b.toString()
                    pendingLetter = letter
                }
                pendingEnd = e
            }
            flush()
        }
    }

    private fun isSingleLetter(p: Position) = p.end - p.start == 1 && p.raw[0].isLetter()

    private fun gapIs(ft: FoldedText, from: Int, to: Int, maxLen: Int, allowed: String): Boolean {
        if (to - from < 1 || to - from > maxLen) return false
        for (k in from until to) if (ft.chars[k] !in allowed) return false
        return true
    }

    private fun addJoin(ft: FoldedText, positions: List<Position>, from: Int, to: Int, out: MutableList<Cand>) {
        val b = StringBuilder()
        var letter = false
        for (k in from..to) {
            b.append(positions[k].raw)
            if (positions[k].raw.any { it.isLetter() }) letter = true
        }
        if (letter && b.length <= MAX_JOIN) out += Cand(b.toString(), positions[from].start, positions[to].end, -1)
    }

    fun maskRuns(ft: FoldedText): List<Cand> {
        val out = ArrayList<Cand>()
        var i = 0
        while (i < ft.length) {
            if (!isMaskChar(ft.chars[i]) && !ft.chars[i].isLetterOrDigit()) {
                i++
                continue
            }
            var j = i
            var masks = 0
            var letters = 0
            while (j < ft.length && (ft.chars[j].isLetterOrDigit() || isMaskChar(ft.chars[j]))) {
                if (isMaskChar(ft.chars[j])) masks++ else if (ft.chars[j].isLetter()) letters++
                j++
            }
            var from = i
            while (from < j && ft.chars[from] == '#') {
                from++
                masks--
            }
            if (masks > 0 && letters >= 2 && j - from <= MAX_JOIN) out += Cand(ft.substring(from, j), from, j, -1)
            i = j
        }
        return out
    }

    fun isMaskChar(c: Char) = c == '*' || c == '#' || c == '•' || c == '_'

    fun collapse(text: String): String {
        var i = 0
        var out: StringBuilder? = null
        while (i < text.length) {
            var j = i
            while (j < text.length && text[j] == text[i]) j++
            val run = j - i
            if (run >= 3 && text[i].isLetter()) {
                if (out == null) out = StringBuilder().append(text, 0, i)
                out.append(text[i])
            } else if (out != null) {
                out.append(text, i, j)
            }
            i = j
        }
        return out?.toString() ?: text
    }

    private fun isLineBreak(c: Char) = c == '\n' || c == '\r' || c == '\u0085' || c == '\u2028' || c == '\u2029'

    fun scanContent(source: String, ops: Ops? = null, noQuoteBefore: Int = 0): ContentMarks {
        ops?.let { it.n += source.length }
        val excluded = ArrayList<IntRange>()
        val links = ArrayList<Link>()
        var lineStart = 0
        while (lineStart <= source.length) {
            var lineEnd = lineStart
            while (lineEnd < source.length && !isLineBreak(source[lineEnd])) lineEnd++
            var first = lineStart
            while (first < lineEnd && (source[first] == ' ' || source[first] == '\t')) first++


            val opensAQuote = lineStart >= noQuoteBefore && (lineStart == 0 || lineStart == noQuoteBefore || source[lineStart - 1] == '\n')
            if (first < lineEnd && source[first] == '>' && opensAQuote) {
                if (lineEnd > lineStart) excluded += lineStart until lineEnd
            } else {
                scanLine(source, lineStart, lineEnd, excluded, links, ops)
            }
            lineStart = lineEnd + 1
        }
        excluded.sortBy { it.first }
        return ContentMarks(excluded, links)
    }

    private fun scanLine(source: String, from: Int, to: Int, excluded: MutableList<IntRange>, links: MutableList<Link>, ops: Ops?) {
        var i = from
        while (i < to) {
            if (source[i].isWhitespace()) {
                i++
                continue
            }
            var j = i
            while (j < to && !source[j].isWhitespace()) j++
            scanChunk(source, i, j, excluded, links, ops)
            i = j
        }
    }

    private fun startsLink(source: String, k: Int, from: Int): Boolean =
        source.regionMatches(k, "http://", 0, 7, ignoreCase = true) || source.regionMatches(k, "https://", 0, 8, ignoreCase = true) ||
            (source.regionMatches(k, "www.", 0, 4, ignoreCase = true) && (k == from || !source[k - 1].isLetterOrDigit()))

    private fun startsScheme(source: String, k: Int): Boolean =
        source.regionMatches(k, "http://", 0, 7, ignoreCase = true) || source.regionMatches(k, "https://", 0, 8, ignoreCase = true)

    private fun has(source: String, c: Char, from: Int, to: Int): Boolean {
        for (i in from until to) if (source[i] == c) return true
        return false
    }

    private fun scanChunk(source: String, from: Int, to: Int, excluded: MutableList<IntRange>, links: MutableList<Link>, ops: Ops?) {
        ops?.let { it.n += to - from }
        val urls = ArrayList<IntRange>(1)
        var nextDelimiter: IntArray? = null
        var lastAt: IntArray? = null
        var userHostAt = -1
        var userHostTo = -1
        var userHost: String? = null
        var k = from
        while (k < to) {
            if (!startsLink(source, k, from)) {
                k++
                continue
            }
            var j = k + 1
            while (j < to && source[j] !in ")]>\"|," && !startsScheme(source, j)) j++
            var urlTo = j
            while (urlTo > k && source[urlTo - 1] in ".,;:!?)]}>\"'") urlTo--
            val range = k until maxOf(urlTo, k + 1)
            excluded += range
            urls += range
            var authFrom = k
            if (source.regionMatches(k, "https://", 0, 8, ignoreCase = true)) authFrom += 8 else if (source.regionMatches(k, "http://", 0, 7, ignoreCase = true)) authFrom += 7
            if (nextDelimiter == null) {
                nextDelimiter = IntArray(to - from + 1)
                lastAt = IntArray(to - from + 1)
                nextDelimiter[to - from] = to
                lastAt[to - from] = -1
                for (i in to - 1 downTo from) {
                    val c = source[i]
                    val d = i - from
                    if (c == '/' || c == '\\' || c == '?' || c == '#') {
                        nextDelimiter[d] = i
                        lastAt[d] = -1
                    } else {
                        nextDelimiter[d] = nextDelimiter[d + 1]
                        lastAt[d] = if (lastAt[d + 1] >= 0) lastAt[d + 1] else if (c == '@') i else -1
                    }
                }
                ops?.let { it.n += to - from }
            }
            var authTo = nextDelimiter[authFrom - from]
            val at = lastAt!![authFrom - from]
            if (authTo == to) while (authTo > authFrom && source[authTo - 1] in ".,;:!?)]}>\"'") authTo--
            ops?.let { it.n += (urlTo - k) + 1 }
            val cutHost = domainOf(source.substring(k, urlTo))
            cutHost?.let { links += Link(it, k, urlTo) }
            if (at in authFrom until authTo) {


                if (at != userHostAt || authTo != userHostTo) {
                    userHostAt = at
                    userHostTo = authTo
                    userHost = domainOf(source.substring(at + 1, authTo), MAX_HOST_PART)
                    ops?.let { it.n += authTo - at }
                }
                userHost?.takeIf { it != cutHost }?.let { links += Link(it, k, authTo) }
            }
            k = j
        }
        if (urls.isEmpty()) {
            var a = from
            var b = to
            while (a < b && source[a] in "([{<\"'") a++
            while (b > a && source[b - 1] in ".,;:!?)]}>\"'") b--
            if (b - a >= 4 && has(source, '.', a, b) && !has(source, '@', a, b)) {
                domainOf(source.substring(a, b))?.let { links += Link(it, a, b) }
            }
        }
        var m = from
        var u = 0
        while (m < to) {
            while (u < urls.size && urls[u].last < m) u++
            if (u < urls.size && m in urls[u]) {
                m = urls[u].last + 1
                continue
            }
            if (source[m] == '@' && (m == from || !source[m - 1].isLetterOrDigit()) && m + 1 < to && isUserChar(source[m + 1])) {
                var e = m + 1
                while (e < to && isUserChar(source[e])) e++
                excluded += m until e
                m = e
                continue
            }
            m++
        }
    }

    private const val MAX_HOST_PART = 260

    private fun isUserChar(c: Char) = c.isLetterOrDigit() || c == '_' || c == '-'

    fun domainOf(text: String, maxVisible: Int = Int.MAX_VALUE): String? {
        var s = fold(text.trim(), maxChars = maxVisible).let { it.substring(0, minOf(it.length, maxVisible)) }
        for (scheme in listOf("https://", "http://")) if (s.startsWith(scheme)) s = s.substring(scheme.length)
        val end = s.indexOfAny(charArrayOf('/', '\\', '?', '#'))
        if (end >= 0) s = s.substring(0, end)
        val at = s.lastIndexOf('@')
        if (at >= 0) s = s.substring(at + 1)
        val port = s.indexOf(':')
        if (port >= 0) s = s.substring(0, port)
        while (s.endsWith(".")) s = s.dropLast(1)
        if (s.startsWith("www.")) s = s.substring(4)
        if (s.isEmpty() || s.length > 253) return null
        val labels = s.split('.')
        if (labels.size < 2) return null
        for (label in labels) {
            if (label.isEmpty() || label.length > 63 || label.startsWith("-") || label.endsWith("-")) return null
            if (!label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) return null
        }
        val tld = labels.last()
        if (tld.length < 2 || tld.length > 24 || !tld.all { it in 'a'..'z' }) return null
        return s
    }
}
