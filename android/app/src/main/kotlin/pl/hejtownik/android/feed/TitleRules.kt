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

internal fun withLeadingHashRestored(derived: String, content: String): String = withLeadingHashtags(derived, content, null)
