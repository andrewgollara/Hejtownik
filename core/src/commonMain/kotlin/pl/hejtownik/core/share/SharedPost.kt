package pl.hejtownik.core.share

import pl.hejtownik.core.link.parseWebUrl
import pl.hejtownik.core.markup.MarkupLimits
import pl.hejtownik.core.markup.MarkupSanitizer
import pl.hejtownik.core.repo.NewPoll

sealed interface SharedPost {
    class Text(val text: String) : SharedPost {
        override fun equals(other: Any?) = other is Text && other.text == text
        override fun hashCode() = text.hashCode()
        override fun toString() = "SharedPost.Text"
    }

    class Link(val link: String, val title: String) : SharedPost {
        override fun equals(other: Any?) = other is Link && other.link == link && other.title == title
        override fun hashCode() = link.hashCode() * 31 + title.hashCode()
        override fun toString() = "SharedPost.Link"
    }
}

object SharedPostParser {
    const val MAX_TEXT: Int = MarkupLimits.POST
    const val MAX_LINK: Int = 2_000
    const val MAX_TITLE: Int = 140

    private const val MAX_INPUT = MarkupLimits.HARD_CAP * 2
    private const val HTTPS = "https://"

    fun parse(text: String?, subject: String?): SharedPost? {
        val body = text?.let(::cleanBody)?.takeIf { it.isNotEmpty() } ?: return null
        val link = body.takeIf(::isOneHttpsAddress)
        if (link == null) return SharedPost.Text(body)
        return SharedPost.Link(link = link, title = cleanTitle(subject, link))
    }

    private fun cleanBody(raw: String): String {
        val cleaned = MarkupSanitizer.normalise(MarkupSanitizer.stripBidi(raw.take(MAX_INPUT)))
        val visible = cleaned.filterNot { it in C1_CONTROLS }
        return NewPoll.cut(visible.trim(), MAX_TEXT).trim()
    }

    private fun cleanTitle(raw: String?, link: String): String {
        if (raw == null) return ""
        val line = NewPoll.cleanText(raw.take(MAX_INPUT).filterNot { it in C1_CONTROLS }).replace(WHITESPACE_RUN, " ")
        val title = NewPoll.cut(line, MAX_TITLE).trim()
        return if (title.equals(link, ignoreCase = true)) "" else title
    }

    private fun isOneHttpsAddress(text: String): Boolean {
        if (text.length > MAX_LINK || !text.startsWith(HTTPS, ignoreCase = true)) return false
        val url = parseWebUrl(text) ?: return false
        return url.host.contains('.')
    }

    private val C1_CONTROLS = '\u0080'..'\u009F'
    private val WHITESPACE_RUN = Regex("\\s+")
}
