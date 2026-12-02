package pl.hejtownik.android.notifications

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.android.nav.cleanPostSlugOrNull
import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.core.model.Notification
import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.markdown.classifyHejtoLink
import java.net.URLDecoder

sealed interface NotificationTarget {
    data class Post(val slug: String) : NotificationTarget
    data class Profile(val username: String) : NotificationTarget

    data class Warning(val uuid: String?) : NotificationTarget

    data class Community(val slug: String) : NotificationTarget

    data object OwnProfile : NotificationTarget

    data object NotificationsList : NotificationTarget
}

private val CommunityAddress = Regex("""^(?:https?://[^/]+)?/(?:communities|spolecznosc|spolecznosci)/([^/?#]+)(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)
private val PlainId = Regex("""^[0-9A-Za-z][0-9A-Za-z-]{7,63}$""")
private val WarningUuidKeys = setOf("warning_uuid", "warninguuid")
private val ResourceIdKeys = setOf("resource_uuid", "resourceuuid", "resource_id", "resourceid")
private val WarningParents = setOf("warning", "resource", "subject", "target", "object", "entity", "item", "resource_params", "resourceparams", "params")

private const val MAX_DEPTH = 4

private const val MAX_VISITED = 400

private const val MAX_STRING = 2_048

private val ApiPath = Regex("""^(?:https?://api\.hejto\.pl)?/(posts|users)/([^/?#]+)(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)

private val PostSlugKeys = setOf("post_slug", "postslug", "post-slug")

private val ParamsKeys = setOf("resource_params", "resourceparams", "params")

private val PostLikeParents = setOf("post", "resource", "subject", "target", "object", "entity", "item") + ParamsKeys

private const val SenderKey = "sender"

private val FreeTextKeys = setOf(
    "excerpt", "content", "content_plain", "contentplain", "content_html", "contenthtml", "text", "body", "message",
    "description", "title", "html", "summary", "comment",
)

internal fun findTarget(notification: Notification, kind: NotificationKind): NotificationTarget? {
    val scan = Scan()
    notification.raw?.let { scan.walk(it, depth = 0, parentKey = "") }
    when (kind) {
        NotificationKind.Warning -> return NotificationTarget.Warning(scan.warningUuid)
        NotificationKind.Community -> return scan.bestCommunity()?.let { NotificationTarget.Community(it) }
        NotificationKind.Achievement -> return NotificationTarget.OwnProfile
        NotificationKind.System -> return NotificationTarget.NotificationsList
        else -> Unit
    }
    if (kind == NotificationKind.Follow) {
        notification.sender?.username?.let(::cleanUsernameOrNull)?.let { return NotificationTarget.Profile(it) }
        return scan.profile?.let { NotificationTarget.Profile(it) } ?: scan.bestPost()?.let { NotificationTarget.Post(it) }
    }
    return scan.bestPost()?.let { NotificationTarget.Post(it) }
}

private class Scan {
    private var visited = 0

    private var postPriority = Int.MAX_VALUE
    private var post: String? = null
    var profile: String? = null
        private set

    fun bestPost(): String? = post

    private var communityPriority = Int.MAX_VALUE
    private var community: String? = null
    private var warningPriority = Int.MAX_VALUE

    var warningUuid: String? = null
        private set

    fun bestCommunity(): String? = community

    private fun offerCommunity(priority: Int, slug: String) {
        if (priority < communityPriority) {
            communityPriority = priority
            community = slug
        }
    }

    private fun offerWarning(priority: Int, id: String) {
        if (priority < warningPriority && PlainId.matches(id)) {
            warningPriority = priority
            warningUuid = id
        }
    }

    private fun offerPost(priority: Int, slug: String) {
        if (priority < postPriority) {
            postPriority = priority
            post = slug
        }
    }

    fun walk(element: JsonElement, depth: Int, parentKey: String) {
        if (depth > MAX_DEPTH || visited >= MAX_VISITED) return
        visited++
        when (element) {
            is JsonObject -> for ((key, value) in element) {
                if (visited >= MAX_VISITED) return
                val lowerKey = key.lowercase()
                if (lowerKey in FreeTextKeys || lowerKey == SenderKey) continue
                if (value is JsonPrimitive) {
                    visited++
                    visitString(key, value, parentKey)
                } else {
                    walk(value, depth + 1, lowerKey)
                }
            }
            is JsonArray -> for (value in element) {
                if (visited >= MAX_VISITED) return
                if (value is JsonPrimitive) {
                    visited++
                    visitString(parentKey, value, parentKey)
                } else {
                    walk(value, depth + 1, parentKey)
                }
            }
            is JsonPrimitive -> Unit
        }
    }

    private fun visitString(key: String, value: JsonPrimitive, parentKey: String) {
        if (!value.isString) return
        val text = value.content
        if (text.isEmpty() || text.length > MAX_STRING) return
        val lowerKey = key.lowercase()
        when {
            lowerKey in PostSlugKeys -> cleanPostSlugOrNull(text)?.let { offerPost(2, it) }
            lowerKey == "slug" && parentKey in PostLikeParents -> cleanPostSlugOrNull(text)?.let { offerPost(3, it) }

            lowerKey == "post" && parentKey in ParamsKeys -> cleanPostSlugOrNull(text)?.let { offerPost(3, it) }
        }

        when {
            lowerKey in WarningUuidKeys -> offerWarning(1, text)
            lowerKey in ResourceIdKeys -> offerWarning(2, text)
            lowerKey == "uuid" && parentKey in WarningParents -> offerWarning(3, text)
        }
        when {
            lowerKey == "community_slug" || lowerKey == "communityslug" -> cleanPostSlugOrNull(text)?.let { offerCommunity(1, it) }
            lowerKey == "slug" && parentKey == "community" -> cleanPostSlugOrNull(text)?.let { offerCommunity(2, it) }
            lowerKey == "slug" && parentKey in PostLikeParents -> cleanPostSlugOrNull(text)?.let { offerCommunity(3, it) }
        }
        CommunityAddress.matchEntire(text.trim())?.let { match -> cleanPostSlugOrNull(decodeSegment(match.groupValues[1]))?.let { offerCommunity(1, it) } }
        when (val target = targetOfAddress(text)) {
            is NotificationTarget.Post -> offerPost(1, target.slug)
            null, is NotificationTarget.Warning, is NotificationTarget.Community, NotificationTarget.OwnProfile, NotificationTarget.NotificationsList -> Unit
            is NotificationTarget.Profile -> if (profile == null) profile = target.username
        }
    }
}

private fun targetOfAddress(address: String): NotificationTarget? {
    val text = address.trim()
    if (text.isEmpty() || (!text.startsWith("/") && !text.startsWith("http", ignoreCase = true) && !text.startsWith("www.", ignoreCase = true))) {
        return null
    }
    ApiPath.matchEntire(text)?.let { match ->
        val name = decodeSegment(match.groupValues[2])
        return when (match.groupValues[1].lowercase()) {
            "posts" -> cleanPostSlugOrNull(name)?.let(NotificationTarget::Post)
            else -> cleanUsernameOrNull(name)?.let(NotificationTarget::Profile)
        }
    }
    return when (val link = classifyHejtoLink(text)) {
        is HejtoLink.Post -> cleanPostSlugOrNull(link.slug)?.let(NotificationTarget::Post)
        is HejtoLink.Mention -> cleanUsernameOrNull(link.username)?.let(NotificationTarget::Profile)
        is HejtoLink.Tag, is HejtoLink.External -> null
    }
}

private fun decodeSegment(segment: String): String = try {

    URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
} catch (e: IllegalArgumentException) {
    segment
}

fun communityUrl(slug: String): String = "https://www.hejto.pl/spolecznosc/$slug"
