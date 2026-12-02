package pl.hejtownik.core.link

internal val TrustedPreviewImageDomains: List<String> = listOf(
    "hejto.pl",
    "ytimg.com",
    "youtube.com",
    "streamable.com",
    "vimeocdn.com",
    "tiktokcdn.com",
    "tiktokcdn-eu.com",
)

fun isTrustedPreviewImage(url: String): Boolean {
    val parsed = parseWebUrl(url) ?: return false
    if (parsed.scheme != "https" || parsed.port != null) return false
    return TrustedPreviewImageDomains.any { hostMatches(parsed.host, it) }
}

private val LocalNameEndings: List<String> = listOf(
    "localhost", "local", "localdomain", "internal", "intranet", "lan", "home", "corp", "private", "arpa",
    "test", "invalid", "example", "onion", "box", "ip",

    "alt", "domain", "gateway", "workgroup", "dhcp", "ts.net", "mshome.net",
)

fun isPublicHttpsImage(url: String): Boolean {
    val parsed = parseWebUrl(url) ?: return false
    if (parsed.scheme != "https" || parsed.port != null) return false
    val labels = parsed.host.split('.')
    if (labels.size < 2 || labels.last().first() !in 'a'..'z') return false
    return LocalNameEndings.none { hostMatches(parsed.host, it) }
}

fun isHejtoHttpsUrl(url: String): Boolean {
    val parsed = parseWebUrl(url) ?: return false
    return parsed.scheme == "https" && parsed.port == null && hostMatches(parsed.host, "hejto.pl")
}
