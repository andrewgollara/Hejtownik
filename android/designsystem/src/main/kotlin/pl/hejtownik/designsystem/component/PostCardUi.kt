package pl.hejtownik.designsystem.component

data class PostCardUi(
    val title: String,
    val excerptMarkdown: String,
    val authorName: String,
    val authorAvatarUrl: String?,
    val authorSponsor: Boolean = false,
    val authorExSponsor: Boolean = false,
    val authorRank: String? = null,
    val authorRankColorRgb: Int? = null,
    val communityName: String?,
    val timeLabel: String,
    val tags: List<String>,
    val likeCount: Int,
    val liked: Boolean,
    val commentCount: Int,
    val imageUrl: String? = null,
    val kind: PostCardKind = PostCardKind.Discussion,
    val price: PostPriceUi? = null,
    val linkHost: String? = null,
    val linkIsPreviewed: Boolean = false,
    val media: List<MediaUi> = emptyList(),
    val maskReason: String? = null,
    val moderationNote: String? = null,
    val deletedNotice: String? = null,
    val hot: Boolean = false,
    val likesEnabled: Boolean = true,
    val likeLocked: Boolean = false,
    val favorited: Boolean = false,
    val followed: Boolean = false,
    val favoritesEnabled: Boolean = true,
)

enum class PostCardKind { Discussion, Article, Link, Offer }

data class PostPriceUi(
    val sale: String?,
    val regular: String?,
    val coupon: String?,
)
