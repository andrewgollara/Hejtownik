package pl.hejtownik.core.livewatch.source

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.model.phpListValues
import kotlin.time.Instant

data class ReadPage<T>(val items: List<T>, val total: Int, val limit: Int, val skipped: Int = 0)

internal class ReadPageSerializer<T>(
    private val item: KSerializer<T>,
    private val maxItems: Int = MAX_ITEMS,
    private val repair: (JsonObject) -> JsonObject = { it },
) : KSerializer<ReadPage<T>> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.livewatch.source.ReadPage", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): ReadPage<T> {
        val json = decoder as? JsonDecoder ?: throw SerializationException("a live page can only be decoded from JSON")
        val root = json.decodeJsonElement() as? JsonObject ?: throw SerializationException("the page is not an object")
        val total = root.count("total") ?: throw SerializationException("the page has no total")
        val embedded = root["_embedded"] as? JsonObject ?: throw SerializationException("the page has no _embedded")
        val elements = when (val list = embedded["items"]) {
            is JsonArray -> list
            is JsonObject -> list.phpListValues()
            else -> emptyList()
        }
        val items = ArrayList<T>()
        var skipped = 0
        for (element in elements.take(maxItems)) {
            val obj = element as? JsonObject
            if (obj == null) {
                skipped++
                continue
            }
            try {
                items += json.json.decodeFromJsonElement(item, repair(obj))
            } catch (_: SerializationException) {
                skipped++
            } catch (_: IllegalArgumentException) {
                skipped++
            }
        }
        return ReadPage(items, total, root.count("limit") ?: 0, skipped)
    }

    override fun serialize(encoder: Encoder, value: ReadPage<T>) = throw SerializationException("a live page is read only")

    private fun JsonObject.count(key: String): Int? = (this[key] as? JsonPrimitive)?.content?.trim()?.toIntOrNull()?.takeIf { it >= 0 }

    companion object {
        const val MAX_ITEMS = 100
    }
}

internal fun repairingCreatedAt(now: () -> Instant): (JsonObject) -> JsonObject = { obj ->
    val raw = (obj["created_at"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    val readable = raw != null && try {
        Instant.parse(raw)
        true
    } catch (_: IllegalArgumentException) {
        false
    }
    if (readable) obj else JsonObject(obj + ("created_at" to JsonPrimitive(now().toString())))
}
