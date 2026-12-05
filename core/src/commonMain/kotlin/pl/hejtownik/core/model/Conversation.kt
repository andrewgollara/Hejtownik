@file:OptIn(ExperimentalSerializationApi::class)

package pl.hejtownik.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.time.Instant

@Serializable(with = ConversationStatusSerializer::class)
sealed interface ConversationStatus {
    data object Active : ConversationStatus
    data object Archived : ConversationStatus

    data object Left : ConversationStatus
    data object Blocked : ConversationStatus
    data class Unknown(val raw: String) : ConversationStatus
}

internal object ConversationStatusSerializer : KSerializer<ConversationStatus> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.ConversationStatus", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): ConversationStatus {
        val text = if (decoder is JsonDecoder) {
            (decoder.decodeJsonElement() as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content
        } else {
            decoder.decodeString()
        }.orEmpty()
        return when (text) {
            "active" -> ConversationStatus.Active
            "archived" -> ConversationStatus.Archived
            "leaved" -> ConversationStatus.Left
            "blocked" -> ConversationStatus.Blocked
            else -> ConversationStatus.Unknown(text.take(MAX_RAW_STATUS))
        }
    }

    override fun serialize(encoder: Encoder, value: ConversationStatus) = encoder.encodeString(
        when (value) {
            ConversationStatus.Active -> "active"
            ConversationStatus.Archived -> "archived"
            ConversationStatus.Left -> "leaved"
            ConversationStatus.Blocked -> "blocked"
            is ConversationStatus.Unknown -> value.raw
        },
    )

    private const val MAX_RAW_STATUS = 40
}

enum class AttachmentType { Image, Video, Other }

internal object AttachmentTypeSerializer : KSerializer<AttachmentType> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.AttachmentType", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): AttachmentType {
        val text = if (decoder is JsonDecoder) {
            (decoder.decodeJsonElement() as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content
        } else {
            decoder.decodeString()
        }
        return when (text) {
            "image" -> AttachmentType.Image
            "video" -> AttachmentType.Video
            else -> AttachmentType.Other
        }
    }

    override fun serialize(encoder: Encoder, value: AttachmentType) = encoder.encodeString(value.name.lowercase())
}

@Serializable
data class MessageAttachment(
    @Serializable(with = AttachmentTypeSerializer::class) val type: AttachmentType = AttachmentType.Other,
    val uuid: String,
    @Serializable(with = EmptyArrayAsEmptyMap::class) val urls: Map<String, String> = emptyMap(),
) {

    fun asImage(): ImageRef = ImageRef(urls = urls, uuid = uuid, type = "image")
}

@Serializable
data class ConversationMessage(
    val uuid: String,
    @Serializable(with = LenientUserSummary::class) val author: UserSummary? = null,
    @Serializable(with = LenientMessageText::class) val content: String = "",
    @Serializable(with = LenientText::class) val excerpt: String? = null,
    @Serializable(with = SkippingListSerializer::class) val attachments: List<MessageAttachment> = emptyList(),
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant? = null,
) {
    override fun toString(): String = "ConversationMessage(uuid=$uuid)"
}

@Serializable
data class ConversationParticipant(
    @Serializable(with = LenientUserSummary::class) val user: UserSummary? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("read_at")
    val readAt: Instant? = null,
) {

    override fun toString(): String = "ConversationParticipant"
}

@Serializable
data class Conversation(
    val uuid: String,
    val status: ConversationStatus = ConversationStatus.Unknown(""),
    @Serializable(with = LenientReadFlag::class) @SerialName("is_read") val isRead: Boolean = true,
    @Serializable(with = SkippingListSerializer::class) val participants: List<ConversationParticipant> = emptyList(),
    @Serializable(with = LenientLastMessage::class) @SerialName("last_message") val lastMessage: ConversationMessage? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("updated_at")
    val updatedAt: Instant? = null,
) {
    override fun toString(): String = "Conversation(uuid=$uuid)"
}

fun Conversation.counterpart(me: String): UserSummary? =
    participants.firstNotNullOfOrNull { participant -> participant.user?.takeIf { !it.username.equals(me, ignoreCase = true) } }

data class SentMessage(val uuid: String?) {
    override fun toString(): String = "SentMessage(uuid=$uuid)"
}

sealed interface MessagingAccess {
    data object Unknown : MessagingAccess
    data object Verified : MessagingAccess

    data class NoAccess(val at: Instant?) : MessagingAccess
}

internal object LenientLastMessage : OptionalBlock<ConversationMessage>(ConversationMessage.serializer())

internal object LenientReadFlag : KSerializer<Boolean> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.LenientReadFlag", PrimitiveKind.BOOLEAN)

    override fun deserialize(decoder: Decoder): Boolean {
        if (decoder !is JsonDecoder) return decoder.decodeBoolean()
        val primitive = decoder.decodeJsonElement() as? JsonPrimitive ?: return true
        if (primitive is JsonNull) return true
        return primitive.booleanOrNull ?: when (primitive.content) {
            "1" -> true
            "0" -> false
            else -> true
        }
    }

    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
}

internal object LenientMessageText : KSerializer<String> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.LenientMessageText", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        if (decoder !is JsonDecoder) return decoder.decodeString()
        val primitive = decoder.decodeJsonElement() as? JsonPrimitive ?: return ""
        return if (primitive is JsonNull) "" else primitive.content
    }

    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
}
