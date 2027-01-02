package pl.hejtownik.android.quests.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.concurrent.TimeUnit

class QuestWidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {

    override suspend fun doWork(): Result = runQuestWidgetWork { get<QuestWidgetRunner>().run() }
}

internal suspend fun runQuestWidgetWork(step: suspend () -> QuestWidgetRun): ListenableWorker.Result {
    try {
        step()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return ListenableWorker.Result.success()
    }
    return ListenableWorker.Result.success()
}

class WorkManagerQuestWidgetScheduler(context: Context) : QuestWidgetScheduler {
    private val appContext = context.applicationContext

    override fun ensureScheduled() {
        val request = PeriodicWorkRequestBuilder<QuestWidgetWorker>(REPEAT_HOURS, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    override fun cancel() {
        WorkManager.getInstance(appContext).cancelUniqueWork(WORK_NAME)
    }

    companion object {
        const val WORK_NAME = "quests-widget"
        const val REPEAT_HOURS = 4L
    }
}
