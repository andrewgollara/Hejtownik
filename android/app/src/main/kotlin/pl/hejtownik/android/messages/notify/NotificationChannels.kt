package pl.hejtownik.android.messages.notify

import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import pl.hejtownik.android.R

class NotificationChannels(context: Context) {
    private val appContext = context.applicationContext

    fun ensure() {
        val manager = NotificationManagerCompat.from(appContext)
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(NotificationIds.CHANNEL_MESSAGES, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName(appContext.getString(R.string.notify_channel_messages_name))
                    .setDescription(appContext.getString(R.string.notify_channel_messages_description))
                    .build(),
                NotificationChannelCompat.Builder(NotificationIds.CHANNEL_REPLIES, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(appContext.getString(R.string.notify_channel_replies_name))
                    .setDescription(appContext.getString(R.string.notify_channel_replies_description))
                    .build(),
                NotificationChannelCompat.Builder(NotificationIds.CHANNEL_QUESTS, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(appContext.getString(R.string.notify_channel_quests_name))
                    .setDescription(appContext.getString(R.string.notify_channel_quests_description))
                    .build(),
            ),
        )
    }
}
