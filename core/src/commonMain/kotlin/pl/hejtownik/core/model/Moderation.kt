package pl.hejtownik.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class PendingReports(
    @Serializable(with = LenientCount::class) val pending: Int? = null,
    @Serializable(with = SkippingListSerializer::class) val reasons: List<String> = emptyList(),
    val automoderator: Boolean = false,
    @Serializable(with = LenientCount::class) @SerialName("comments_pending") val commentsPending: Int? = null,
) {

    val pendingCount: Int get() = (pending ?: 0).coerceAtLeast(0)

    val commentsPendingCount: Int get() = (commentsPending ?: 0).coerceAtLeast(0)

    val hasAny: Boolean get() = pendingCount > 0 || commentsPendingCount > 0
}

internal object LenientPendingReports : OptionalBlock<PendingReports>(PendingReports.serializer())

@OptIn(ExperimentalSerializationApi::class)
internal object LenientActorName : KSerializer<String?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.LenientActorName", PrimitiveKind.STRING).nullable

    override fun deserialize(decoder: Decoder): String? {
        if (decoder !is JsonDecoder) return decoder.decodeString()
        return when (val element = decoder.decodeJsonElement()) {
            is JsonNull -> null
            is JsonPrimitive -> if (element.isString) element.content.trim().takeIf { it.isNotEmpty() } else null
            is JsonObject -> (element["username"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
            is JsonArray -> null
        }
    }

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

data class DeletionInfo(val by: String?, val reason: String?) {
    override fun toString(): String = "DeletionInfo(by=${by != null}, reason=${reason != null})"
}

internal const val STATUS_DELETED = "deleted"

@OptIn(ExperimentalSerializationApi::class)
internal object LenientRoles : KSerializer<List<String>> {
    override val descriptor: SerialDescriptor = SkippingListSerializer(String.serializer()).descriptor

    override fun deserialize(decoder: Decoder): List<String> {
        if (decoder !is JsonDecoder) return emptyList()
        val element = decoder.decodeJsonElement()
        if (element is JsonPrimitive) return if (element.isString) listOf(element.content) else emptyList()
        val items: Collection<JsonElement> = when (element) {
            is JsonArray -> element
            is JsonObject -> element.values
            else -> emptyList()
        }
        return items.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
    }

    override fun serialize(encoder: Encoder, value: List<String>) =
        SkippingListSerializer(String.serializer()).serialize(encoder, value)
}
