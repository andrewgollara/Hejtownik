package pl.hejtownik.android.notifications

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.android.feed.clipExcerpt
import pl.hejtownik.android.feed.formatRelativeTime
import pl.hejtownik.android.feed.httpsOrNull
import pl.hejtownik.core.model.Notification
import pl.hejtownik.designsystem.text.cleanExcerpt
import java.time.ZoneId
import kotlin.time.Instant

enum class NotificationKind {
    Comment, Like, Follow, Mention,

    Post,

    Warning,

    Community,

    Achievement,

    System,
    Other,
}

data class NotificationItem(
    val id: String,
    val kind: NotificationKind,
    val title: String,
    val excerpt: String?,
    val unread: Boolean,
    val timeLabel: String,
    val createdAt: Instant,
    val target: NotificationTarget?,
    val senderName: String? = null,
    val senderAvatarUrl: String? = null,
    val groupCount: Int = 1,
    val day: NotificationDay = NotificationDay.Earlier,
)

enum class NotificationDay { Today, Yesterday, Earlier }

data class NotificationDayGroup(val day: NotificationDay, val items: List<NotificationItem>)

fun notificationDayOf(createdAt: Instant, now: Instant, zone: ZoneId): NotificationDay {
    val today = java.time.Instant.ofEpochMilli(now.toEpochMilliseconds()).atZone(zone).toLocalDate()
    val day = java.time.Instant.ofEpochMilli(createdAt.toEpochMilliseconds()).atZone(zone).toLocalDate()
    return when {
        !day.isBefore(today) -> NotificationDay.Today
        day == today.minusDays(1) -> NotificationDay.Yesterday
        else -> NotificationDay.Earlier
    }
}

fun groupByDay(items: List<NotificationItem>): List<NotificationDayGroup> =
    NotificationDay.entries.mapNotNull { day -> items.filter { it.day == day }.takeIf { it.isNotEmpty() }?.let { NotificationDayGroup(day, it) } }

interface NotificationStrings : RelativeTimeStrings {
    fun title(kind: NotificationKind, sender: String?): String
}

internal const val EXCERPT_LIMIT = 160

private const val SCAN_LIMIT = 2_000

private const val AVATAR_MIN_WIDTH = 128

private const val SENDER_LIMIT = 40

private val Markup = Regex("""<(/?)([a-zA-Z!][a-zA-Z0-9]*)[^>]*(?:>|$)|</[^>]*(?:>|$)""")
private val InlineTags = setOf("a", "b", "i", "u", "s", "em", "strong", "span", "code", "mark", "small", "sub", "sup", "del", "ins")
private val SpaceBeforePunctuation = Regex("""\s+([,.;:!?])""")
private val Blanks = Regex("""\s+""")
private val ReadStatuses = setOf("read", "seen", "viewed", "opened")
private val ReadFlags = listOf("is_read", "read", "isread", "seen")

fun Notification.toItem(now: Instant, zone: ZoneId, strings: NotificationStrings): NotificationItem = try {
    val kind = kindOf(this)
    NotificationItem(
        id = uuid,
        kind = kind,
        title = strings.title(kind, sender?.username?.let(::cleanSender)),
        excerpt = (excerpt ?: content)?.let(::plainExcerpt),
        unread = isUnread(this),
        timeLabel = formatRelativeTime(createdAt, now, zone, strings),
        createdAt = createdAt,
        target = findTarget(this, kind),
        senderName = sender?.username?.let(::cleanSender),
        senderAvatarUrl = sender?.avatar?.bestFor(AVATAR_MIN_WIDTH)?.httpsOrNull(),
        groupCount = (unreadCount ?: 1).coerceAtLeast(1),
        day = notificationDayOf(createdAt, now, zone),
    )
} catch (e: Exception) {
    NotificationItem(id = uuid, kind = NotificationKind.Other, title = strings.title(NotificationKind.Other, null), excerpt = null, unread = true, timeLabel = "", createdAt = createdAt, target = null)
}

private fun siteKindOf(notification: Notification): NotificationKind? {
    fun exact(label: String?): NotificationKind? = when (label?.trim()?.lowercase()) {
        "user_warning" -> NotificationKind.Warning
        "community" -> NotificationKind.Community
        "user_achievement" -> NotificationKind.Achievement
        "system" -> NotificationKind.System
        else -> null
    }
    if (notification.type.trim().equals("system", ignoreCase = true)) return NotificationKind.System
    exact(notification.resourceName)?.let { return it }
    exact(notification.type)?.let { return it }
    for (label in listOfNotNull(notification.type, notification.resourceName)) {
        val text = label.lowercase()
        if ("warning" in text) return NotificationKind.Warning
        if ("achievement" in text) return NotificationKind.Achievement
    }
    return null
}

private fun kindOf(notification: Notification): NotificationKind {
    siteKindOf(notification)?.let { return it }
    val labels = listOfNotNull(notification.type, notification.resourceName, notification.resourceAction, notification.groupType)
    var kind = NotificationKind.Other
    for (label in labels) {
        kind = kindOfLabel(label)
        if (kind != NotificationKind.Other) break
    }

    if ((kind == NotificationKind.Follow || kind == NotificationKind.Other) && labels.any(::namesPost)) return NotificationKind.Post

    if (notification.resourceName?.trim()?.lowercase() == "post" &&
        (kind == NotificationKind.Follow || (kind == NotificationKind.Other && isCreating(notification.resourceAction)))
    ) {
        return NotificationKind.Post
    }
    return kind
}

private val PostWord = Regex("""(^|[^a-z])(post|posts|thread|article|entry)([^a-z]|$)""")
private val NewWord = Regex("""new|creat|add|publish""")

private fun namesPost(label: String): Boolean {
    val text = label.lowercase()
    if (!PostWord.containsMatchIn(text)) return false
    return "follow" in text || NewWord.containsMatchIn(text)
}

private fun isCreating(action: String?): Boolean = action?.lowercase()?.let { NewWord.containsMatchIn(it) } == true

private fun kindOfLabel(label: String): NotificationKind {
    val text = label.lowercase()
    return when {
        "mention" in text -> NotificationKind.Mention
        "like" in text || "reaction" in text -> NotificationKind.Like
        "comment" in text || "reply" in text -> NotificationKind.Comment
        "follow" in text -> NotificationKind.Follow
        else -> NotificationKind.Other
    }
}

private fun cleanSender(name: String): String? =
    cleanExcerpt(name).trim().takeIf { it.isNotEmpty() }?.let { if (it.length > SENDER_LIMIT) it.take(SENDER_LIMIT).trimEnd() + "…" else it }

private fun plainExcerpt(raw: String): String? {

    val withoutTags = Markup.replace(raw.take(SCAN_LIMIT)) { m -> if (m.groupValues[2].lowercase() in InlineTags) "" else " " }
    val text = SpaceBeforePunctuation.replace(Blanks.replace(cleanExcerpt(withoutTags), " ").trim(), "$1")
    return text.takeIf { it.isNotEmpty() }?.let { clipExcerpt(it, EXCERPT_LIMIT, markdown = false) }
}

private fun isUnread(notification: Notification): Boolean {
    if ((notification.unreadCount ?: 0) > 0) return true
    if (notification.isRead) return false
    if (notification.status?.lowercase() in ReadStatuses) return false
    val raw = notification.raw ?: return true
    if ((raw["status"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.lowercase() in ReadStatuses) return false
    return !raw.hasFlag(ReadFlags)
}

private fun JsonObject.hasFlag(names: List<String>): Boolean =
    entries.any { (key, value) -> key.lowercase() in names && (value as? JsonPrimitive)?.booleanOrNull == true }
