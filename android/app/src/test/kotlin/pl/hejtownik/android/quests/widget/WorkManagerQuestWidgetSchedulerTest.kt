package pl.hejtownik.android.quests.widget

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class WorkManagerQuestWidgetSchedulerTest {

    private lateinit var context: Context
    private lateinit var scheduler: WorkManagerQuestWidgetScheduler

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        try {
            WorkManager.initialize(context, Configuration.Builder().setExecutor(Executors.newSingleThreadExecutor()).build())
        } catch (_: IllegalStateException) {
        }
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()
        scheduler = WorkManagerQuestWidgetScheduler(context)
    }

    private fun jobs(): List<WorkInfo> = WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkManagerQuestWidgetScheduler.WORK_NAME).get()

    @Test
    fun theJobIsOnePeriodicRequestEveryFourHoursThatNeedsTheNetwork() {
        scheduler.ensureScheduled()
        val info = jobs().single()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertEquals(4.hours.inWholeMilliseconds, info.periodicityInfo?.repeatIntervalMillis)
        assertTrue(info.tags.any { it == "pl.hejtownik.android.quests.widget.QuestWidgetWorker" }, "${info.tags}")
        assertTrue(24 / WorkManagerQuestWidgetScheduler.REPEAT_HOURS <= QuestWidgetRunner.MAX_REQUESTS_PER_DAY, "the period alone keeps the job within the daily cap")
    }

    @Test
    fun placingTheFirstWidgetTwiceKeepsOneJob() {
        scheduler.ensureScheduled()
        val first = jobs().single().id
        scheduler.ensureScheduled()
        assertEquals(first, jobs().single().id)
    }

    @Test
    fun cancellingEndsTheJobAndLeavesNothingToRun() {
        scheduler.ensureScheduled()
        scheduler.cancel()
        assertTrue(jobs().all { it.state == WorkInfo.State.CANCELLED }, "${jobs().map { it.state }}")
    }

    @Test
    fun cancellingWithoutAJobIsHarmless() {
        scheduler.cancel()
        assertEquals(emptyList<WorkInfo>(), jobs())
    }

    @Test
    fun aCrashInARunIsSwallowedAndACancellationGoesThrough() = runTest {
        assertEquals(ListenableWorker.Result.success(), runQuestWidgetWork { error("boom") })
        assertEquals(ListenableWorker.Result.success(), runQuestWidgetWork { QuestWidgetRun.Read })
        assertFailsWith<CancellationException> { runQuestWidgetWork { throw CancellationException("stop") } }
    }

    @Test
    fun theRequestIsNeverExpeditedNorForegroundNorExact() {
        val source = java.io.File(System.getProperty("user.dir"), "src/main/kotlin/pl/hejtownik/android/quests/widget/QuestWidgetWorker.kt").readText()
        for (forbidden in listOf("setExpedited", "setForeground", "ForegroundInfo", "AlarmManager", "setExact", "WakeLock", "OneTimeWorkRequest")) {
            assertTrue(forbidden !in source, forbidden)
        }
    }
}
