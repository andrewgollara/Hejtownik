package pl.hejtownik.core.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import pl.hejtownik.core.model.LenientListSerializer
import pl.hejtownik.core.model.PrivateContentSerializer
import pl.hejtownik.core.model.sanitizedDecodingError

data class OffsetPage<T>(
    val offset: Int,
    val limit: Int,
    val total: Int?,
    val items: List<T>,
) {

    val nextOffset: Int?
        get() {
            if (items.isEmpty()) return null
            val next = offset + items.size
            return if (total != null && next >= total) null else next
        }

    companion object {

        fun <T> serializer(item: KSerializer<T>): KSerializer<OffsetPage<T>> = OffsetPageSerializer(item)
    }
}

internal class OffsetPageSerializer<T>(private val item: KSerializer<T>) : KSerializer<OffsetPage<T>>, PrivateContentSerializer {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("pl.hejtownik.core.api.OffsetPage")

    override fun deserialize(decoder: Decoder): OffsetPage<T> {
        val json = decoder as? JsonDecoder ?: throw SerializationException("OffsetPage needs JSON")
        try {
            val root = json.decodeJsonElement() as? JsonObject ?: throw SerializationException("unreadable JSON (not an object)")
            val limit = root.int("limit")?.coerceAtLeast(0) ?: 0
            val offset = root.int("offset")?.coerceAtLeast(0)
                ?: root.int("page")?.let { (it - 1).coerceAtLeast(0).toLong() * limit }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
                ?: 0
            val items = ((root["_embedded"] as? JsonObject)?.get("items")) ?: JsonNull
            return OffsetPage(
                offset = offset,
                limit = limit,
                total = root.int("total")?.coerceAtLeast(0),
                items = json.json.decodeFromJsonElement(LenientListSerializer(item), items),
            )
        } catch (e: SerializationException) {
            throw sanitizedDecodingError(e)
        } catch (e: IllegalArgumentException) {
            throw sanitizedDecodingError(e)
        }
    }

    override fun serialize(encoder: Encoder, value: OffsetPage<T>) = throw SerializationException("OffsetPage is read-only")

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull
}
