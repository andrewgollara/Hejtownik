package pl.hejtownik.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlin.time.Instant

@Serializable
data class Notification(
    val uuid: String,
    val type: String,
    @Serializable(with = IsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant,
    @SerialName("group_type") val groupType: String? = null,
    val excerpt: String? = null,
    val status: String? = null,
    @Serializable(with = LenientUserSummary::class) val sender: UserSummary? = null,
    @SerialName("resource_name") val resourceName: String? = null,
    @SerialName("resource_action") val resourceAction: String? = null,
    val content: String? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("read_at")
    val readAt: Instant? = null,

    @Serializable(with = LenientCount::class) @SerialName("unread_count") val unreadCount: Int? = null,

    val raw: JsonObject? = null,
) {
    val isRead: Boolean get() = readAt != null
}

internal object NotificationRawSerializer : JsonTransformingSerializer<Notification>(Notification.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonObject) JsonObject(element + ("raw" to element)) else element
}

@Serializable
data class PostNotification(
    val uuid: String,
    @Serializable(with = LenientText::class) val type: String? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant? = null,
    @Serializable(with = LenientText::class) @SerialName("comment_uuid") val commentUuid: String? = null,
    @Serializable(with = LenientText::class) val excerpt: String? = null,
    @Serializable(with = LenientText::class) @SerialName("resource_name") val resourceName: String? = null,
    @Serializable(with = LenientText::class) @SerialName("resource_action") val resourceAction: String? = null,
    @Serializable(with = LenientUserSummary::class) val sender: UserSummary? = null,
)
