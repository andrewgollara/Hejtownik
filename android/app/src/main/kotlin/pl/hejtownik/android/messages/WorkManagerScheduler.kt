package pl.hejtownik.android.messages

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class WorkManagerScheduler(context: Context) : WorkScheduler {
    private val appContext = context.applicationContext

    override fun schedule(intervalMinutes: Int) {
        val request = PeriodicWorkRequestBuilder<MessagePollWorker>(intervalMinutes.toLong().coerceAtLeast(MIN_MINUTES), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    override fun cancel() {
        WorkManager.getInstance(appContext).cancelUniqueWork(WORK_NAME)
    }

    companion object {
        const val WORK_NAME = "messages-poll"
        private const val MIN_MINUTES = 15L
        private const val BACKOFF_SECONDS = 60L
    }
}

class SystemNotificationPermission(context: Context) : NotificationPermission {
    private val manager = NotificationManagerCompat.from(context.applicationContext)
    override fun allowed(): Boolean = manager.areNotificationsEnabled()
}
