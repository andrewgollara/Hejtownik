package pl.hejtownik.android.messages.notify

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import pl.hejtownik.android.R
import pl.hejtownik.android.quests.reminder.QuestNotifier

class QuestNotificationAdapter(
    context: Context,
    private val channels: NotificationChannels,
    private val pendingIntents: PendingIntents,
) : QuestNotifier {

    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    override fun offerReady() = post(NotificationIds.QUEST_OFFER_ID, R.string.notify_quest_offer_title, R.string.notify_quest_offer_text)

    override fun endingSoon() = post(NotificationIds.QUEST_ENDING_ID, R.string.notify_quest_ending_title, R.string.notify_quest_ending_text)

    override fun cancelOffer() = manager.cancel(NotificationIds.QUEST_OFFER_ID)

    override fun cancelEnding() = manager.cancel(NotificationIds.QUEST_ENDING_ID)


    @SuppressLint("MissingPermission")
    private fun post(id: Int, title: Int, text: Int) {
        if (!manager.areNotificationsEnabled()) return
        channels.ensure()
        val notification = NotificationCompat.Builder(appContext, NotificationIds.CHANNEL_QUESTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(appContext.getString(title))
            .setContentText(appContext.getString(text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(appContext.getString(text)))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(pendingIntents.create(PendingIntentSpec.openApp()))
            .build()
        manager.notify(id, notification)
    }
}
