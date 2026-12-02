package pl.hejtownik.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable(with = PostTypeSerializer::class)
enum class PostType(val wire: String) {
    Discussion("discussion"),
    Article("article"),
    Link("link"),
    Offer("offer"),
    Unknown("unknown"),
    ;

    companion object {

        fun fromWire(value: String?): PostType =
            entries.firstOrNull { it != Unknown && it.wire.equals(value, ignoreCase = true) } ?: Unknown
    }
}

internal object PostTypeSerializer : KSerializer<PostType> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.PostType", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): PostType = PostType.fromWire(decoder.decodeString())

    override fun serialize(encoder: Encoder, value: PostType) = encoder.encodeString(value.wire)
}
