package pl.hejtownik.android.notifications

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import pl.hejtownik.core.model.Notification

internal const val SHAPE_SAMPLE = 3

private const val ENUM_MAX = 32
private val EnumLike = Regex("""[a-z][a-z0-9_-]*""")

private val EnumFields = setOf("type", "group_type", "status", "resource_name", "resource_action")

private const val CountField = "unread_count"

fun describeShapes(notifications: List<Notification>): String =
    notifications.mapNotNull { it.raw }.take(SHAPE_SAMPLE).mapIndexed { i, raw -> "#${i + 1} ${describe(raw, "")}" }.joinToString("\n")

private fun describe(element: JsonElement, key: String): String = when (element) {
    is JsonNull -> "null"
    is JsonObject -> element.entries.joinToString(prefix = "{", postfix = "}", separator = ", ") { (k, v) -> "$k: ${describe(v, k.lowercase())}" }
    is JsonArray -> "list(${element.size})" + element.firstOrNull()?.let { " of " + describe(it, key) }.orEmpty()
    is JsonPrimitive -> when {
        element.booleanOrNull != null && !element.isString -> "bool=${element.content}"
        !element.isString -> if (key == CountField) "number=${element.content}" else "number"
        key in EnumFields && element.content.length <= ENUM_MAX && EnumLike.matches(element.content) -> "string=${element.content}"
        else -> "string"
    }
}
