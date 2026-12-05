package pl.hejtownik.core.markup

enum class MarkupNotice {

    SpoilerPerLine,

    SpoilerTooLong,

    SpoilerHasMarker,
}

data class MarkupEdit(
    val text: String,
    val start: Int,
    val end: Int,
    val notice: MarkupNotice? = null,
    val changed: Boolean = true,
)

object MarkupLimits {
    const val COMMENT = 4_000
    const val POST = 10_000

    const val HARD_CAP = 20_000
}

object MarkupSanitizer {

    private fun isInvisible(c: Char): Boolean = c == '﻿' || c == '​' || c == '⁠'

    internal fun isBidi(c: Char): Boolean = c in '‪'..'‮' || c in '⁦'..'⁩'

    private fun isForeignControl(c: Char): Boolean = (c < ' ' && c != '\n' && c != '\t') || c == '\u007F'

    fun normalise(text: String): String {
        if (text.none { it == '\r' || isInvisible(it) || isForeignControl(it) }) return text
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\r' -> {
                    sb.append('\n')
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                }
                isInvisible(c) || isForeignControl(c) -> Unit
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    fun clamp(text: String, max: Int = MarkupLimits.HARD_CAP): String {
        val clean = normalise(text)
        if (clean.length <= max) return clean
        var cut = max
        if (cut > 0 && clean[cut - 1].isHighSurrogate()) cut--
        return clean.substring(0, cut)
    }

    fun needsCleaning(text: String, max: Int = MarkupLimits.HARD_CAP): Boolean = text.length > max || text.any { it == '\r' || isInvisible(it) || isForeignControl(it) }

    internal fun stripBidi(text: String): String = text.filterNot { isBidi(it) }

    internal fun stripInvisible(text: String): String = text.filterNot { isInvisible(it) || isBidi(it) }
}

sealed interface LinkTarget {

    data class Valid(val url: String) : LinkTarget

    data class Invalid(val reason: Reason) : LinkTarget

    enum class Reason { Empty, TooLong, Scheme, Host, UserInfo, Characters }

    companion object {
        private const val MAX_LENGTH = 2_000
        private val SchemeRegex = Regex("""^([A-Za-z][A-Za-z0-9+.\-]*):""")
        private val Label = """[\p{L}\p{N}](?:[\p{L}\p{N}\-]*[\p{L}\p{N}])?"""
        private val HostRegex = Regex("""^$Label(?:\.$Label)+$""")
        private val PortRegex = Regex("""^\d{1,5}$""")
        private val MailRegex = Regex("""^[^\s@<>()\[\]\\,;:"'`|?&=]+@[A-Za-z0-9\-]+(?:\.[A-Za-z0-9\-]+)*\.[A-Za-z]{2,}$""")

        fun validate(raw: String): LinkTarget {
            val s = MarkupSanitizer.stripInvisible(raw).trim()
            if (s.isEmpty()) return Invalid(Reason.Empty)
            if (s.length > MAX_LENGTH) return Invalid(Reason.TooLong)
            if (s.any { it.isISOControl() || (it.isWhitespace() && it != ' ') || it == ' ' || it == ' ' || it == ' ' }) return Invalid(Reason.Characters)
            val match = SchemeRegex.find(s)
            if (match == null) {
                val colon = s.indexOf(':')
                val slash = s.indexOfAny(charArrayOf('/', '?', '#'))
                if (colon >= 0 && (slash < 0 || colon < slash)) return Invalid(Reason.Scheme)
                if (s.startsWith("//") || s.startsWith("\\")) return Invalid(Reason.Host)
                return validateWeb("https://$s")
            }
            return when (match.groupValues[1].lowercase()) {
                "http", "https" -> validateWeb(s)
                "mailto" -> validateMail(s)
                else -> Invalid(Reason.Scheme)
            }
        }

        private fun validateWeb(s: String): LinkTarget {
            val scheme = if (s.startsWith("https://", ignoreCase = true)) "https://" else if (s.startsWith("http://", ignoreCase = true)) "http://" else return Invalid(Reason.Host)
            val rest = s.substring(scheme.length)
            val end = rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it }
            val authority = rest.substring(0, end)
            if ('@' in authority) return Invalid(Reason.UserInfo)
            val colon = authority.lastIndexOf(':')
            val host = if (colon >= 0) authority.substring(0, colon) else authority
            if (colon >= 0 && !PortRegex.matches(authority.substring(colon + 1))) return Invalid(Reason.Host)
            if (!HostRegex.matches(host)) return Invalid(Reason.Host)
            return Valid(scheme + authority + encode(rest.substring(end)))
        }

        private fun validateMail(s: String): LinkTarget {
            val address = s.substring("mailto:".length)
            if (!MailRegex.matches(address)) return Invalid(Reason.Host)
            return Valid("mailto:$address")
        }

        private fun encode(tail: String): String {
            val sb = StringBuilder(tail.length)
            for (c in tail) {
                when (c) {
                    ' ' -> sb.append("%20")
                    '(' -> sb.append("%28")
                    ')' -> sb.append("%29")
                    '<' -> sb.append("%3C")
                    '>' -> sb.append("%3E")
                    '"' -> sb.append("%22")
                    '[' -> sb.append("%5B")
                    ']' -> sb.append("%5D")
                    '\\' -> sb.append("%5C")
                    '`' -> sb.append("%60")
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }
    }
}

class EditHistory(
    initial: MarkupEdit,
    private val maxEntries: Int = 100,
    private val maxChars: Int = 200_000,
    private val coalesceMillis: Long = 1_000,
) {
    private val entries = ArrayList<MarkupEdit>().apply { add(initial.copy(notice = null)) }
    private var index = 0
    private var lastTypingAt = Long.MIN_VALUE

    val canUndo: Boolean get() = index > 0
    val canRedo: Boolean get() = index < entries.lastIndex
    val current: MarkupEdit get() = entries[index]

    fun commit(state: MarkupEdit, typing: Boolean = false, nowMillis: Long = 0) {
        val snap = state.copy(notice = null)
        if (snap == entries[index]) return
        while (entries.lastIndex > index) entries.removeAt(entries.lastIndex)
        val coalesce = typing && lastWasTyping && index > 0 && lastTypingAt != Long.MIN_VALUE && nowMillis - lastTypingAt <= coalesceMillis
        if (coalesce) {
            entries[index] = snap
        } else {
            entries.add(snap)
            index++
        }
        lastWasTyping = typing
        lastTypingAt = if (typing) nowMillis else Long.MIN_VALUE
        trim()
    }

    private var lastWasTyping = false

    private fun trim() {
        var total = entries.sumOf { it.text.length }
        while (entries.size > 1 && (entries.size > maxEntries || total > maxChars)) {
            total -= entries.removeAt(0).text.length
            index--
        }
        if (index < 0) index = 0
    }

    fun undo(): MarkupEdit? {
        if (!canUndo) return null
        index--
        lastTypingAt = Long.MIN_VALUE
        lastWasTyping = false
        return entries[index]
    }

    fun redo(): MarkupEdit? {
        if (!canRedo) return null
        index++
        lastTypingAt = Long.MIN_VALUE
        lastWasTyping = false
        return entries[index]
    }
}
