package pl.hejtownik.core.link

enum class EmbedProvider(internal val navigationHosts: List<String>, internal val navigationPathPrefix: String, val aspectRatio: Float) {
    YouTube(listOf("youtube-nocookie.com"), "/embed/", 16f / 9f),
    Streamable(listOf("streamable.com"), "/e/", 16f / 9f),
    TikTok(listOf("tiktok.com"), "/embed/", 9f / 16f),
    Vimeo(listOf("player.vimeo.com"), "/video/", 16f / 9f),
}

class EmbedSpec internal constructor(val provider: EmbedProvider, val embedUrl: String) {

    fun allowsNavigationTo(url: String): Boolean {
        val parsed = parseWebUrl(url) ?: return false
        return parsed.scheme == "https" && parsed.port == null &&
            provider.navigationHosts.any { hostMatches(parsed.host, it) } &&
            parsed.path.startsWith(provider.navigationPathPrefix) &&
            hasPlainPath(parsed.path)
    }

    override fun equals(other: Any?): Boolean = other is EmbedSpec && other.provider == provider && other.embedUrl == embedUrl

    override fun hashCode(): Int = 31 * provider.hashCode() + embedUrl.hashCode()

    override fun toString(): String = "EmbedSpec($provider, $embedUrl)"
}

private const val YOUTUBE_EMBED = "https://www.youtube-nocookie.com/embed/"
private const val STREAMABLE_EMBED = "https://streamable.com/e/"
private const val TIKTOK_EMBED = "https://www.tiktok.com/embed/v2/"
private const val VIMEO_EMBED = "https://player.vimeo.com/video/"

private const val YOUTUBE_ID_LENGTH = 11
private val StreamableIdLength = 5..6

private val StreamablePages = setOf("about", "abuse", "create", "legal", "login", "logout", "plans", "press", "search", "share", "signin", "signup", "terms", "tools", "upload", "videos")
private val TikTokIdLength = 10..25
private val VimeoIdLength = 3..12
private val TikTokUserLength = 1..24

fun embedSpecOrNull(url: String): EmbedSpec? {
    val parsed = parseWebUrl(url) ?: return null
    if (parsed.scheme != "https" || parsed.port != null || parsed.fragment != null) return null
    if (!hasPlainPath(parsed.path)) return null
    val segments = pathSegments(parsed.path) ?: return null
    val host = parsed.host
    return when {
        host == "player.vimeo.com" -> vimeoPlayer(segments)
        hostMatches(host, "youtu.be") -> youtubeShortLink(segments)
        hostMatches(host, "youtube.com") -> youtube(segments, parsed.query)
        hostMatches(host, "streamable.com") -> streamable(segments)
        hostMatches(host, "tiktok.com") -> tiktok(segments)
        hostMatches(host, "vimeo.com") -> vimeo(segments)
        else -> null
    }
}

private fun youtubeShortLink(segments: List<String>): EmbedSpec? {
    val id = segments.singleOrNull()?.takeIf(::isYoutubeId) ?: return null
    return EmbedSpec(EmbedProvider.YouTube, YOUTUBE_EMBED + id)
}

private fun youtube(segments: List<String>, query: String?): EmbedSpec? {
    val id = when {
        segments == listOf("watch") -> singleQueryValue(query, "v")
        segments.size == 2 && segments[0] == "shorts" -> segments[1]
        else -> null
    }?.takeIf(::isYoutubeId) ?: return null
    return EmbedSpec(EmbedProvider.YouTube, YOUTUBE_EMBED + id)
}

private fun streamable(segments: List<String>): EmbedSpec? {
    val id = when {
        segments.size == 1 -> segments[0]
        segments.size == 2 && segments[0] == "e" -> segments[1]
        else -> null
    }?.takeIf { it.length in StreamableIdLength && it.all(::isLowerLetterOrDigit) && it !in StreamablePages } ?: return null
    return EmbedSpec(EmbedProvider.Streamable, STREAMABLE_EMBED + id)
}

private fun tiktok(segments: List<String>): EmbedSpec? {
    if (segments.size != 3 || segments[1] != "video") return null
    val user = segments[0]
    if (!user.startsWith("@") || user.length - 1 !in TikTokUserLength) return null
    if (!user.drop(1).all { isAsciiLetterOrDigit(it) || it == '.' || it == '_' }) return null
    val id = segments[2].takeIf { it.length in TikTokIdLength && it.all { c -> c in '0'..'9' } } ?: return null
    return EmbedSpec(EmbedProvider.TikTok, TIKTOK_EMBED + id)
}

private fun vimeo(segments: List<String>): EmbedSpec? {
    val id = segments.singleOrNull()?.takeIf(::isVimeoId) ?: return null
    return EmbedSpec(EmbedProvider.Vimeo, VIMEO_EMBED + id)
}

private fun vimeoPlayer(segments: List<String>): EmbedSpec? {
    if (segments.size != 2 || segments[0] != "video") return null
    val id = segments[1].takeIf(::isVimeoId) ?: return null
    return EmbedSpec(EmbedProvider.Vimeo, VIMEO_EMBED + id)
}

private fun hasPlainPath(path: String): Boolean = '%' !in path && path.split('/').none { it == "." || it == ".." }

private fun pathSegments(path: String): List<String>? {
    if (!path.startsWith("/")) return null
    val segments = path.substring(1).split('/')
    return segments.takeIf { list -> list.none { it.isEmpty() } }
}

private fun singleQueryValue(query: String?, name: String): String? {
    if (query == null) return null
    val values = query.split('&').mapNotNull { pair ->
        val eq = pair.indexOf('=')
        if (eq > 0 && pair.substring(0, eq) == name) pair.substring(eq + 1) else null
    }
    return values.singleOrNull()
}

private fun isYoutubeId(id: String): Boolean = id.length == YOUTUBE_ID_LENGTH && id.all { isAsciiLetterOrDigit(it) || it == '_' || it == '-' }

private fun isVimeoId(id: String): Boolean = id.length in VimeoIdLength && id.all { it in '0'..'9' }

private fun isLowerLetterOrDigit(c: Char): Boolean = c in 'a'..'z' || c in '0'..'9'

private fun isAsciiLetterOrDigit(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'
