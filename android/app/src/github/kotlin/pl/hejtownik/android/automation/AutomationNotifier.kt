package pl.hejtownik.android.automation

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.notify.PendingIntentSpec
import pl.hejtownik.android.messages.notify.PendingIntents
import pl.hejtownik.core.automation.StopReason

interface AutomationNotifier {
    fun running(): Boolean
    fun cancelRunning()
    fun stopped(reason: StopReason)
}

class NotificationAutomationNotifier(
    context: Context,
    private val pendingIntents: PendingIntents,
) : AutomationNotifier {
    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    override fun running(): Boolean {
        val stop = AutomationIntents.stopAction(appContext)
        return post(
            RUNNING_ID,
            NotificationCompat.Builder(appContext, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(appContext.getString(R.string.qa_notify_running_title))
                .setContentText(appContext.getString(R.string.qa_notify_running_text))
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pendingIntents.create(PendingIntentSpec.openApp()))
                .addAction(0, appContext.getString(R.string.qa_stop), stop)
                .build(),
        )
    }

    override fun cancelRunning() = manager.cancel(RUNNING_ID)

    override fun stopped(reason: StopReason) {
        val phrase = appContext.getString(reason.phraseRes())
        val text = if (reason.locks) appContext.getString(R.string.qa_notify_stopped_text, phrase) else appContext.getString(R.string.qa_notify_stopped_text_short, phrase)
        post(
            STOPPED_ID,
            NotificationCompat.Builder(appContext, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(appContext.getString(R.string.qa_notify_stopped_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(pendingIntents.create(PendingIntentSpec.openApp()))
                .build(),
        )
    }


    @SuppressLint("MissingPermission")
    private fun post(id: Int, notification: android.app.Notification): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(appContext.getString(R.string.qa_notify_channel_name))
                    .setDescription(appContext.getString(R.string.qa_notify_channel_description))
                    .build(),
            ),
        )

        if (manager.getNotificationChannelCompat(CHANNEL)?.importance == NotificationManagerCompat.IMPORTANCE_NONE) return false
        manager.notify(id, notification)
        return true
    }

    companion object {
        const val CHANNEL = "quest_automation"
        const val RUNNING_ID = 164_001
        const val STOPPED_ID = 164_002
    }
}
