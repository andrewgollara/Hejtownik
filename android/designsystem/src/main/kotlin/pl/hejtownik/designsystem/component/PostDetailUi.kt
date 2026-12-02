package pl.hejtownik.designsystem.component

data class PostDetailUi(
    val title: String,
    val contentMarkdown: String,
    val kind: PostCardKind,
    val authorName: String,
    val authorAvatarUrl: String?,

    val authorSponsor: Boolean = false,
    val authorExSponsor: Boolean = false,

    val authorRank: String? = null,
    val authorRankColorRgb: Int? = null,
    val communityName: String?,
    val timeLabel: String,
    val images: List<DetailImageUi>,
    val link: LinkBlockUi?,
    val offer: OfferBlockUi?,

    val media: List<MediaUi> = emptyList(),

    val linkIsPreviewed: Boolean = false,
    val tags: List<String>,
    val likeCount: Int,
    val liked: Boolean,
    val commentCount: Int,
    val likesEnabled: Boolean = true,
    val commentsEnabled: Boolean = true,

    val favorited: Boolean = false,
    val followed: Boolean = false,

    val favoritesEnabled: Boolean = true,

    val maskReason: String? = null,

    val moderationNote: String? = null,

    val deletedNotice: String? = null,

    val poll: PollUi? = null,

    val communitySlug: String? = null,
)

data class DetailImageUi(val url: String, val fullUrl: String = url)

data class LinkBlockUi(
    val url: String,
    val host: String,
    val title: String?,
    val faviconUrl: String?,
    val otherSiteFaviconUrl: String? = null,
)

data class OfferBlockUi(
    val price: PostPriceUi?,
    val storeUrl: String?,
    val storeHost: String?,
)
