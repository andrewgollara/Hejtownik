@file:OptIn(ExperimentalSerializationApi::class)

package pl.hejtownik.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

internal object IsoInstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.IsoInstant", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Instant {
        val text = decoder.decodeString()
        return parseInstantOrNull(text) ?: throw SerializationException("Invalid ISO-8601 timestamp")
    }

    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
}

internal object LenientIsoInstantSerializer : KSerializer<Instant?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("pl.hejtownik.core.model.LenientIsoInstant", PrimitiveKind.STRING).nullable

    override fun deserialize(decoder: Decoder): Instant? {
        if (decoder is JsonDecoder) {
            val primitive = decoder.decodeJsonElement() as? JsonPrimitive
            return primitive?.takeIf { it.isString }?.let { parseInstantOrNull(it.content) }
        }
        return if (decoder.decodeNotNullMark()) parseInstantOrNull(decoder.decodeString()) else decoder.decodeNull()
    }

    override fun serialize(encoder: Encoder, value: Instant?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value.toString())
    }
}

private fun parseInstantOrNull(text: String): Instant? = try {
    Instant.parse(text)
} catch (e: IllegalArgumentException) {
    null
}
