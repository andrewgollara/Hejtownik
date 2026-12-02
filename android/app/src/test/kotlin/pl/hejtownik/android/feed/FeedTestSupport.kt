package pl.hejtownik.android.feed

import pl.hejtownik.core.model.CommunityRef
import pl.hejtownik.core.model.ContentLink
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.model.PostVideo
import pl.hejtownik.core.model.TagRef
import pl.hejtownik.core.model.UserSummary
import kotlin.time.Instant

internal object TestRelativeTimeStrings : RelativeTimeStrings {
    override val justNow = "teraz"
    override fun minutesAgo(minutes: Int) = "$minutes min temu"
    override fun hoursAgo(hours: Int) = "$hours godz. temu"
    override val yesterday = "wczoraj"
    override fun daysAgo(days: Int) = "$days dni temu"
}

internal object TestFeedStrings : FeedStrings, RelativeTimeStrings by TestRelativeTimeStrings {
    override fun maskReason(reason: MaskReason): String = when (reason) {
        MaskReason.Nsfw -> "Treści 18+"
        MaskReason.War -> "Treści o wojnie"
        MaskReason.Controversial -> "Treści kontrowersyjne"
        MaskReason.Hidden -> "Treść ukryta"
    }

    override fun withCurrency(amount: String): String = "$amount zł"
}

internal val TestNow: Instant = Instant.parse("2026-10-04T12:00:00+02:00")

internal fun testPost(
    slug: String = "post-1",
    uuid: String = "uuid-$slug",
    title: String = "Tytuł $slug",
    excerpt: String = "Treść $slug",
    content: String = "",
    contentPlain: String = "",
    type: PostType = PostType.Discussion,
    images: List<ImageRef> = emptyList(),
    contentLinks: List<ContentLink> = emptyList(),
    video: PostVideo? = null,
    link: String? = null,
    regularPrice: String? = null,
    salePrice: String? = null,
    couponCode: String? = null,
    community: CommunityRef? = CommunityRef(name = "Hydepark", slug = "hydepark"),
    authorName: String = "kasia",
    authorRank: String? = null,
    authorRankColor: String? = null,
    authorAvatar: ImageRef? = null,
    tags: List<String> = listOf("kotlin", "android"),
    nsfw: Boolean = false,
    controversial: Boolean = false,
    warContent: Boolean = false,
    masked: Boolean = false,
    numLikes: Int = 3,
    numComments: Int = 2,
    isLiked: Boolean = false,
    isFavorited: Boolean = false,
    isFollowed: Boolean = false,
    commentsEnabled: Boolean = true,
    likesEnabled: Boolean = true,
    favoritesEnabled: Boolean = true,
    createdAt: Instant = Instant.parse("2026-10-04T10:00:00+02:00"),
    poll: pl.hejtownik.core.model.Poll? = null,
): Post = Post(
    slug = slug,
    uuid = uuid,
    title = title,
    excerpt = excerpt,
    content = content,
    contentPlain = contentPlain,
    type = type,
    images = images,
    contentLinks = contentLinks,
    video = video,
    link = link,
    regularPrice = regularPrice,
    salePrice = salePrice,
    couponCode = couponCode,
    community = community,
    author = UserSummary(username = authorName, avatar = authorAvatar, rank = authorRank, rankColor = authorRankColor),
    tags = tags.map { TagRef(it) },
    nsfw = nsfw,
    controversial = controversial,
    warContent = warContent,
    masked = masked,
    numLikes = numLikes,
    numComments = numComments,
    isLiked = isLiked,
    isFavorited = isFavorited,
    isFollowed = isFollowed,
    commentsEnabled = commentsEnabled,
    likesEnabled = likesEnabled,
    favoritesEnabled = favoritesEnabled,
    createdAt = createdAt,
    poll = poll,
)

internal fun postImage(id: String = "a", scheme: String = "https", type: String? = "image"): ImageRef = ImageRef(
    urls = mapOf(
        "250x250" to "$scheme://cdn.hejto.pl/uploads/posts/images/250x250/$id.jpg",
        "500x500" to "$scheme://cdn.hejto.pl/uploads/posts/images/500x500/$id.jpg",
        "1200x900" to "$scheme://cdn.hejto.pl/uploads/posts/images/1200x900/$id.jpg",
    ),
    type = type,
)

internal fun avatarImage(id: String = "u", scheme: String = "https"): ImageRef = ImageRef(
    urls = mapOf(
        "100x100" to "$scheme://cdn.hejto.pl/uploads/users/images/avatars/100x100/$id.jpg",
        "250x250" to "$scheme://cdn.hejto.pl/uploads/users/images/avatars/250x250/$id.jpg",
    ),
)
