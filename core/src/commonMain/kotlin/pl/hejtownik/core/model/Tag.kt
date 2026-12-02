package pl.hejtownik.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TagRef(
    val name: String,
    @SerialName("num_follows") val numFollows: Int = 0,
    @SerialName("num_posts") val numPosts: Int = 0,
)

@Serializable
data class Tag(
    val name: String,
    val controversial: Boolean = false,
    @SerialName("war_content") val warContent: Boolean = false,
    val nsfw: Boolean = false,
    @SerialName("num_follows") val numFollows: Int = 0,
    @SerialName("num_posts") val numPosts: Int = 0,
    @SerialName("is_followed") val isFollowed: Boolean = false,
    @SerialName("is_blocked") val isBlocked: Boolean = false,
)
