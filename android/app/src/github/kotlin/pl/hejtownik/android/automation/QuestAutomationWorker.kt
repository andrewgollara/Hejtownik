package pl.hejtownik.android.automation

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

class QuestAutomationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    override suspend fun doWork(): Result = runAutomationWork { get<QuestAutomationController>() }
}

internal suspend fun runAutomationWork(controller: () -> AutomationRunHost): androidx.work.ListenableWorker.Result {
    val c = controller()
    try {
        c.runInBackground()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Throwable) {

    }
    c.chainNext()
    return androidx.work.ListenableWorker.Result.success()
}

class WorkManagerAutomationScheduler(context: Context) : AutomationScheduler {
    private val appContext = context.applicationContext

    override fun ensureScheduled(delay: Duration) = enqueue(delay, ExistingWorkPolicy.KEEP)

    override fun scheduleNext(delay: Duration) = enqueue(delay, ExistingWorkPolicy.APPEND_OR_REPLACE)

    override fun cancel() {
        WorkManager.getInstance(appContext).cancelUniqueWork(WORK_NAME)
    }

    private fun enqueue(delay: Duration, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<QuestAutomationWorker>()
            .setInitialDelay(delay.inWholeMinutes.coerceAtLeast(1), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(WORK_NAME, policy, request)
    }

    companion object {
        const val WORK_NAME = "quest-automation"
        private const val BACKOFF_SECONDS = 60L
    }
}
