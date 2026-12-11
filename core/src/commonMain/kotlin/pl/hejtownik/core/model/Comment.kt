@file:OptIn(ExperimentalSerializationApi::class)

package pl.hejtownik.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

@Serializable
data class Comment(
    val uuid: String,
    val content: String = "",
    @SerialName("content_plain") val contentPlain: String = "",
    @Serializable(with = SkippingListSerializer::class) val images: List<ImageRef> = emptyList(),
    val author: UserSummary,
    @Serializable(with = IsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("updated_at")
    val updatedAt: Instant? = null,
    @Serializable(with = CommentParentSerializer::class)
    val parent: String? = null,
    @SerialName("num_likes") val numLikes: Int = 0,
    @SerialName("is_liked") val isLiked: Boolean = false,
    @SerialName("post_slug") val postSlug: String? = null,

    @Serializable(with = LenientCommentPost::class) val post: CommentPost? = null,
    @Serializable(with = LenientText::class) val status: String? = null,
    @SerialName("likes_enabled") val likesEnabled: Boolean = true,
    @SerialName("explicit_language") val explicitLanguage: Boolean = false,
    @Serializable(with = SkippingListSerializer::class) val replies: List<Comment> = emptyList(),

    @Serializable(with = LenientPendingReports::class) @SerialName("pending_reports") val pendingReports: PendingReports? = null,
    @Serializable(with = LenientCount::class) @SerialName("num_reports") val numReports: Int? = null,
    @SerialName("is_reported") val isReported: Boolean = false,
    @Serializable(with = LenientActorName::class) @SerialName("deleted_by") val deletedBy: String? = null,
    @Serializable(with = LenientText::class) @SerialName("deleted_reason") val deletedReason: String? = null,
) {

    val isDeleted: Boolean get() = status.equals(STATUS_DELETED, ignoreCase = true)

    val deletion: DeletionInfo? get() = if (isDeleted) DeletionInfo(deletedBy, deletedReason?.trim()?.takeIf { it.isNotEmpty() }) else null
}

@Serializable
data class CommentPost(
    @Serializable(with = LenientText::class) val slug: String? = null,
    @Serializable(with = LenientText::class) val title: String? = null,
    @Serializable(with = LenientText::class) val excerpt: String? = null,
)

internal object LenientCommentPost : OptionalBlock<CommentPost>(CommentPost.serializer())

internal object CommentParentSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("pl.hejtownik.core.model.CommentParent", PrimitiveKind.STRING).nullable

    override fun deserialize(decoder: Decoder): String? {
        val json = decoder as? JsonDecoder ?: throw SerializationException("Comment.parent can only be decoded from JSON")
        return when (val element = json.decodeJsonElement()) {
            is JsonPrimitive -> if (element.isString) element.content.takeIf { it.isNotEmpty() } else null
            is JsonObject -> (element["uuid"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }
            else -> null
        }
    }

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

fun Comment.threadSize(): Int {
    var count = 0
    val pending = ArrayList<Comment>()
    pending += this
    while (pending.isNotEmpty()) {
        val comment = pending.removeAt(pending.lastIndex)
        count++
        pending.addAll(comment.replies)
    }
    return count
}
