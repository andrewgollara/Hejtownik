package pl.hejtownik.android.messages.notify

import android.content.Context
import androidx.core.app.NotificationManagerCompat

data class SystemNotificationStatus(
    val appAllowed: Boolean = true,
    val messagesChannelOn: Boolean = true,
    val repliesChannelOn: Boolean = true,
    val bubblesAllowed: Boolean? = null,
    val bubblesSelectedOnly: Boolean = false,
)

class NotificationSystem(context: Context, private val ensureChannels: () -> Unit = {}) {
    private val appContext = context.applicationContext
    private val bubbles = BubbleSystem(appContext)

    fun read(): SystemNotificationStatus {

        ensureChannels()
        val manager = NotificationManagerCompat.from(appContext)
        return SystemNotificationStatus(
            appAllowed = manager.areNotificationsEnabled(),
            messagesChannelOn = channelOn(manager, NotificationIds.CHANNEL_MESSAGES),
            repliesChannelOn = channelOn(manager, NotificationIds.CHANNEL_REPLIES),
            bubblesAllowed = bubbles.allowed(),
            bubblesSelectedOnly = bubbles.selectedOnly(),
        )
    }

    private fun channelOn(manager: NotificationManagerCompat, id: String): Boolean {

        val channel = manager.getNotificationChannelCompat(id) ?: return false
        return channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
    }
}
