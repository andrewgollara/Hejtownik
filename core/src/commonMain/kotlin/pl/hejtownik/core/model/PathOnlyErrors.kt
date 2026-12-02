package pl.hejtownik.core.model

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

internal fun sanitizedDecodingError(e: Exception): SerializationException {
    val message = e.message.orEmpty()

    if (e is SerializationException && message.startsWith(SANITIZED_PREFIX)) return e
    val element = ELEMENT_INDEX.find(message)?.groupValues?.get(1)
    val path = JSON_PATH.find(message)?.groupValues?.get(1)?.let(::structuralPath)
    val where = listOfNotNull(element?.let { "item $it" }, path?.let { "path $it" }).joinToString(", ")
    return SerializationException(if (where.isEmpty()) SANITIZED_PREFIX else "$SANITIZED_PREFIX ($where)")
}

private fun structuralPath(raw: String): String {
    val out = StringBuilder("$")
    for (token in PATH_TOKEN.findAll(raw.removePrefix("$")).take(MAX_PATH_TOKENS)) {
        val key = token.groupValues[1]
        val index = token.groupValues[2]
        if (index.isNotEmpty()) out.append('[').append(index.take(6)).append(']') else out.append('.').append(if (key in KNOWN_KEYS) key else "*")
    }
    return out.toString()
}

private val KNOWN_KEYS = setOf(
    "offset", "limit", "total", "page", "pages", "_embedded", "_links", "items",
    "uuid", "status", "is_read", "participants", "user", "read_at", "last_message", "author", "content", "excerpt",
    "attachments", "type", "created_at", "updated_at",
    "username", "avatar", "current_rank", "current_color", "verified", "sponsor", "ex_sponsor",
)

private val ELEMENT_INDEX = Regex("""^element (\d{1,6}):""")
private val JSON_PATH = Regex("""at path: (\$\S*)""")
private val PATH_TOKEN = Regex("""\.([^.\[\]]*)|\[(\d*)]""")
private const val MAX_PATH_TOKENS = 12
private const val SANITIZED_PREFIX = "unreadable JSON"

internal interface PrivateContentSerializer

internal class PathOnlyErrors<T>(private val inner: KSerializer<T>) : KSerializer<T>, PrivateContentSerializer {
    override val descriptor: SerialDescriptor get() = inner.descriptor

    override fun deserialize(decoder: Decoder): T = try {
        inner.deserialize(decoder)
    } catch (e: SerializationException) {
        throw sanitizedDecodingError(e)
    } catch (e: IllegalArgumentException) {
        throw sanitizedDecodingError(e)
    }

    override fun serialize(encoder: Encoder, value: T) = inner.serialize(encoder, value)
}

internal fun <T> pathOnly(inner: KSerializer<T>): DeserializationStrategy<T> = PathOnlyErrors(inner)
