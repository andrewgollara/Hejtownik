package pl.hejtownik.designsystem.markdown

import java.net.URLDecoder

sealed interface HejtoLink {

    data class Mention(val username: String) : HejtoLink

    data class Tag(val tag: String) : HejtoLink

    data class Post(val slug: String) : HejtoLink

    data class External(val url: String) : HejtoLink
}

private const val HEJTO_WEB = "https://www.hejto.pl"
private val HejtoOrigin = Regex("""^https?://(www\.)?hejto\.pl(?=[/?#]|$)""", RegexOption.IGNORE_CASE)
private val HasScheme = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")
private val MentionPath = Regex("""^/uzytkownik/([^/]+)/?$""")
private val TagPath = Regex("""^/tag/([^/]+)/?$""")
private val PostPath = Regex("""^/wpis/([^/]+)/?$""")

fun classifyHejtoLink(url: String): HejtoLink {
    val absolute = toAbsolute(url.trim())
    val origin = HejtoOrigin.find(absolute) ?: return HejtoLink.External(absolute)
    val path = absolute.substring(origin.range.last + 1).substringBefore('?').substringBefore('#')
    MentionPath.find(path)?.let { return HejtoLink.Mention(decodeSegment(it.groupValues[1])) }
    TagPath.find(path)?.let { return HejtoLink.Tag(decodeSegment(it.groupValues[1])) }
    PostPath.find(path)?.let { match ->

        val slug = decodeSegment(match.groupValues[1])
        if (isPlainSlug(slug)) return HejtoLink.Post(slug)
    }
    return HejtoLink.External(absolute)
}

internal fun isPlainSlug(slug: String): Boolean =
    slug.isNotEmpty() && slug != "." && slug != ".." && slug.all { it.isLetterOrDigit() || it in "-_.~" }

private fun toAbsolute(url: String): String = when {
    url.startsWith("//") -> "https:$url"
    url.startsWith("/") -> HEJTO_WEB + url
    HasScheme.containsMatchIn(url) -> url
    else -> "$HEJTO_WEB/$url"
}

private fun decodeSegment(segment: String): String = try {

    URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
} catch (e: IllegalArgumentException) {
    segment
}
