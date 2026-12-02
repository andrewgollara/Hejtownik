package pl.hejtownik.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class UserSummary(
    val username: String,
    @Serializable(with = LenientImageRef::class) val avatar: ImageRef? = null,
    @SerialName("current_rank") val rank: String? = null,
    @SerialName("current_color") val rankColor: String? = null,
    val verified: Boolean = false,
    val sponsor: Boolean = false,
    @SerialName("ex_sponsor") val exSponsor: Boolean = false,
    val status: String? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant? = null,
)

@Serializable
data class UserProfile(
    val username: String,
    val sex: String? = null,
    val description: String? = null,
    val city: String? = null,
    @Serializable(with = LenientImageRef::class) val avatar: ImageRef? = null,
    @Serializable(with = LenientImageRef::class) val background: ImageRef? = null,
    @Serializable(with = LenientImageRef::class) val userbar: ImageRef? = null,
    val status: String? = null,
    val controversial: Boolean = false,
    @SerialName("current_rank") val rank: String? = null,
    @SerialName("current_color") val rankColor: String? = null,
    val verified: Boolean = false,
    val sponsor: Boolean = false,
    @SerialName("ex_sponsor") val exSponsor: Boolean = false,
    @Serializable(with = LenientUserStats::class) @SerialName("last_day_stats") val lastDayStats: UserStats? = null,
    @Serializable(with = LenientUserStats::class) @SerialName("last_week_stats") val lastWeekStats: UserStats? = null,
    @Serializable(with = LenientUserStats::class) @SerialName("last_month_stats") val lastMonthStats: UserStats? = null,
    @SerialName("num_follows") val numFollows: Int = 0,
    @SerialName("num_posts") val numPosts: Int = 0,
    @SerialName("num_comments") val numComments: Int = 0,
    @SerialName("num_community_members") val numCommunityMembers: Int = 0,
    @SerialName("is_followed") val isFollowed: Boolean = false,
    @SerialName("is_blocked") val isBlocked: Boolean = false,
    @Serializable(with = LenientUserNote::class) @SerialName("user_note") val userNote: UserNote? = null,
    @SerialName("donation_link") val donationLink: String? = null,
    @Serializable(with = SkippingListSerializer::class) val achievements: List<UserAchievement> = emptyList(),
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant? = null,
)

@Serializable
data class UserNote(
    val content: String,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("updated_at")
    val updatedAt: Instant? = null,
) {

    override fun toString(): String = "UserNote(length=${content.length})"
}

@Serializable
data class BlockEntry(
    @Serializable(with = LenientUserSummary::class) val blocker: UserSummary? = null,
    @Serializable(with = LenientUserSummary::class) val blocked: UserSummary? = null,
    @Serializable(with = LenientUserSummary::class) @SerialName("blocked_user") val blockedAlias: UserSummary? = null,
    @Serializable(with = LenientUserSummary::class) val user: UserSummary? = null,
) {
    val blockedUser: UserSummary? get() = blocked ?: blockedAlias ?: user
}

@Serializable
data class Achievement(
    val slug: String,
    val name: String,
    val description: String? = null,
    @Serializable(with = LenientImageRef::class) val icon: ImageRef? = null,
)

@Serializable
data class UserAchievement(
    val achievement: Achievement,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val earnedAt: Instant? = null,
)

@Serializable
data class UserStats(
    val period: String? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("period_start")
    val periodStart: Instant? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("period_end")
    val periodEnd: Instant? = null,
    val position: Int? = null,
    @SerialName("best_position") val bestPosition: Int? = null,
    @SerialName("worst_position") val worstPosition: Int? = null,
    @SerialName("avg_position") val avgPosition: Double? = null,
    @SerialName("num_posts") val numPosts: Int = 0,
    @SerialName("num_comments") val numComments: Int = 0,
    @SerialName("num_posts_likes_received") val numPostsLikesReceived: Int = 0,
    @SerialName("num_posts_likes_given") val numPostsLikesGiven: Int = 0,
    @SerialName("num_comments_likes_received") val numCommentsLikesReceived: Int = 0,
    @SerialName("num_comments_likes_given") val numCommentsLikesGiven: Int = 0,
    @SerialName("num_follows_received") val numFollowsReceived: Int = 0,
    @SerialName("num_follows_given") val numFollowsGiven: Int = 0,
)

@Serializable
data class Account(
    val username: String,
    @Serializable(with = LenientImageRef::class) val avatar: ImageRef? = null,
    @Serializable(with = LenientImageRef::class) val background: ImageRef? = null,
    @Serializable(with = LenientImageRef::class) val userbar: ImageRef? = null,
    val status: String? = null,
    @SerialName("current_rank") val rank: String? = null,
    @SerialName("current_color") val rankColor: String? = null,
    @Serializable(with = LenientText::class) @SerialName("next_rank") val nextRank: String? = null,
    @Serializable(with = LenientText::class) @SerialName("next_color") val nextRankColor: String? = null,
    @Serializable(with = LenientText::class) @SerialName("rank_progress") val rankProgress: String? = null,
    val verified: Boolean = false,
    val sponsor: Boolean = false,
    @SerialName("ex_sponsor") val exSponsor: Boolean = false,

    @Serializable(with = LenientUserBan::class) @SerialName("active_ban") val activeBan: UserBan? = null,

    @Serializable(with = LenientRoles::class) val roles: List<String> = emptyList(),
    @SerialName("num_follows") val numFollows: Int = 0,
    @SerialName("num_posts") val numPosts: Int = 0,
    @SerialName("num_comments") val numComments: Int = 0,
    @SerialName("num_unread_notifications") val numUnreadNotifications: Int = 0,
    @SerialName("num_unread_conversations") val numUnreadConversations: Int = 0,
    @SerialName("show_nsfw") val showNsfw: Boolean = false,
    @SerialName("show_controversial") val showControversial: Boolean = false,
    @SerialName("show_war_content") val showWarContent: Boolean = false,
    @SerialName("blur_nsfw") val blurNsfw: Boolean = true,
    @SerialName("censor_swear_words") val censorSwearWords: Boolean = false,
    @SerialName("automatically_run_gifs") val automaticallyRunGifs: Boolean = false,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant? = null,
) {

    val moderatorLevel: ModeratorLevel get() = ModeratorLevel.fromRoles(roles)
}
