package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.notifications.NotificationTarget
import pl.hejtownik.android.settings.MessageTextMode

class ReplyItem(val title: String, val excerpt: String?, val target: NotificationTarget? = null) {
    override fun toString(): String = "ReplyItem"
}

const val MAX_REPLY_LINES = 5

class RepliesNotificationSpec(
    val id: Int,
    val channel: String,
    val title: String,
    val text: String?,
    val lines: List<String>,
    val visibility: NotificationVisibility,
    val publicText: String?,
    val contentIntent: PendingIntentSpec,
) {
    override fun toString(): String = "RepliesNotificationSpec(lines=${lines.size})"
}

fun buildRepliesSpec(items: List<ReplyItem>, mode: MessageTextMode, strings: NotifyStrings): RepliesNotificationSpec? {
    if (items.isEmpty()) return null
    val generic = if (items.size == 1) strings.newReply else strings.newReplies
    val single = items.size == 1
    val showWords = mode != MessageTextMode.Never
    val title = when {
        !showWords -> generic
        single -> items.first().title
        else -> strings.repliesCount(items.size)
    }
    val text = if (showWords && single) items.first().excerpt?.takeIf { it.isNotBlank() } else null
    val lines = if (showWords && !single) items.take(MAX_REPLY_LINES).map { it.title } else emptyList()
    return RepliesNotificationSpec(
        id = NotificationIds.REPLIES_ID,
        channel = NotificationIds.CHANNEL_REPLIES,
        title = title,
        text = text,
        lines = lines,
        visibility = NotificationPrivacy.visibility(mode),
        publicText = if (NotificationPrivacy.hasPublicVersion(mode)) generic else null,
        contentIntent = if (single) items.first().directIntent() ?: PendingIntentSpec.openReplies() else PendingIntentSpec.openReplies(),
    )
}

private fun ReplyItem.directIntent(): PendingIntentSpec? = when (val t = target) {
    is NotificationTarget.Post -> PendingIntentSpec.openPost(t.slug)
    is NotificationTarget.Profile -> PendingIntentSpec.openProfile(t.username)
    else -> null
}
