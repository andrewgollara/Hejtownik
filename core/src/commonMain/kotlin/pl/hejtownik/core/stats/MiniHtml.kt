package pl.hejtownik.core.stats

import kotlinx.coroutines.CancellationException

internal object MiniHtml {
    const val MAX_INPUT_CHARS = 2_097_152
    const val MAX_ELEMENTS = 100_000
    const val MAX_DEPTH = 256
    private const val MAX_ATTRIBUTES = 64
    private const val MAX_ATTRIBUTE_CHARS = 2_048

    private val voidTags = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "source", "track", "wbr")
    private val rawTextTags = setOf("script", "style")
    private val tableBoundary = setOf("table", "tbody", "thead", "tfoot")

    fun parse(input: String, stop: () -> Boolean = { false }): HtmlElement {
        val src = if (input.length > MAX_INPUT_CHARS) input.substring(0, MAX_INPUT_CHARS) else input
        val budget = WorkBudget(stop)
        val root = HtmlElement("#root", emptyMap(), null, 0, budget)
        var cur = root
        var count = 0
        val text = StringBuilder()
        var i = 0
        val n = src.length

        fun flush() {
            if (text.isNotEmpty()) {
                cur.children.add(decodeEntities(text.toString()))
                text.clear()
            }
        }

        fun closeNearest(name: String, stops: Set<String>): Boolean {
            var node: HtmlElement? = cur
            while (node != null && node !== root) {
                if (node.tag == name) {
                    cur = node.parent ?: root
                    return true
                }
                if (node.tag in stops) return false
                node = node.parent
            }
            return false
        }

        while (i < n) {
            budget.pulse()
            val c = src[i]
            if (c != '<') {
                var j = src.indexOf('<', i)
                if (j < 0) j = n
                text.appendRange(src, i, j)
                i = j
                continue
            }
            if (src.startsWith("<!--", i)) {
                val end = src.indexOf("-->", i + 4)
                i = if (end < 0) n else end + 3
                continue
            }
            val next = if (i + 1 < n) src[i + 1] else ' '
            if (next == '!' || next == '?') {
                val end = src.indexOf('>', i)
                i = if (end < 0) n else end + 1
                continue
            }
            if (next == '/') {
                var j = i + 2
                val nameStart = j
                while (j < n && isNameChar(src[j])) j++
                if (j == nameStart) {
                    text.append('<')
                    i++
                    continue
                }
                val name = src.substring(nameStart, j).lowercase()
                val end = src.indexOf('>', j)
                i = if (end < 0) n else end + 1
                flush()
                closeNearest(name, emptySet())
                continue
            }
            if (!next.isAsciiLetter()) {
                text.append('<')
                i++
                continue
            }

            var j = i + 1
            val nameStart = j
            while (j < n && isNameChar(src[j])) j++
            val name = src.substring(nameStart, j).lowercase()
            val attrs = LinkedHashMap<String, String>()
            var selfClosing = false
            var terminated = false
            while (j < n) {
                while (j < n && src[j].isWhitespace()) j++
                if (j >= n) break
                val ch = src[j]
                if (ch == '>') {
                    j++
                    terminated = true
                    break
                }
                if (ch == '/') {
                    if (j + 1 < n && src[j + 1] == '>') {
                        selfClosing = true
                        j += 2
                        terminated = true
                        break
                    }
                    j++
                    continue
                }
                val attrStart = j
                while (j < n && !src[j].isWhitespace() && src[j] != '=' && src[j] != '>' && src[j] != '/') j++
                if (j == attrStart) {
                    j++
                    continue
                }
                val attrName = src.substring(attrStart, j).lowercase()
                while (j < n && src[j].isWhitespace()) j++
                var value = ""
                if (j < n && src[j] == '=') {
                    j++
                    while (j < n && src[j].isWhitespace()) j++
                    if (j < n && (src[j] == '"' || src[j] == '\'')) {
                        val quote = src[j]
                        val end = src.indexOf(quote, j + 1)
                        val stop = if (end < 0) n else end
                        value = src.substring(j + 1, stop)
                        j = if (end < 0) n else end + 1
                    } else {
                        val valueStart = j
                        while (j < n && !src[j].isWhitespace() && src[j] != '>') j++
                        value = src.substring(valueStart, j)
                    }
                }
                if (attrName.isNotEmpty() && attrName !in attrs && attrs.size < MAX_ATTRIBUTES) {
                    attrs[attrName] = decodeEntities(value.take(MAX_ATTRIBUTE_CHARS))
                }
            }
            if (!terminated) {
                i = n
                break
            }
            i = j
            flush()
            when (name) {
                "td", "th" -> closeNearest("td", tableBoundary + "tr") || closeNearest("th", tableBoundary + "tr")
                "tr" -> closeNearest("tr", tableBoundary)
                "li" -> closeNearest("li", setOf("ul", "ol"))
                "option" -> closeNearest("option", setOf("select"))
                else -> Unit
            }
            if (cur.depth >= MAX_DEPTH) continue
            if (count >= MAX_ELEMENTS) {
                i = n
                break
            }
            val element = HtmlElement(name, attrs, cur, cur.depth + 1, budget)
            count++
            cur.children.add(element)
            when {
                name in voidTags || selfClosing -> Unit
                name in rawTextTags -> {
                    val end = src.indexOf("</$name", i, ignoreCase = true)
                    val stop = if (end < 0) n else end
                    element.children.add(src.substring(i, stop))
                    if (end < 0) {
                        i = n
                    } else {
                        val close = src.indexOf('>', end)
                        i = if (close < 0) n else close + 1
                    }
                }
                else -> cur = element
            }
        }
        flush()
        return root
    }

    private fun isNameChar(c: Char): Boolean = c.isAsciiLetter() || c in '0'..'9' || c == '-' || c == ':' || c == '_'

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

    private val namedEntities = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0", "ndash" to "\u2013", "mdash" to "\u2014",
        "hellip" to "\u2026", "laquo" to "\u00AB", "raquo" to "\u00BB", "lsquo" to "\u2018", "rsquo" to "\u2019", "ldquo" to "\u201C",
        "rdquo" to "\u201D", "bull" to "\u2022", "middot" to "\u00B7", "times" to "\u00D7", "minus" to "\u2212", "copy" to "\u00A9",
        "larr" to "\u2190", "rarr" to "\u2192", "thinsp" to "\u2009",
    )

    fun decodeEntities(raw: String): String {
        if (raw.indexOf('&') < 0) return raw
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != '&') {
                out.append(c)
                i++
                continue
            }

            val window = minOf(raw.length, i + 11)
            var semi = -1
            var k = i + 1
            while (k < window) {
                if (raw[k] == ';') {
                    semi = k
                    break
                }
                k++
            }
            if (semi < 0) {
                out.append(c)
                i++
                continue
            }
            val body = raw.substring(i + 1, semi)
            val decoded = when {
                body.startsWith("#x") || body.startsWith("#X") -> body.drop(2).toIntOrNull(16)?.let(::codePointToString)
                body.startsWith("#") -> body.drop(1).toIntOrNull()?.let(::codePointToString)
                else -> namedEntities[body]
            }
            if (decoded == null) {
                out.append(c)
                i++
            } else {
                out.append(decoded)
                i = semi + 1
            }
        }
        return out.toString()
    }

    private fun codePointToString(cp: Int): String? = when {
        cp <= 0 || cp > 0x10FFFF || cp in 0xD800..0xDFFF -> null
        cp < 0x10000 -> cp.toChar().toString()
        else -> {
            val v = cp - 0x10000
            charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
        }
    }
}

private const val MAX_TEXT_WALK = 8_192
private const val MAX_NODES_WALK = 4_096

internal class ParseBudgetExceeded : RuntimeException("page too expensive to read")

internal class WorkBudget(private val stop: () -> Boolean) {
    var steps = 0
        private set
    private var pulses = 0

    fun tick() {
        if (++steps > MAX_STEPS) throw ParseBudgetExceeded()
        if (steps % CHECK_EVERY == 0) checkStop()
    }

    fun pulse() {
        if (++pulses % CHECK_EVERY == 0) checkStop()
    }

    private fun checkStop() {
        if (stop()) throw CancellationException("page reading cancelled")
    }

    companion object {
        const val MAX_STEPS = 3_000_000
        const val CHECK_EVERY = 1_024
    }
}

internal class HtmlElement(
    val tag: String,
    private val attrs: Map<String, String>,
    val parent: HtmlElement?,
    val depth: Int,
    val budget: WorkBudget,
) {
    val children = ArrayList<Any>()

    fun attr(name: String): String? = attrs[name]

    fun hasClass(name: String): Boolean = attrs["class"]?.split(' ', '\t', '\n', '\r')?.any { it == name } == true

    fun hasClassContaining(part: String): Boolean = attrs["class"]?.contains(part) == true

    fun elementChildren(): List<HtmlElement> = children.filterIsInstance<HtmlElement>()

    fun elementChildren(max: Int, predicate: (HtmlElement) -> Boolean): List<HtmlElement> =
        children.asSequence().filterIsInstance<HtmlElement>().filter(predicate).take(max).toList()

    fun descendantsAndSelf(): Sequence<HtmlElement> = sequence {
        val stack = ArrayList<HtmlElement>()
        stack.add(this@HtmlElement)
        while (stack.isNotEmpty()) {
            val node = stack.removeAt(stack.lastIndex)
            budget.tick()
            yield(node)
            for (k in node.children.indices.reversed()) (node.children[k] as? HtmlElement)?.let { stack.add(it) }
        }
    }

    fun descendants(): Sequence<HtmlElement> = descendantsAndSelf().drop(1)

    fun outermost(predicate: (HtmlElement) -> Boolean): Sequence<HtmlElement> = sequence {
        val stack = ArrayList<HtmlElement>()
        for (k in children.indices.reversed()) (children[k] as? HtmlElement)?.let { stack.add(it) }
        while (stack.isNotEmpty()) {
            val node = stack.removeAt(stack.lastIndex)
            budget.tick()
            if (predicate(node)) {
                yield(node)
            } else {
                for (k in node.children.indices.reversed()) (node.children[k] as? HtmlElement)?.let { stack.add(it) }
            }
        }
    }

    fun find(predicate: (HtmlElement) -> Boolean): HtmlElement? = descendants().firstOrNull(predicate)

    fun findAll(predicate: (HtmlElement) -> Boolean): List<HtmlElement> = descendants().filter(predicate).toList()

    fun findAll(tag: String): List<HtmlElement> = findAll { it.tag == tag }

    fun depthOfDeepest(): Int = descendantsAndSelf().maxOf { it.depth }

    fun text(skip: (HtmlElement) -> Boolean = { false }): String = collapse(walk { node ->
        node.tag == "script" || node.tag == "style" || node.hasClassContaining("material-symbols") || skip(node)
    })

    fun rawText(): String {
        if (tag == "script" || tag == "style") return children.filterIsInstance<String>().joinToString("")
        return collapse(walk { false })
    }

    fun ownText(): String = collapse(children.asSequence().filterIsInstance<String>().take(64).joinToString(" "))

    private fun walk(skipElement: (HtmlElement) -> Boolean): String {
        val out = StringBuilder()
        val frames = ArrayList<HtmlElement>()
        val next = ArrayList<Int>()
        frames.add(this)
        next.add(0)
        var visited = 0
        while (frames.isNotEmpty() && out.length < MAX_TEXT_WALK && visited < MAX_NODES_WALK) {
            val top = frames.lastIndex
            val element = frames[top]
            val index = next[top]
            if (index >= element.children.size) {
                frames.removeAt(top)
                next.removeAt(top)
                continue
            }
            next[top] = index + 1
            visited++
            budget.tick()
            when (val child = element.children[index]) {
                is String -> out.appendRange(child, 0, minOf(child.length, MAX_TEXT_WALK - out.length + 1))
                is HtmlElement -> {
                    if (child.tag == "br") out.append(' ')
                    if (!skipElement(child)) {
                        frames.add(child)
                        next.add(0)
                    }
                }
            }
        }
        return out.toString()
    }

    private fun collapse(raw: String): String {
        val out = StringBuilder(raw.length)
        var space = false
        for (ch in raw) {
            val blank = ch.isWhitespace() || ch == '\u00A0' || ch == '\u202F' || ch == '\u2009'
            if (ch == '\u200B') continue
            if (blank) {
                space = true
            } else {
                if (space && out.isNotEmpty()) out.append(' ')
                space = false
                out.append(ch)
            }
        }
        return out.toString()
    }
}
