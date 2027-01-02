package pl.hejtownik.android.media

import pl.hejtownik.android.feed.clipExcerpt
import pl.hejtownik.android.feed.hostOf
import pl.hejtownik.android.feed.httpsOrNull
import pl.hejtownik.core.link.isHejtoHttpsUrl
import pl.hejtownik.core.link.isPublicHttpsImage
import pl.hejtownik.core.link.isTrustedPreviewImage
import pl.hejtownik.core.link.embedSpecOrNull
import pl.hejtownik.core.link.isVideoLink
import pl.hejtownik.core.model.ContentLink
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.markdown.safeExternalUrlOrNull
import pl.hejtownik.designsystem.text.cleanExcerpt

internal const val DETAIL_MEDIA_LIMIT = 5

internal const val DESCRIPTION_MAX_CHARS = 300

internal const val TITLE_MAX_CHARS = 200

private const val FEED_SCAN_LIMIT = 20

private val Whitespaces = Regex("""\s+""")

internal fun mediaOf(post: Post, limit: Int): List<MediaUi> {
    val media = ArrayList<MediaUi>()
    uploadedVideoOf(post)?.let { media += it }
    val seen = HashSet<String>()
    val ownPicture = hasOwnPicture(post)
    val postLink = post.link?.let(::webUrlOrNull)
    post.contentLinks.forEachIndexed { index, link ->
        if (media.size >= limit) return@forEachIndexed
        val url = webUrlOrNull(link.url)



        val isThePostsLink = url != null && (url == postLink || (post.type == PostType.Link && index == 0))
        val preview = previewOf(link, withPicture = !(ownPicture && isThePostsLink)) ?: return@forEachIndexed
        if (seen.add(preview.url)) media += preview
    }
    return media.take(limit.coerceAtLeast(0))
}

internal fun hasOwnLinkPreview(post: Post, media: List<MediaUi>): Boolean {
    if (post.type != PostType.Link) return false
    val own = setOfNotNull(post.link?.let(::webUrlOrNull), post.contentLinks.firstOrNull()?.let { webUrlOrNull(it.url) })
    return media.any { it is MediaUi.LinkPreview && it.url in own }
}

internal fun hasOwnPicture(post: Post): Boolean =
    post.images.any { !it.type.equals("video", ignoreCase = true) && (it.bestFor(OWN_PICTURE_MIN_WIDTH) ?: it.smallest())?.httpsOrNull() != null }

private const val OWN_PICTURE_MIN_WIDTH = 720

internal fun feedMediaOf(post: Post): List<MediaUi> {
    val all = mediaOf(post, FEED_SCAN_LIMIT)
    val chosen = all.firstOrNull { it is MediaUi.UploadedVideo }
        ?: all.firstOrNull { it is MediaUi.LinkPreview && it.showPlayBadge }
        ?: all.firstOrNull()
    return listOfNotNull(chosen)
}

private fun uploadedVideoOf(post: Post): MediaUi.UploadedVideo? {
    val video = post.video ?: return null
    val file = video.videoUrl()?.takeIf(::isHejtoHttpsUrl)?.httpsOrNull() ?: return null
    return MediaUi.UploadedVideo(
        key = "video:" + (video.uuid?.takeIf { it.isNotBlank() } ?: "0"),
        videoUrl = file,
        thumbnailUrl = video.thumbnailUrl()?.takeIf(::isHejtoHttpsUrl)?.httpsOrNull(),
    )
}

private fun webUrlOrNull(url: String): String? =
    safeExternalUrlOrNull(url)?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

private fun previewOf(link: ContentLink, withPicture: Boolean): MediaUi.LinkPreview? {
    val url = webUrlOrNull(link.url) ?: return null
    val host = hostOf(url) ?: return null
    if (isHejtoHost(host)) return null
    val trustedImage = if (withPicture) link.images.firstNotNullOfOrNull { it.url.trustedImageOrNull() } else null
    val trustedFavicon = link.favicon?.url?.trustedImageOrNull()
    return MediaUi.LinkPreview(
        key = "link:$url",
        url = url,
        host = host,
        site = link.site.cleanedOrNull()?.let { clipExcerpt(it, TITLE_MAX_CHARS, markdown = false) },
        title = link.title.cleanedOrNull()?.let { clipExcerpt(it, TITLE_MAX_CHARS, markdown = false) },
        description = link.description.cleanedOrNull()?.let { clipExcerpt(it, DESCRIPTION_MAX_CHARS, markdown = false) },
        imageUrl = trustedImage,
        faviconUrl = trustedFavicon,
        showPlayBadge = link.isVideoLink(),

        otherSiteImageUrl = if (withPicture && trustedImage == null) link.images.firstNotNullOfOrNull { it.url.otherSiteImageOrNull() } else null,
        otherSiteFaviconUrl = if (trustedFavicon == null) link.favicon?.url?.otherSiteImageOrNull() else null,
    )
}

internal fun String.trustedImageOrNull(): String? = takeIf(::isTrustedPreviewImage)?.httpsOrNull()

internal fun String.otherSiteImageOrNull(): String? = takeIf(::isPublicHttpsImage)?.httpsOrNull()

private fun isHejtoHost(host: String): Boolean = host == "hejto.pl" || host.endsWith(".hejto.pl")

private fun String?.cleanedOrNull(): String? =
    this?.let { cleanExcerpt(it).replace(Whitespaces, " ").trim() }?.takeIf { it.isNotEmpty() }

internal const val COMMENT_EMBED_LIMIT = 2

private const val COMMENT_LINK_SCAN_LIMIT = 40

private val CommentLinkCandidate = Regex("""https://[^\s<>()\[\]"'`]+""")

private const val LINK_TRAILING_PUNCTUATION = ".,;:!?*~"

private val FencedCode = Regex("""(?s)(```|~~~).*?(\1|\z)""")
private val InlineCode = Regex("""``[^
]{1,500}?``|`[^`
]{1,500}`""")

private val SpoilerSpan = Regex("""\|\|(?=\S).{1,500}?(?<=\S)\|\|""")

internal fun withoutHiddenParts(markdown: String): String =
    markdown.replace(FencedCode, " ").replace(SpoilerSpan, " ").replace(InlineCode, " ")

internal fun commentEmbedsOf(markdown: String, limit: Int = COMMENT_EMBED_LIMIT): List<MediaUi> {
    if (limit <= 0 || !markdown.contains("https://")) return emptyList()
    return embedsOfVisible(withoutHiddenParts(markdown), limit)
}

private fun embedsOfVisible(markdown: String, limit: Int): List<MediaUi> {
    val media = ArrayList<MediaUi>(limit)
    val seen = HashSet<String>()
    for (match in CommentLinkCandidate.findAll(markdown).take(COMMENT_LINK_SCAN_LIMIT)) {
        val url = safeExternalUrlOrNull(match.value.trimEnd { it in LINK_TRAILING_PUNCTUATION }) ?: continue
        val spec = embedSpecOrNull(url) ?: continue
        if (!seen.add(spec.embedUrl)) continue
        val host = hostOf(url) ?: continue
        media += MediaUi.LinkPreview(
            key = "link:$url",
            url = url,
            host = host,
            site = null,
            title = null,
            description = null,
            imageUrl = null,
            faviconUrl = null,
            showPlayBadge = true,
        )
        if (media.size >= limit) break
    }
    return media
}
