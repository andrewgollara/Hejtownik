package pl.hejtownik.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class AccountSettings(
    val theme: AccountTheme = AccountTheme.Dark,
    @SerialName("show_nsfw") val showNsfw: Boolean = false,
    @SerialName("blur_nsfw") val blurNsfw: Boolean = true,
    @SerialName("show_controversial") val showControversial: Boolean = false,
    @SerialName("show_war_content") val showWarContent: Boolean = false,
    @SerialName("censor_swear_words") val censorSwearWords: Boolean = true,
    @SerialName("show_ranks_in_comments") val showRanksInComments: Boolean = true,
    @SerialName("automatically_run_gifs") val automaticallyRunGifs: Boolean = false,
    @SerialName("enable_quests") val enableQuests: Boolean = true,
    @SerialName("show_similar_posts") val showSimilarPosts: Boolean = true,
    @SerialName("show_notifications_box") val showNotificationsBox: Boolean = true,
    @SerialName("default_sort") val defaultSort: DefaultSort = DefaultSort.Hot24h,
    @SerialName("default_post_type") val defaultPostType: DefaultPostType = DefaultPostType.All,
    @SerialName("subscribe_newsletter") val subscribeNewsletter: Boolean = false,
    @SerialName("subscribe_weekly_wrapped") val subscribeWeeklyWrapped: Boolean = true,
    @SerialName("subscribe_unread_notifications_emails") val subscribeUnreadNotificationsEmails: Boolean = true,
    @SerialName("subscribe_unread_conversations_emails") val subscribeUnreadConversationsEmails: Boolean = true,
    @SerialName("subscribe_user_mention_notifications") val subscribeUserMentionNotifications: Boolean = true,
    @SerialName("subscribe_post_comment_notifications") val subscribePostCommentNotifications: Boolean = true,
    @SerialName("subscribe_post_like_notifications") val subscribePostLikeNotifications: Boolean = true,
    @SerialName("subscribe_comment_like_notifications") val subscribeCommentLikeNotifications: Boolean = true,
    @SerialName("subscribe_new_follower_notifications") val subscribeNewFollowerNotifications: Boolean = true,
    @SerialName("subscribe_reflink_used_notifications") val subscribeReflinkUsedNotifications: Boolean = true,
    @SerialName("subscribe_followed_user_post_notifications") val subscribeFollowedUserPostNotifications: Boolean = true,
    @SerialName("subscribe_followed_tag_post_notifications") val subscribeFollowedTagPostNotifications: Boolean = true,
    @SerialName("subscribe_followed_community_post_notifications") val subscribeFollowedCommunityPostNotifications: Boolean = true,
    @Transient val sentKeys: Set<String>? = null,
) {
    val questsTurnedOff: Boolean get() = sent("enable_quests") && !enableQuests

    fun sent(wire: String): Boolean = sentKeys?.contains(wire) ?: true


    fun get(flag: AccountFlag): Boolean = when (flag) {
        AccountFlag.ShowNsfw -> showNsfw
        AccountFlag.BlurNsfw -> blurNsfw
        AccountFlag.ShowControversial -> showControversial
        AccountFlag.ShowWarContent -> showWarContent
        AccountFlag.CensorSwearWords -> censorSwearWords
        AccountFlag.ShowRanksInComments -> showRanksInComments
        AccountFlag.AutomaticallyRunGifs -> automaticallyRunGifs
        AccountFlag.ShowSimilarPosts -> showSimilarPosts
        AccountFlag.ShowNotificationsBox -> showNotificationsBox
        AccountFlag.SubscribeWeeklyWrapped -> subscribeWeeklyWrapped
        AccountFlag.SubscribeUserMention -> subscribeUserMentionNotifications
        AccountFlag.SubscribePostComment -> subscribePostCommentNotifications
        AccountFlag.SubscribePostLike -> subscribePostLikeNotifications
        AccountFlag.SubscribeCommentLike -> subscribeCommentLikeNotifications
        AccountFlag.SubscribeNewFollower -> subscribeNewFollowerNotifications
        AccountFlag.SubscribeReflinkUsed -> subscribeReflinkUsedNotifications
        AccountFlag.SubscribeFollowedUserPost -> subscribeFollowedUserPostNotifications
        AccountFlag.SubscribeFollowedTagPost -> subscribeFollowedTagPostNotifications
        AccountFlag.SubscribeFollowedCommunityPost -> subscribeFollowedCommunityPostNotifications
        AccountFlag.EmailUnreadNotifications -> subscribeUnreadNotificationsEmails
        AccountFlag.EmailUnreadConversations -> subscribeUnreadConversationsEmails
        AccountFlag.Newsletter -> subscribeNewsletter
    }

    fun with(flag: AccountFlag, value: Boolean): AccountSettings =
        withValue(flag, value).let { changed -> changed.copy(sentKeys = changed.sentKeys?.plus(flag.wire)) }

    private fun withValue(flag: AccountFlag, value: Boolean): AccountSettings = when (flag) {
        AccountFlag.ShowNsfw -> copy(showNsfw = value)
        AccountFlag.BlurNsfw -> copy(blurNsfw = value)
        AccountFlag.ShowControversial -> copy(showControversial = value)
        AccountFlag.ShowWarContent -> copy(showWarContent = value)
        AccountFlag.CensorSwearWords -> copy(censorSwearWords = value)
        AccountFlag.ShowRanksInComments -> copy(showRanksInComments = value)
        AccountFlag.AutomaticallyRunGifs -> copy(automaticallyRunGifs = value)
        AccountFlag.ShowSimilarPosts -> copy(showSimilarPosts = value)
        AccountFlag.ShowNotificationsBox -> copy(showNotificationsBox = value)
        AccountFlag.SubscribeWeeklyWrapped -> copy(subscribeWeeklyWrapped = value)
        AccountFlag.SubscribeUserMention -> copy(subscribeUserMentionNotifications = value)
        AccountFlag.SubscribePostComment -> copy(subscribePostCommentNotifications = value)
        AccountFlag.SubscribePostLike -> copy(subscribePostLikeNotifications = value)
        AccountFlag.SubscribeCommentLike -> copy(subscribeCommentLikeNotifications = value)
        AccountFlag.SubscribeNewFollower -> copy(subscribeNewFollowerNotifications = value)
        AccountFlag.SubscribeReflinkUsed -> copy(subscribeReflinkUsedNotifications = value)
        AccountFlag.SubscribeFollowedUserPost -> copy(subscribeFollowedUserPostNotifications = value)
        AccountFlag.SubscribeFollowedTagPost -> copy(subscribeFollowedTagPostNotifications = value)
        AccountFlag.SubscribeFollowedCommunityPost -> copy(subscribeFollowedCommunityPostNotifications = value)
        AccountFlag.EmailUnreadNotifications -> copy(subscribeUnreadNotificationsEmails = value)
        AccountFlag.EmailUnreadConversations -> copy(subscribeUnreadConversationsEmails = value)
        AccountFlag.Newsletter -> copy(subscribeNewsletter = value)
    }
}

enum class AccountFlagGroup { Content, Notifications }

enum class AccountFlag(val wire: String, val group: AccountFlagGroup) {
    ShowNsfw("show_nsfw", AccountFlagGroup.Content),
    BlurNsfw("blur_nsfw", AccountFlagGroup.Content),
    ShowControversial("show_controversial", AccountFlagGroup.Content),
    ShowWarContent("show_war_content", AccountFlagGroup.Content),
    CensorSwearWords("censor_swear_words", AccountFlagGroup.Content),
    ShowRanksInComments("show_ranks_in_comments", AccountFlagGroup.Content),
    AutomaticallyRunGifs("automatically_run_gifs", AccountFlagGroup.Content),
    ShowSimilarPosts("show_similar_posts", AccountFlagGroup.Content),
    ShowNotificationsBox("show_notifications_box", AccountFlagGroup.Notifications),
    SubscribeUserMention("subscribe_user_mention_notifications", AccountFlagGroup.Notifications),
    SubscribePostComment("subscribe_post_comment_notifications", AccountFlagGroup.Notifications),
    SubscribePostLike("subscribe_post_like_notifications", AccountFlagGroup.Notifications),
    SubscribeCommentLike("subscribe_comment_like_notifications", AccountFlagGroup.Notifications),
    SubscribeNewFollower("subscribe_new_follower_notifications", AccountFlagGroup.Notifications),
    SubscribeReflinkUsed("subscribe_reflink_used_notifications", AccountFlagGroup.Notifications),
    SubscribeFollowedUserPost("subscribe_followed_user_post_notifications", AccountFlagGroup.Notifications),
    SubscribeFollowedTagPost("subscribe_followed_tag_post_notifications", AccountFlagGroup.Notifications),
    SubscribeFollowedCommunityPost("subscribe_followed_community_post_notifications", AccountFlagGroup.Notifications),
    EmailUnreadNotifications("subscribe_unread_notifications_emails", AccountFlagGroup.Notifications),
    EmailUnreadConversations("subscribe_unread_conversations_emails", AccountFlagGroup.Notifications),
    Newsletter("subscribe_newsletter", AccountFlagGroup.Notifications),
    SubscribeWeeklyWrapped("subscribe_weekly_wrapped", AccountFlagGroup.Notifications),
}

@Serializable(with = AccountThemeSerializer::class)
enum class AccountTheme(val wire: String) {
    Light("light"),
    Dark("dark"),
    Unknown("unknown"),
    ;

    companion object {
        fun fromWire(value: String?): AccountTheme = entries.firstOrNull { it != Unknown && it.wire.equals(value?.trim(), ignoreCase = true) } ?: Unknown
    }
}

@Serializable(with = DefaultPostTypeSerializer::class)
enum class DefaultPostType(val wire: String) {
    All("all"),
    Article("article"),
    Discussion("discussion"),
    Unknown("unknown"),
    ;

    companion object {
        fun fromWire(value: String?): DefaultPostType = entries.firstOrNull { it != Unknown && it.wire.equals(value?.trim(), ignoreCase = true) } ?: Unknown
    }
}

@Serializable(with = DefaultSortSerializer::class)
enum class DefaultSort(val wire: String, private vararg val alsoWrittenAs: String) {
    Hot3h("hot-3h", "hot-3"),
    Hot6h("hot-6h", "hot-6"),
    Hot12h("hot-12h", "hot-12"),
    Hot24h("hot-24h", "hot-24"),
    Top1d("top-1d", "top-day"),
    Top7d("top-7d", "top-week"),
    Top30d("top-30d", "top-month"),
    New("new"),
    Homepage("homepage"),
    Followed("followed"),
    Random("rand"),
    Favorited("favorited"),
    Unknown("unknown"),
    ;

    companion object {
        fun fromWire(value: String?): DefaultSort {
            val text = value?.trim() ?: return Unknown
            return entries.firstOrNull { sort ->
                sort != Unknown && (sort.wire.equals(text, ignoreCase = true) || sort.alsoWrittenAs.any { it.equals(text, ignoreCase = true) })
            } ?: Unknown
        }
    }
}

internal abstract class WireEnumSerializer<E : Enum<E>>(
    name: String,
    private val parse: (String?) -> E,
    private val wire: (E) -> String,
) : KSerializer<E> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(name, PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): E {
        if (decoder !is JsonDecoder) return parse(decoder.decodeString())
        val primitive = decoder.decodeJsonElement() as? JsonPrimitive
        return parse(if (primitive == null || primitive is JsonNull) null else primitive.content)
    }

    override fun serialize(encoder: Encoder, value: E) = encoder.encodeString(wire(value))
}

internal object AccountThemeSerializer : WireEnumSerializer<AccountTheme>("pl.hejtownik.core.model.AccountTheme", AccountTheme::fromWire, AccountTheme::wire)

internal object DefaultPostTypeSerializer : WireEnumSerializer<DefaultPostType>("pl.hejtownik.core.model.DefaultPostType", DefaultPostType::fromWire, DefaultPostType::wire)

internal object DefaultSortSerializer : WireEnumSerializer<DefaultSort>("pl.hejtownik.core.model.DefaultSort", DefaultSort::fromWire, DefaultSort::wire)

internal object AccountSettingsWire : KSerializer<AccountSettings> {
    private val plain = AccountSettings.serializer()
    override val descriptor: SerialDescriptor = plain.descriptor

    override fun deserialize(decoder: Decoder): AccountSettings {
        val json = decoder as? JsonDecoder ?: throw SerializationException("AccountSettings can only be decoded from JSON")
        val element = json.decodeJsonElement().let { if (it is JsonArray && it.isEmpty()) JsonObject(emptyMap()) else it }
        val settings = json.json.decodeFromJsonElement(plain, element)
        val sent = (element as? JsonObject)?.filterValues { it !is JsonNull }?.keys.orEmpty()
        return settings.copy(sentKeys = sent)
    }

    override fun serialize(encoder: Encoder, value: AccountSettings) = encoder.encodeSerializableValue(plain, value)
}
