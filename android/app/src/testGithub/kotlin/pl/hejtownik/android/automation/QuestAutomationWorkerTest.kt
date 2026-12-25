package pl.hejtownik.android.automation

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
import kotlin.time.Duration.Companion.minutes

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class QuestAutomationWorkerTest {

    private class Host(var result: () -> BackgroundRun = { BackgroundRun.Done }) : AutomationRunHost {
        var chained = 0
        override suspend fun runInBackground(): BackgroundRun = result()
        override fun chainNext() { chained++ }
    }

    @Test
    fun aRunEndsInSuccessAndChainsTheNextOne() = runTest {
        val host = Host()
        assertEquals(ListenableWorker.Result.success(), runAutomationWork { host })
        assertEquals(1, host.chained)
    }

    @Test
    fun aCrashInsideARunNeverRetriesInALoopAndTheChainGoesOn() = runTest {
        val host = Host { error("boom") }
        assertEquals(ListenableWorker.Result.success(), runAutomationWork { host })
        assertEquals(1, host.chained)
    }

    @Test
    fun aCancellationGoesThroughAndChainsNothing() = runTest {
        val host = Host { throw CancellationException("cancelled") }
        assertFailsWith<CancellationException> { runAutomationWork { host } }
        assertEquals(0, host.chained)
    }



    private fun chain(context: Context): List<WorkInfo> = WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkManagerAutomationScheduler.WORK_NAME).get()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        try {
            WorkManager.initialize(context, Configuration.Builder().setExecutor(Executors.newSingleThreadExecutor()).build())
        } catch (_: IllegalStateException) {
        }
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()
    }

    @Test
    fun theSchedulerMakesOneOneTimeChainThatNeedsTheNetwork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scheduler = WorkManagerAutomationScheduler(context)
        scheduler.ensureScheduled(30.minutes)
        scheduler.ensureScheduled(5.hours)
        val info = chain(context).single()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertEquals(30.minutes.inWholeMilliseconds, info.initialDelayMillis, "the pending run is kept")
        assertEquals(0L, info.periodicityInfo?.repeatIntervalMillis ?: 0L, "never periodic")
        assertTrue(info.tags.any { it == QuestAutomationWorker::class.java.name }, info.tags.toString())
    }

    @Test
    fun cancellingLeavesNothingPending() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scheduler = WorkManagerAutomationScheduler(context)
        scheduler.ensureScheduled(30.minutes)
        scheduler.cancel()
        assertTrue(chain(context).all { it.state == WorkInfo.State.CANCELLED })
    }
}
