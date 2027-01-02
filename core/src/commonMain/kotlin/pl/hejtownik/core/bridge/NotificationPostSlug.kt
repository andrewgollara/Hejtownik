package pl.hejtownik.core.bridge

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.model.Notification

private const val MAX_DEPTH = 4
private const val MAX_VISITED = 400
private const val MAX_STRING = 2_048
private const val MAX_SLUG = 200

private const val SENDER_KEY = "sender"

private val FreeTextKeys = setOf(
    "excerpt", "content", "content_plain", "contentplain", "content_html", "contenthtml", "text", "body", "message",
    "description", "title", "html", "summary", "comment",
)

private val ParamsKeys = setOf("resource_params", "resourceparams", "params")
private val PostLikeParents = setOf("post", "resource", "subject", "target", "object", "entity", "item") + ParamsKeys
private val PostSlugKeys = setOf("post_slug", "postslug", "post-slug")

private val PostAddress = Regex(
    """^(?:https?://(?:www\.|api\.)?hejto\.pl)?/(?:wpis|posts)/([^/?#]+)(?:[/?#].*)?$""",
    RegexOption.IGNORE_CASE,
)

internal fun Notification.postSlug(): String? {
    val scan = SlugScan()
    raw?.let { scan.walk(it, depth = 0, parentKey = "") }
    return scan.best
}

internal fun isPlainSlug(raw: String): Boolean =
    raw.isNotEmpty() && raw.length <= MAX_SLUG && raw != "." && raw != ".." && raw.all { it.isLetterOrDigit() || it in "-_.~" }

private class SlugScan {
    private var visited = 0
    private var priority = Int.MAX_VALUE
    var best: String? = null
        private set

    private fun offer(rank: Int, slug: String) {
        if (rank < priority && isPlainSlug(slug)) {
            priority = rank
            best = slug
        }
    }

    fun walk(element: JsonElement, depth: Int, parentKey: String) {
        if (depth > MAX_DEPTH || visited >= MAX_VISITED) return
        visited++
        when (element) {
            is JsonObject -> for ((key, value) in element) {
                if (visited >= MAX_VISITED) return
                val lowerKey = key.lowercase()
                if (lowerKey in FreeTextKeys || lowerKey == SENDER_KEY) continue
                if (value is JsonPrimitive) {
                    visited++
                    visit(lowerKey, value, parentKey)
                } else {
                    walk(value, depth + 1, lowerKey)
                }
            }
            is JsonArray -> for (value in element) {
                if (visited >= MAX_VISITED) return
                if (value is JsonPrimitive) {
                    visited++
                    visit(parentKey, value, parentKey)
                } else {
                    walk(value, depth + 1, parentKey)
                }
            }
            is JsonPrimitive -> Unit
        }
    }

    private fun visit(key: String, value: JsonPrimitive, parentKey: String) {
        if (!value.isString) return
        val text = value.content
        if (text.isEmpty() || text.length > MAX_STRING) return
        when {
            key in PostSlugKeys -> offer(2, text)
            key == "slug" && parentKey in PostLikeParents -> offer(3, text)
            key == "post" && parentKey in ParamsKeys -> offer(3, text)
        }
        PostAddress.matchEntire(text.trim())?.let { offer(1, it.groupValues[1]) }
    }
}
