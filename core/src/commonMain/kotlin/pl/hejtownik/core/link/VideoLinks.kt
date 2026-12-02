package pl.hejtownik.core.link

import pl.hejtownik.core.model.ContentLink

private val VideoHosts = listOf(
    "youtube.com",
    "youtu.be",
    "youtube-nocookie.com",
    "streamable.com",
    "tiktok.com",
    "vimeo.com",
)

fun isKnownVideoHost(url: String): Boolean {
    val host = parseWebUrl(url)?.host ?: return false
    return VideoHosts.any { hostMatches(host, it) }
}

fun ContentLink.isVideoLink(): Boolean = type.equals("video", ignoreCase = true) || isKnownVideoHost(url)
