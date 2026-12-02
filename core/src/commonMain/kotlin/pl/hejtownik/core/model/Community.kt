package pl.hejtownik.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CommunityCategory(
    val name: String,
    val slug: String,
    @SerialName("num_posts") val numPosts: Int = 0,
    @SerialName("primary_color") val primaryColor: String? = null,
)

@Serializable
data class CommunityTopic(
    val name: String,
    val slug: String,
)

@Serializable
data class Community(
    val name: String,
    val slug: String,
    val status: String? = null,
    val description: String? = null,
    @Serializable(with = LenientImageRef::class) val avatar: ImageRef? = null,
    @Serializable(with = LenientImageRef::class) val background: ImageRef? = null,
    @Serializable(with = SkippingListSerializer::class) @SerialName("post_types") val postTypes: List<String> = emptyList(),
    val primitive: Boolean = false,
    val controversial: Boolean = false,
    val nsfw: Boolean = false,
    @SerialName("war_content") val warContent: Boolean = false,
    @Serializable(with = LenientCommunityCategory::class) val category: CommunityCategory? = null,
    @Serializable(with = SkippingListSerializer::class) val topics: List<CommunityTopic> = emptyList(),
    @SerialName("num_members") val numMembers: Int = 0,
    @SerialName("num_posts") val numPosts: Int = 0,
    @SerialName("is_member") val isMember: Boolean = false,
    @SerialName("is_blocked") val isBlocked: Boolean = false,
    @SerialName("primary_color") val primaryColor: String? = null,
) {

    fun accepts(type: String): Boolean = postTypes.isEmpty() || postTypes.any { it.equals(type, ignoreCase = true) }

    fun toRef(): CommunityRef = CommunityRef(name = name, slug = slug, primaryColor = primaryColor)
}

@Serializable
data class CommunityMember(
    @Serializable(with = LenientUserSummary::class) val user: UserSummary? = null,
    @Serializable(with = LenientText::class) val role: String? = null,
    @Serializable(with = LenientText::class) val status: String? = null,
    @Serializable(with = LenientText::class) val uuid: String? = null,
)
