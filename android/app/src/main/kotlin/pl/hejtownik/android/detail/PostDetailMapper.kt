package pl.hejtownik.android.detail

import pl.hejtownik.android.moderation.deletedBanner
import pl.hejtownik.android.moderation.moderationBadge
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.EXCERPT_SCAN_LIMIT
import pl.hejtownik.android.feed.formatRelativeTime
import pl.hejtownik.android.feed.hasDerivedTitle
import pl.hejtownik.android.feed.titleIsStartOfText
import pl.hejtownik.android.feed.withLeadingHashRestored
import pl.hejtownik.android.feed.hostOf
import pl.hejtownik.android.feed.httpsOrNull
import pl.hejtownik.android.feed.maskReasonOf
import pl.hejtownik.android.feed.priceOf
import pl.hejtownik.android.media.DETAIL_MEDIA_LIMIT
import pl.hejtownik.android.media.hasOwnLinkPreview
import pl.hejtownik.android.media.mediaOf
import pl.hejtownik.android.media.otherSiteImageOrNull
import pl.hejtownik.android.media.trustedImageOrNull
import pl.hejtownik.android.profile.RANK_MAX_CHARS
import pl.hejtownik.android.profile.parseRgbHex
import pl.hejtownik.core.model.ContentLink
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.Poll
import pl.hejtownik.core.model.Post
import pl.hejtownik.designsystem.component.PollOptionUi
import pl.hejtownik.designsystem.component.PollUi
import pl.hejtownik.core.model.PostType
import pl.hejtownik.designsystem.component.DetailImageUi
import pl.hejtownik.designsystem.component.LinkBlockUi
import pl.hejtownik.designsystem.component.OfferBlockUi
import pl.hejtownik.designsystem.component.PostCardKind
import pl.hejtownik.designsystem.component.PostDetailUi
import pl.hejtownik.designsystem.markdown.safeExternalUrlOrNull
import pl.hejtownik.designsystem.text.cleanExcerpt
import java.time.ZoneId
import kotlin.time.Instant

private const val AVATAR_MIN_WIDTH = 128

private const val PICTURE_MIN_WIDTH = 720

fun Post.toPostDetailUi(now: Instant, zone: ZoneId, strings: FeedStrings, revealed: Boolean = false, blurNsfw: Boolean = true): PostDetailUi {
    val reason = if (revealed) null else maskReasonOf(this, blurNsfw)
    val masked = reason != null
    val body = if (masked) "" else cleanExcerpt(content).trim()
    val rank = author.rank?.let { cleanExcerpt(it).trim() }?.takeIf { it.isNotEmpty() }?.take(RANK_MAX_CHARS)
    val detailMedia = if (masked) emptyList() else mediaOf(this, DETAIL_MEDIA_LIMIT)
    return PostDetailUi(

        title = when {
            masked && type.hasDerivedTitle() -> ""
            type.hasDerivedTitle() && titleIsStartOfText(withLeadingHashRestored(title, content), withLeadingHashRestored(excerpt.ifBlank { contentPlain }, content)) -> ""
            type.hasDerivedTitle() -> cleanExcerpt(withLeadingHashRestored(title, content)).trim()
            else -> cleanExcerpt(title).trim()
        },
        contentMarkdown = body,
        kind = type.toKind(),
        authorName = author.username,
        authorAvatarUrl = author.avatar?.bestFor(AVATAR_MIN_WIDTH)?.httpsOrNull(),
        authorSponsor = author.sponsor,
        authorExSponsor = author.exSponsor,
        authorRank = rank,
        authorRankColorRgb = parseRgbHex(author.rankColor).takeIf { rank != null },
        communityName = community?.name,
        timeLabel = formatRelativeTime(createdAt, now, zone, strings),
        images = if (masked) emptyList() else images.mapNotNull { it.toDetailImage() },
        link = if (type == PostType.Link && !masked) linkBlockOf(this) else null,

        linkIsPreviewed = hasOwnLinkPreview(this, detailMedia),
        offer = if (type == PostType.Offer && !masked) offerBlockOf(this, strings) else null,
        media = detailMedia,
        tags = tags.map { it.name }.filterNot { isWrittenIn(body, it) },
        likeCount = numLikes,
        liked = isLiked,
        commentCount = numComments,
        likesEnabled = likesEnabled,
        commentsEnabled = commentsEnabled,
        favorited = isFavorited,
        followed = isFollowed,
        favoritesEnabled = favoritesEnabled,
        maskReason = reason?.let(strings::maskReason),
        moderationNote = moderationBadge(strings.moderation),
        deletedNotice = deletedBanner(strings.moderation),
        poll = if (masked) null else poll?.toPollUi(),
        communitySlug = community?.slug?.takeIf { it.isNotBlank() },
    )
}

internal fun Poll.toPollUi(): PollUi? {
    if (!hasOptions) return null
    val total = totalVotes
    return PollUi(
        uuid = uuid,
        title = cleanExcerpt(title).trim(),
        options = options.map { PollOptionUi(it.num, cleanExcerpt(it.title).trim(), it.numVotes, if (total > 0) Math.round(it.numVotes * 100f / total) else 0) },
        totalVotes = total,
        userVote = userVote,
        closed = isClosed,
    )
}

private fun isWrittenIn(body: String, tag: String): Boolean {
    if (body.isEmpty() || tag.isEmpty()) return false
    return Regex("""(?<![\p{L}\p{N}_])#${Regex.escape(tag)}(?![\p{L}\p{N}_])""", RegexOption.IGNORE_CASE).containsMatchIn(body)
}

private fun PostType.toKind(): PostCardKind = when (this) {
    PostType.Discussion, PostType.Unknown -> PostCardKind.Discussion
    PostType.Article -> PostCardKind.Article
    PostType.Link -> PostCardKind.Link
    PostType.Offer -> PostCardKind.Offer
}

private fun ImageRef.toDetailImage(): DetailImageUi? {
    if (type.equals("video", ignoreCase = true)) return null
    val shown = bestFor(PICTURE_MIN_WIDTH)?.httpsOrNull() ?: smallest()?.httpsOrNull() ?: largest()?.httpsOrNull() ?: return null
    return DetailImageUi(url = shown, fullUrl = largest()?.httpsOrNull() ?: shown)
}

internal fun linkBlockOf(post: Post): LinkBlockUi? {
    val target = post.link?.let(::webUrlOrNull)
        ?: post.contentLinks.firstNotNullOfOrNull { webUrlOrNull(it.url) }
        ?: return null
    val host = hostOf(target) ?: return null
    val preview = post.contentLinks.firstOrNull { webUrlOrNull(it.url) == target } ?: post.contentLinks.firstOrNull()
    val trustedFavicon = preview?.favicon?.url?.trustedImageOrNull()
    return LinkBlockUi(
        url = target,
        host = host,
        title = preview?.cleanTitle(),
        faviconUrl = trustedFavicon,

        otherSiteFaviconUrl = if (trustedFavicon == null) preview?.favicon?.url?.otherSiteImageOrNull() else null,
    )
}

private fun ContentLink.cleanTitle(): String? = title?.let { cleanExcerpt(it).trim() }?.takeIf { it.isNotEmpty() }

internal fun offerBlockOf(post: Post, strings: FeedStrings): OfferBlockUi? {
    val price = priceOf(post, strings)
    val store = post.link?.let(::webUrlOrNull)
    if (price == null && store == null) return null
    return OfferBlockUi(price = price, storeUrl = store, storeHost = store?.let(::hostOf))
}

private fun webUrlOrNull(url: String): String? =
    safeExternalUrlOrNull(url)?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
