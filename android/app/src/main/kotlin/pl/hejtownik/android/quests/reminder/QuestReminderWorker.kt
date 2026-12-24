package pl.hejtownik.android.quests.reminder

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

class QuestReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {

    override suspend fun doWork(): Result = runQuestReminderWork(runAttemptCount, { attempt -> get<QuestReminderRunner>().run(attempt) }) { get<QuestReminderScheduler>() }
}

internal suspend fun runQuestReminderWork(
    attempt: Int,
    step: suspend (Int) -> QuestReminderNext,
    scheduler: () -> QuestReminderScheduler,
): ListenableWorker.Result {
    val next = try {
        step(attempt)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        QuestReminderNext.After(QuestReminderRunner.MAX_GAP)
    }
    return when (next) {
        is QuestReminderNext.After -> {
            scheduler().scheduleNext(next.delay)
            ListenableWorker.Result.success()
        }
        QuestReminderNext.Retry -> ListenableWorker.Result.retry()
        QuestReminderNext.Stop -> ListenableWorker.Result.success()
    }
}

class WorkManagerQuestReminderScheduler(context: Context) : QuestReminderScheduler {
    private val appContext = context.applicationContext

    override fun ensureScheduled(delay: Duration) = enqueue(delay, ExistingWorkPolicy.KEEP)

    override fun scheduleNext(delay: Duration) = enqueue(delay, ExistingWorkPolicy.APPEND_OR_REPLACE)

    override fun cancel() {
        WorkManager.getInstance(appContext).cancelUniqueWork(WORK_NAME)
    }

    private fun enqueue(delay: Duration, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<QuestReminderWorker>()
            .setInitialDelay(delay.inWholeMinutes.coerceAtLeast(1), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(WORK_NAME, policy, request)
    }

    companion object {
        const val WORK_NAME = "quests-reminder"
        private const val BACKOFF_SECONDS = 60L
    }
}
