@file:OptIn(ExperimentalSerializationApi::class)

package pl.hejtownik.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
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
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.intOrNull

internal abstract class OptionalBlock<T : Any>(private val inner: KSerializer<T>) : KSerializer<T?> {
    override val descriptor: SerialDescriptor = inner.descriptor.nullable

    override fun deserialize(decoder: Decoder): T? {
        val json = decoder as? JsonDecoder ?: return decoder.decodeNullableSerializableValue(inner)
        val element = json.decodeJsonElement()
        if (element is JsonNull || (element is JsonArray && element.isEmpty()) || (element is JsonObject && element.isEmpty())) return null
        return try {
            json.json.decodeFromJsonElement(inner, element)
        } catch (e: SerializationException) {
            null
        }
    }

    override fun serialize(encoder: Encoder, value: T?) {
        if (value == null) encoder.encodeNull() else encoder.encodeSerializableValue(inner, value)
    }
}

internal object LenientImageRef : OptionalBlock<ImageRef>(ImageRef.serializer())

internal object LenientLinkImage : OptionalBlock<LinkImage>(LinkImage.serializer())

internal object LenientPostVideo : OptionalBlock<PostVideo>(PostVideo.serializer())

internal object LenientCommunityRef : OptionalBlock<CommunityRef>(CommunityRef.serializer())

internal object LenientCommunityCategory : OptionalBlock<CommunityCategory>(CommunityCategory.serializer())

internal object LenientUserSummary : OptionalBlock<UserSummary>(UserSummary.serializer())

internal object LenientUserStats : OptionalBlock<UserStats>(UserStats.serializer())

internal object LenientUserNote : OptionalBlock<UserNote>(UserNote.serializer())

internal object EmptyArrayAsEmptyMap : JsonTransformingSerializer<Map<String, String>>(MapSerializer(String.serializer(), String.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement = if (element is JsonArray && element.isEmpty()) JsonObject(emptyMap()) else element
}

internal object LenientText : KSerializer<String?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.LenientText", PrimitiveKind.STRING).nullable

    override fun deserialize(decoder: Decoder): String? {
        if (decoder !is JsonDecoder) return decoder.decodeString()
        val primitive = decoder.decodeJsonElement() as? JsonPrimitive ?: return null
        return if (primitive is JsonNull) null else primitive.content
    }

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

internal object LenientCount : KSerializer<Int?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.LenientCount", PrimitiveKind.INT).nullable

    override fun deserialize(decoder: Decoder): Int? {
        if (decoder !is JsonDecoder) return decoder.decodeInt()
        val primitive = decoder.decodeJsonElement() as? JsonPrimitive ?: return null
        return if (primitive is JsonNull || primitive.isString) null else primitive.intOrNull
    }

    override fun serialize(encoder: Encoder, value: Int?) {
        if (value == null) encoder.encodeNull() else encoder.encodeInt(value)
    }
}
