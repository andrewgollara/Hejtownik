package pl.hejtownik.android.feed

import pl.hejtownik.core.model.PostType
import pl.hejtownik.designsystem.text.stripInvisibleChars

internal fun PostType.hasDerivedTitle(): Boolean = this == PostType.Discussion || this == PostType.Unknown

private val Whitespaces = Regex("""\s+""")

internal fun titleIsStartOfText(title: String, text: String): Boolean {
    val head = stripInvisibleChars(title).trim()
    val body = stripInvisibleChars(text.take(EXCERPT_SCAN_LIMIT)).trim()
    if (head.isEmpty() || body.isEmpty()) return false
    val match = Regex(head.split(Whitespaces).joinToString("""\s+""") { Regex.escape(it) }).matchAt(body, 0) ?: return false
    val next = body.getOrNull(match.range.last + 1) ?: return true
    return !next.isLetterOrDigit()
}

internal fun withLeadingHashRestored(derived: String, content: String): String {
    val text = stripInvisibleChars(derived).trimStart()
    if (text.isEmpty() || text.startsWith("#")) return derived
    val source = stripInvisibleChars(content.take(EXCERPT_SCAN_LIMIT)).trimStart().removePrefix("[").removePrefix("\\")
    if (!source.startsWith("#")) return derived
    val word = source.drop(1).takeWhile { it.isLetterOrDigit() || it == '_' }

    if (word.isEmpty() || word.none { it.isLetter() } || word.takeWhile { !it.isLetter() }.any { !it.isDigit() && it != '_' }) return derived
    if (!text.startsWith(word, ignoreCase = true)) return derived
    if (text.getOrNull(word.length)?.let { it.isLetterOrDigit() || it == '_' } == true) return derived
    return "#$text"
}
