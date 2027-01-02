package pl.hejtownik.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class Post(
    val slug: String,
    val uuid: String,
    val title: String = "",
    val content: String = "",
    @SerialName("content_plain") val contentPlain: String = "",
    val excerpt: String = "",
    val type: PostType = PostType.Unknown,
    @Serializable(with = SkippingListSerializer::class) val images: List<ImageRef> = emptyList(),
    @Serializable(with = SkippingListSerializer::class) @SerialName("content_links") val contentLinks: List<ContentLink> = emptyList(),
    @Serializable(with = LenientPostVideo::class) val video: PostVideo? = null,
    val link: String? = null,
    @Serializable(with = LenientText::class) @SerialName("regular_price") val regularPrice: String? = null,
    @Serializable(with = LenientText::class) @SerialName("sale_price") val salePrice: String? = null,
    @SerialName("coupon_code") val couponCode: String? = null,
    @Serializable(with = LenientCommunityRef::class) val community: CommunityRef? = null,
    @Serializable(with = LenientPoll::class) val poll: Poll? = null,
    val author: UserSummary,
    @Serializable(with = SkippingListSerializer::class) val tags: List<TagRef> = emptyList(),
    val nsfw: Boolean = false,
    val controversial: Boolean = false,
    @SerialName("explicit_language") val explicitLanguage: Boolean = false,
    @SerialName("war_content") val warContent: Boolean = false,
    val masked: Boolean = false,
    val hot: Boolean = false,
    @SerialName("num_likes") val numLikes: Int = 0,
    @SerialName("num_comments") val numComments: Int = 0,
    @SerialName("num_favorites") val numFavorites: Int = 0,
    @SerialName("num_follows") val numFollows: Int = 0,
    @SerialName("is_liked") val isLiked: Boolean = false,
    @SerialName("is_commented") val isCommented: Boolean = false,
    @SerialName("is_favorited") val isFavorited: Boolean = false,
    @SerialName("is_followed") val isFollowed: Boolean = false,
    @SerialName("comments_enabled") val commentsEnabled: Boolean = true,
    @SerialName("likes_enabled") val likesEnabled: Boolean = true,
    @SerialName("favorites_enabled") val favoritesEnabled: Boolean = true,
    @Serializable(with = IsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("updated_at")
    val updatedAt: Instant? = null,
    @Serializable(with = LenientPendingReports::class) @SerialName("pending_reports") val pendingReports: PendingReports? = null,
    @Serializable(with = LenientText::class) @SerialName("moderator_note") val moderatorNote: String? = null,
    @Serializable(with = LenientText::class) @SerialName("sticky_note") val stickyNote: String? = null,
    @Serializable(with = LenientText::class) val status: String? = null,
    @Serializable(with = LenientActorName::class) @SerialName("deleted_by") val deletedBy: String? = null,
    @Serializable(with = LenientText::class) @SerialName("deleted_reason") val deletedReason: String? = null,
    @Serializable(with = SkippingListSerializer::class) val comments: List<Comment> = emptyList(),
) {
    val isDeleted: Boolean get() = status.equals(STATUS_DELETED, ignoreCase = true)

    val deletion: DeletionInfo? get() = if (isDeleted) DeletionInfo(deletedBy, deletedReason?.trim()?.takeIf { it.isNotEmpty() }) else null
}

@Serializable
data class CommunityRef(
    val name: String,
    val slug: String,
    @SerialName("primary_color") val primaryColor: String? = null,
)

@Serializable
data class ContentLink(
    val url: String,
    val site: String? = null,
    val type: String? = null,
    val title: String? = null,
    val description: String? = null,
    @Serializable(with = SkippingListSerializer::class) val images: List<LinkImage> = emptyList(),
    @Serializable(with = SkippingListSerializer::class) val videos: List<LinkVideo> = emptyList(),
    @Serializable(with = LenientLinkImage::class) val favicon: LinkImage? = null,
)

@Serializable
data class LinkImage(
    val url: String,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class LinkVideo(
    val url: String,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class PostVideo(
    @Serializable(with = EmptyArrayAsEmptyMap::class) val urls: Map<String, String> = emptyMap(),
    val type: String? = null,
    val uuid: String? = null,
) {
    fun thumbnailUrl(): String? = urls[THUMBNAIL_KEY]

    fun videoUrl(): String? {
        val files = urls.filterKeys { it != THUMBNAIL_KEY }
        val byQuality = files.mapNotNull { (key, url) -> qualityOf(key)?.let { it to url } }.maxByOrNull { it.first }
        return byQuality?.second ?: files.values.firstOrNull()
    }

    private fun qualityOf(key: String): Int? = key.removeSuffix("p").toIntOrNull()
}

private const val THUMBNAIL_KEY = "thumbnail"
