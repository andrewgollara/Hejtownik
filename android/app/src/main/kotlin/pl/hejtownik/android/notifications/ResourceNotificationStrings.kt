package pl.hejtownik.android.notifications

import android.content.Context
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.android.feed.ResourceFeedStrings

class ResourceNotificationStrings(
    context: Context,
    private val times: RelativeTimeStrings = ResourceFeedStrings(context),
) : NotificationStrings, RelativeTimeStrings by times {
    private val appContext = context.applicationContext

    override fun title(kind: NotificationKind, sender: String?): String = when {
        sender == null -> appContext.getString(plain(kind))
        else -> appContext.getString(from(kind), sender)
    }

    private fun plain(kind: NotificationKind): Int = when (kind) {
        NotificationKind.Comment -> R.string.notification_title_comment
        NotificationKind.Like -> R.string.notification_title_like
        NotificationKind.Follow -> R.string.notification_title_follow
        NotificationKind.Post -> R.string.notification_title_post
        NotificationKind.Mention -> R.string.notification_title_mention
        NotificationKind.Warning -> R.string.notification_title_warning
        NotificationKind.Community -> R.string.notification_title_community
        NotificationKind.Achievement -> R.string.notification_title_achievement
        NotificationKind.System -> R.string.notification_title_system
        NotificationKind.Other -> R.string.notification_title_other
    }

    private fun from(kind: NotificationKind): Int = when (kind) {
        NotificationKind.Comment -> R.string.notification_title_comment_from
        NotificationKind.Like -> R.string.notification_title_like_from
        NotificationKind.Follow -> R.string.notification_title_follow_from
        NotificationKind.Post -> R.string.notification_title_post_from
        NotificationKind.Mention -> R.string.notification_title_mention_from
        NotificationKind.Warning -> R.string.notification_title_warning_from
        NotificationKind.Community -> R.string.notification_title_community_from
        NotificationKind.Achievement -> R.string.notification_title_achievement
        NotificationKind.System -> R.string.notification_title_system
        NotificationKind.Other -> R.string.notification_title_other_from
    }
}
