package pl.hejtownik.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject


internal open class LenientListSerializer<T>(private val element: KSerializer<T>) : KSerializer<List<T>> {
    protected open val skipUnreadableElements: Boolean get() = false

    private val list by lazy { ListSerializer(element) }

    override val descriptor: SerialDescriptor get() = list.descriptor

    override fun deserialize(decoder: Decoder): List<T> {
        val json = decoder as? JsonDecoder ?: return list.deserialize(decoder)
        val elements = when (val value = json.decodeJsonElement()) {
            is JsonArray -> value
            is JsonObject -> value.phpListValues()
            else -> emptyList()
        }
        val result = ArrayList<T>(elements.size)
        elements.forEachIndexed { index, item ->
            try {
                result += json.json.decodeFromJsonElement(element, item)
            } catch (e: SerializationException) {
                if (!skipUnreadableElements) throw SerializationException("element $index: ${e.message}", e)
            }
        }
        return result
    }

    override fun serialize(encoder: Encoder, value: List<T>) = list.serialize(encoder, value)
}

internal class SkippingListSerializer<T>(element: KSerializer<T>) : LenientListSerializer<T>(element) {
    override val skipUnreadableElements: Boolean get() = true
}

internal fun JsonObject.phpListValues(): List<JsonElement> {
    if (isEmpty()) return emptyList()
    val indexed = entries.map { (key, value) -> (key.toIntOrNull()?.takeIf { it >= 0 } ?: return emptyList()) to value }
    return indexed.sortedBy { it.first }.map { it.second }
}
