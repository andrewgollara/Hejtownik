package pl.hejtownik.android.search

import pl.hejtownik.designsystem.text.cleanExcerpt

private const val MaxHits = 200

private val Whitespace = Regex("\\s+")
private val MarkdownLink = Regex("!?\\[([^\\]]*)]\\((?:[^()]|\\([^()]*\\))*\\)")
private val LineHeading = Regex("(?m)^\\s{0,3}(#{1,6}|>)\\s+")
private val EmphasisMarks = Regex("[*~`]+")

fun highlightRanges(text: String, query: String): List<IntRange> {
    val terms = query.trim().split(Whitespace).filter { it.isNotEmpty() }.distinct()
    if (terms.isEmpty() || text.isEmpty()) return emptyList()
    val hits = ArrayList<IntRange>()
    for (term in terms) {
        var from = 0
        while (from <= text.length - term.length && hits.size < MaxHits) {
            val at = text.indexOf(term, from, ignoreCase = true)
            if (at < 0) break
            hits += at until at + term.length
            from = at + 1
        }
    }
    hits.sortBy { it.first }
    val merged = ArrayList<IntRange>()
    for (hit in hits) {
        val last = merged.lastOrNull()
        if (last != null && hit.first <= last.last + 1) {
            if (hit.last > last.last) merged[merged.lastIndex] = last.first..hit.last
        } else {
            merged += hit
        }
    }
    return merged
}

fun snippetAround(text: String, query: String, maxChars: Int): String {
    if (text.length <= maxChars) return text
    val first = highlightRanges(text, query).firstOrNull()
    var start = if (first == null) 0 else (first.first - maxChars / 4).coerceAtLeast(0)
    if (start > 0 && text[start].isLowSurrogate()) start++
    var end = (start + maxChars).coerceAtMost(text.length)
    if (end < text.length && end > start && text[end - 1].isHighSurrogate()) end--
    val head = if (start > 0) "…" else ""
    val tail = if (end < text.length) "…" else ""
    return head + text.substring(start, end) + tail
}

fun plainExcerpt(markdown: String): String = cleanExcerpt(markdown)
    .replace(MarkdownLink, "$1")
    .replace(LineHeading, "")
    .replace(EmphasisMarks, "")
    .replace(Whitespace, " ")
    .trim()
