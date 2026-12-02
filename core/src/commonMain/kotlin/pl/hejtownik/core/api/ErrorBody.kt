package pl.hejtownik.core.api

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlin.time.Duration

internal data class ErrorBody(
    val title: String?,
    val detail: String?,
    val status: Int?,
    val fields: Map<String, List<String>> = emptyMap(),
)

internal object ErrorBodyParser {
    private const val MAX_TEXT = 200
    private const val MAX_FIELDS = 20
    private const val MAX_MESSAGES = 5
    private const val MAX_DEPTH = 4

    fun parse(text: String, json: Json = HejtoJson.default): ErrorBody? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("<")) return null
        if (trimmed.startsWith("{")) {
            val obj = parseObject(trimmed, json) ?: return plainText(trimmed)
            val title = obj.string("title")
            val detail = obj.string("detail") ?: obj.string("message")
            val status = (obj["status"] as? JsonPrimitive)?.intOrNull
            val fields = fieldErrors(obj)
            if (title == null && detail == null && status == null && fields.isEmpty()) return null
            return ErrorBody(title = title, detail = detail, status = status, fields = fields)
        }
        if (trimmed.startsWith("[")) return null
        return plainText(trimmed)
    }

    private fun fieldErrors(obj: JsonObject): Map<String, List<String>> {
        val result = LinkedHashMap<String, List<String>>()
        when (val errors = obj["errors"]) {
            is JsonObject -> for ((key, value) in errors) {
                if (result.size >= MAX_FIELDS) break
                val messages = messagesOf(value)
                if (messages.isNotEmpty()) result[key.trim().lowercase()] = messages
            }
            is JsonArray -> messagesOf(errors).takeIf { it.isNotEmpty() }?.let { result[""] = it }
            else -> Unit
        }
        (obj["violations"] as? JsonArray)?.forEach { violation ->
            val entry = violation as? JsonObject ?: return@forEach
            val message = (entry["message"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.bounded() ?: return@forEach
            val key = (entry["propertyPath"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty().trim().lowercase()
            if (result.size < MAX_FIELDS || key in result) result[key] = ((result[key] ?: emptyList()) + message).take(MAX_MESSAGES)
        }
        return result
    }

    private fun messagesOf(element: JsonElement, depth: Int = 0): List<String> {
        if (depth > MAX_DEPTH) return emptyList()
        val found = when (element) {
            is JsonPrimitive -> listOfNotNull(element.takeIf { it.isString }?.content?.bounded()?.takeIf { it.isNotBlank() })
            is JsonArray -> element.flatMap { messagesOf(it, depth + 1) }
            is JsonObject -> element.values.flatMap { messagesOf(it, depth + 1) }
        }
        return found.take(MAX_MESSAGES)
    }

    private fun plainText(text: String): ErrorBody = ErrorBody(title = null, detail = text.bounded(), status = null)

    private fun parseObject(text: String, json: Json): JsonObject? = try {
        json.parseToJsonElement(text) as? JsonObject
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.bounded()

    private fun String.bounded(): String {
        if (length <= MAX_TEXT) return this
        val cut = if (this[MAX_TEXT - 1].isHighSurrogate()) MAX_TEXT - 1 else MAX_TEXT
        return substring(0, cut)
    }
}

internal fun apiErrorFor(status: Int, body: ErrorBody?, retryAfter: Duration?): ApiError = when (status) {
    401 -> ApiError.Unauthorized
    403 -> ApiError.Forbidden
    404 -> ApiError.NotFound
    409 -> ApiError.Conflict
    423 -> ApiError.Locked
    429 -> ApiError.RateLimited(retryAfter)
    in 300..399, in 500..599 -> ApiError.Server(status)
    else -> ApiError.Validation(body?.detail ?: body?.title ?: "HTTP $status", body?.fields.orEmpty())
}
