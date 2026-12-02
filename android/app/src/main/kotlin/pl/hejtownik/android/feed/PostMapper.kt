package pl.hejtownik.android.feed

import pl.hejtownik.android.media.feedMediaOf
import pl.hejtownik.android.moderation.deletedBanner
import pl.hejtownik.android.moderation.moderationBadge
import pl.hejtownik.android.media.hasOwnLinkPreview
import pl.hejtownik.android.profile.RANK_MAX_CHARS
import pl.hejtownik.android.profile.parseRgbHex
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType
import pl.hejtownik.designsystem.component.PostCardKind
import pl.hejtownik.designsystem.component.PostCardUi
import pl.hejtownik.designsystem.component.PostPriceUi
import pl.hejtownik.designsystem.markdown.safeExternalUrlOrNull
import pl.hejtownik.designsystem.text.cleanExcerpt
import pl.hejtownik.designsystem.text.stripInvisibleChars
import java.net.IDN
import java.text.Normalizer
import java.time.ZoneId
import kotlin.time.Instant

internal const val HOT_LIKES = 100

internal const val EXCERPT_SCAN_LIMIT = 2_000

internal const val EXCERPT_MAX_CHARS = 280

private const val IMAGE_MIN_WIDTH = 720

private const val AVATAR_MIN_WIDTH = 128

private const val WORD_BOUNDARY_REACH = 40

private const val ENTITY_MAX_LENGTH = 10

fun Post.toFeedItem(
    now: Instant,
    zone: ZoneId,
    strings: FeedStrings,
    revealed: Boolean = false,
    blurNsfw: Boolean = true,
    rankedView: Boolean = false,
): FeedItem {
    val reason = if (revealed) null else maskReasonOf(this, blurNsfw)
    val masked = reason != null
    val cardMedia = if (masked) emptyList() else feedMediaOf(this)

    val body = withLeadingHashRestored(excerpt.ifBlank { contentPlain }, content)
    val cardTitle = if (type.hasDerivedTitle()) withLeadingHashRestored(title, content) else title

    val text = if (masked) {
        CardText(if (type.hasDerivedTitle()) "" else cleanExcerpt(title).trim(), "")
    } else {
        cardText(cardTitle, body)
    }
    val card = PostCardUi(
        title = text.title,
        excerptMarkdown = if (masked) "" else clipExcerpt(text.excerpt),
        authorName = author.username,
        authorAvatarUrl = author.avatar?.bestFor(AVATAR_MIN_WIDTH)?.httpsOrNull(),
        authorSponsor = author.sponsor,
        authorExSponsor = author.exSponsor,
        authorRank = author.rank?.let { cleanExcerpt(it).trim() }?.takeIf { it.isNotEmpty() }?.take(RANK_MAX_CHARS),
        authorRankColorRgb = parseRgbHex(author.rankColor),
        hot = rankedView || numLikes >= HOT_LIKES,
        communityName = community?.name,
        timeLabel = formatRelativeTime(createdAt, now, zone, strings),
        tags = tags.map { it.name },
        likeCount = numLikes,
        liked = isLiked,
        commentCount = numComments,
        imageUrl = if (masked) null else images.firstPictureUrl(),
        kind = type.toKind(),

        media = cardMedia,

        price = if (type == PostType.Offer && !masked) priceOf(this, strings) else null,
        linkHost = if (type == PostType.Link && !masked) linkHostOf(this) else null,

        linkIsPreviewed = hasOwnLinkPreview(this, cardMedia),
        maskReason = reason?.let(strings::maskReason),
        likesEnabled = likesEnabled,
        favorited = isFavorited,
        followed = isFollowed,
        favoritesEnabled = favoritesEnabled,
        moderationNote = moderationBadge(strings.moderation),
        deletedNotice = deletedBanner(strings.moderation),
    )
    return FeedItem(slug = slug, card = card, post = this)
}

internal data class CardText(val title: String, val excerpt: String)

internal fun cardText(title: String, excerpt: String): CardText {
    val shownTitle = cleanExcerpt(title).trim()

    val truncated = excerpt.length > EXCERPT_SCAN_LIMIT
    val text = stripInvisibleChars(excerpt.take(EXCERPT_SCAN_LIMIT)).trim()
    if (shownTitle.isEmpty()) return CardText("", text)
    if (text.isEmpty()) return CardText(shownTitle, "")
    val head = normaliseForComparison(title).removeSuffix("…").removeSuffix("...").trimEnd()
    val normalisedText = normaliseForComparison(text)

    if (head.isNotEmpty() && normalisedText.length < head.length && head.startsWith(normalisedText)) return CardText("", shownTitle)
    if (head.isEmpty() || !normalisedText.startsWith(head)) return CardText(shownTitle, text)

    val withoutHashtags = if (truncated) text else withoutTrailingHashtags(text)
    val shown = if (withoutHashtags.isNotEmpty() && normaliseForComparison(withoutHashtags).startsWith(head)) withoutHashtags else text
    return CardText("", shown)
}

private val Whitespaces = Regex("""\s+""")
private val MarkdownLink = Regex("""\[([^\]]*)]\([^)]*\)""")
private val MarkupMarks = Regex("""[\\*_~`]""")
private const val EMOJI_PRESENTATION = '\uFE0F'

private fun normaliseForComparison(text: String): String {
    val plain = MarkdownLink.replace(cleanExcerpt(text), "$1")
        .replace(MarkupMarks, "")
        .filterNot { it == EMOJI_PRESENTATION }
    return Whitespaces.replace(Normalizer.normalize(plain, Normalizer.Form.NFC), " ").trim().lowercase()
}

private fun withoutTrailingHashtags(text: String): String {
    var end = text.length
    while (true) {
        val trimmed = text.substring(0, end).trimEnd()
        val start = trimmed.indexOfLast { it.isWhitespace() } + 1
        val word = trimmed.substring(start)
        val isHashtag = word.length >= 2 && word.startsWith("#")

        if (start == 0 && isHashtag) return text
        if (start == 0 || !isHashtag) return text.substring(0, end).trimEnd()
        end = start
    }
}

internal fun maskReasonOf(post: Post, blurNsfw: Boolean = true): MaskReason? = when {
    post.nsfw && blurNsfw -> MaskReason.Nsfw
    post.warContent -> MaskReason.War
    post.controversial -> MaskReason.Controversial
    post.masked -> MaskReason.Hidden
    else -> null
}

private fun PostType.toKind(): PostCardKind = when (this) {
    PostType.Discussion, PostType.Unknown -> PostCardKind.Discussion
    PostType.Article -> PostCardKind.Article
    PostType.Link -> PostCardKind.Link
    PostType.Offer -> PostCardKind.Offer
}

private fun List<ImageRef>.firstPictureUrl(): String? =
    firstOrNull { !it.type.equals("video", ignoreCase = true) }?.bestFor(IMAGE_MIN_WIDTH)?.httpsOrNull()

internal fun String.httpsOrNull(): String? = safeExternalUrlOrNull(this)?.takeIf { it.startsWith("https://") }

internal fun clipExcerpt(text: String, max: Int = EXCERPT_MAX_CHARS): String {
    if (text.length <= max) return text
    var end = max
    if (Character.isHighSurrogate(text[end - 1])) end--
    val ampersand = text.lastIndexOf('&', end - 1)
    if (ampersand >= 0 && end - ampersand < ENTITY_MAX_LENGTH && ';' !in text.substring(ampersand, end)) end = ampersand
    val space = text.lastIndexOf(' ', end - 1)
    if (space > 0 && space > end - WORD_BOUNDARY_REACH) end = space
    return text.substring(0, end).trimEnd() + "…"
}

internal fun linkHostOf(post: Post): String? =
    (listOfNotNull(post.link) + post.contentLinks.map { it.url }).firstNotNullOfOrNull(::hostOf)

internal fun hostOf(url: String): String? {
    val safe = safeExternalUrlOrNull(url) ?: return null
    if (!safe.startsWith("http://") && !safe.startsWith("https://")) return null
    val authority = safe.substringAfter("//").takeWhile { it != '/' && it != '?' && it != '#' }
    val host = if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')
    return asciiHost(host.lowercase().removePrefix("www.")).takeIf { it.isNotEmpty() }
}

private fun asciiHost(host: String): String {
    if (host.all { it.code < ASCII_LIMIT }) return host
    return try {
        IDN.toASCII(host)
    } catch (e: IllegalArgumentException) {
        ""
    }
}

private const val ASCII_LIMIT = 128

private val PlainAmount = Regex("""^\d[\d\s., ]*$""")

internal fun priceOf(post: Post, strings: FeedStrings): PostPriceUi? {
    val sale = post.salePrice?.trim()?.takeIf { it.isNotEmpty() }
    val regular = post.regularPrice?.trim()?.takeIf { it.isNotEmpty() && it != sale }
    val coupon = post.couponCode?.trim()?.takeIf { it.isNotEmpty() }
    if (sale == null && regular == null && coupon == null) return null

    fun money(amount: String) = if (PlainAmount.matches(amount)) strings.withCurrency(amount) else amount
    return PostPriceUi(sale = sale?.let(::money), regular = regular?.let(::money), coupon = coupon)
}
