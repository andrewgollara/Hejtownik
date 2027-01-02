package pl.hejtownik.android.feed

import pl.hejtownik.designsystem.text.stripInvisibleChars
import java.text.Normalizer

private val HashtagToken = Regex("""\[\\?#([\p{L}\p{N}_]+)]\([^)]*\)|\\?#([\p{L}\p{N}_]+)""")

private class RunToken(val word: String, val endsAtBlank: Boolean, val lineBreakAfter: Boolean)

private class LeadingRun(val tokens: List<RunToken>, val onlyHashtags: Boolean)

private fun isTagWord(word: String) = word.any { it.isLetter() }

private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'

private fun tagKey(name: String) = Normalizer.normalize(name.removePrefix("#"), Normalizer.Form.NFC).lowercase()

private fun leadingRun(content: String): LeadingRun? {
    val text = stripInvisibleChars(content.take(EXCERPT_SCAN_LIMIT))
    var pos = text.indexOfFirst { !it.isWhitespace() }
    if (pos < 0) return null
    val tokens = ArrayList<RunToken>()
    var onlyHashtags = false
    while (true) {
        val match = HashtagToken.matchAt(text, pos) ?: break
        val word = match.groupValues[1].ifEmpty { match.groupValues[2] }
        if (!isTagWord(word)) break
        val end = match.range.last + 1
        val glued = HashtagToken.matchAt(text, end)?.let { isTagWord(it.groupValues[1].ifEmpty { it.groupValues[2] }) } == true
        val endsAtBlank = end >= text.length || text[end].isWhitespace() || glued
        var gapEnd = end
        while (gapEnd < text.length && text[gapEnd].isWhitespace()) gapEnd++
        tokens += RunToken(word, endsAtBlank, text.substring(end, gapEnd).contains('\n'))

        if (!endsAtBlank) break
        pos = gapEnd
        if (pos >= text.length) {
            onlyHashtags = content.length <= EXCERPT_SCAN_LIMIT
            break
        }
    }
    return if (tokens.isEmpty()) null else LeadingRun(tokens, onlyHashtags)
}

private fun strippedCount(run: LeadingRun, postTags: Collection<String>): Int {
    if (run.onlyHashtags) return 0
    val own = postTags.mapTo(HashSet(), ::tagKey)
    val ownRun = run.tokens.takeWhile { it.endsAtBlank && tagKey(it.word) in own }
    return when {
        ownRun.size >= 2 -> ownRun.size
        ownRun.size == 1 && ownRun[0].lineBreakAfter -> 1
        else -> 0
    }
}

private class WordSpan(val start: Int, val end: Int)

internal fun withLeadingHashtags(derived: String, content: String, postTags: Collection<String>?): String {
    val run = leadingRun(content) ?: return derived
    val text = stripInvisibleChars(derived).trimStart()
    val spans = ArrayList<WordSpan>()
    var pos = 0
    for (token in run.tokens) {
        while (pos < text.length && text[pos].isWhitespace()) pos++
        if (pos >= text.length) break
        val start = if (text[pos] == '#') pos + 1 else pos
        val end = start + token.word.length
        if (!text.startsWith(token.word, start, ignoreCase = true) || text.getOrNull(end)?.let(::isWordChar) == true) return derived
        spans += WordSpan(start, end)
        pos = end
    }
    if (spans.isEmpty()) return derived
    val restored = StringBuilder()
    val ends = ArrayList<Int>()
    var copied = 0
    var changed = false
    for (span in spans) {
        restored.append(text, copied, span.start)
        if (restored.lastOrNull() != '#') {
            restored.append('#')
            changed = true
        }
        restored.append(text, span.start, span.end)
        ends += restored.length
        copied = span.end
    }
    restored.append(text, copied, text.length)
    val count = postTags?.let { strippedCount(run, it) } ?: 0
    if (count in 1..spans.size) {
        val rest = restored.substring(ends[count - 1]).trimStart()
        if (rest.any { it.isLetterOrDigit() }) return rest
    }
    return if (changed) restored.toString() else derived
}
