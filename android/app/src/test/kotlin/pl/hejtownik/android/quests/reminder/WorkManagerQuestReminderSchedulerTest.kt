package pl.hejtownik.android.quests.reminder

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class WorkManagerQuestReminderSchedulerTest {

    private lateinit var context: Context
    private lateinit var scheduler: WorkManagerQuestReminderScheduler

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()

        try {
            WorkManager.initialize(context, Configuration.Builder().setExecutor(Executors.newSingleThreadExecutor()).build())
        } catch (_: IllegalStateException) {
        }
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()
        scheduler = WorkManagerQuestReminderScheduler(context)
    }

    private fun chain(): List<WorkInfo> = WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkManagerQuestReminderScheduler.WORK_NAME).get()

    @Test
    fun theFirstRunWaitsForTheNetworkAndItsDelay() {
        scheduler.ensureScheduled(15.minutes)
        val info = chain().single()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertEquals(15.minutes.inWholeMilliseconds, info.initialDelayMillis)
        assertEquals(0L, info.periodicityInfo?.repeatIntervalMillis ?: 0L, "a one-time run, not a periodic timer")
        assertTrue(info.tags.any { it == "pl.hejtownik.android.quests.reminder.QuestReminderWorker" }, "the run is the reminder worker: ${info.tags}")
    }

    @Test
    fun askingAgainKeepsTheRunThatIsAlreadyPending() {
        scheduler.ensureScheduled(15.minutes)
        val first = chain().single().id
        scheduler.ensureScheduled(3.hours)
        val after = chain().single()
        assertEquals(first, after.id)
        assertEquals(15.minutes.inWholeMilliseconds, after.initialDelayMillis, "the pending run is not pushed back")
    }

    @Test
    fun theNextRunIsChainedBehindTheOneThatWorksAndNeverReplacesIt() {
        scheduler.ensureScheduled(15.minutes)
        val first = chain().single().id
        scheduler.scheduleNext(2.hours)
        val infos = chain()
        assertEquals(2, infos.size, "one pending run and the one chained behind it")
        assertTrue(infos.any { it.id == first && it.state == WorkInfo.State.ENQUEUED })
        assertTrue(infos.any { it.id != first && it.initialDelayMillis == 2.hours.inWholeMilliseconds })
    }

    @Test
    fun aDelayUnderAMinuteIsAMinute() {
        scheduler.ensureScheduled(10.seconds)
        assertEquals(1.minutes.inWholeMilliseconds, chain().single().initialDelayMillis)
    }

    @Test
    fun cancelEndsTheWholeChain() {
        scheduler.ensureScheduled(15.minutes)
        scheduler.scheduleNext(2.hours)
        scheduler.cancel()
        assertTrue(chain().all { it.state == WorkInfo.State.CANCELLED }, "nothing is left to run: ${chain().map { it.state }}")
    }

    @Test
    fun cancelWithoutAChainIsHarmless() {
        scheduler.cancel()
        assertEquals(emptyList<WorkInfo>(), chain())
    }

    @Test
    fun theRequestIsNeverExpeditedNorForeground() {
        scheduler.ensureScheduled(15.minutes)
        val source = java.io.File(System.getProperty("user.dir"), "src/main/kotlin/pl/hejtownik/android/quests/reminder/QuestReminderWorker.kt").readText()
        for (forbidden in listOf("setExpedited", "setForeground", "ForegroundInfo", "PeriodicWorkRequest", "setRequiresDeviceIdle", "AlarmManager")) {
            assertTrue(forbidden !in source, "$forbidden would give the reminder a way to run when it should not")
        }
    }
}
