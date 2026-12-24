package pl.hejtownik.android.quests.reminder

import androidx.work.ListenableWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class QuestReminderWorkerTest {

    private class Scheduler : QuestReminderScheduler {
        val calls = mutableListOf<String>()
        override fun ensureScheduled(delay: Duration) { calls += "ensure:$delay" }
        override fun scheduleNext(delay: Duration) { calls += "next:$delay" }
        override fun cancel() { calls += "cancel" }
    }

    private val scheduler = Scheduler()

    private suspend fun work(attempt: Int = 0, step: suspend (Int) -> QuestReminderNext) =
        runQuestReminderWork(attempt, step) { scheduler }

    @Test
    fun aRunThatWantsAnotherChainsTheNextOneAndSucceeds() = runTest {
        assertEquals(ListenableWorker.Result.success(), work { QuestReminderNext.After(2.hours) })
        assertEquals(listOf("next:${2.hours}"), scheduler.calls)
    }

    @Test
    fun aNetworkFailureAsksTheSystemToRetryAndChainsNothing() = runTest {
        assertEquals(ListenableWorker.Result.retry(), work { QuestReminderNext.Retry })
        assertEquals(emptyList<String>(), scheduler.calls)
    }

    @Test
    fun aStopSucceedsAndEndsTheChain() = runTest {
        assertEquals(ListenableWorker.Result.success(), work { QuestReminderNext.Stop })
        assertEquals(emptyList<String>(), scheduler.calls)
    }

    @Test
    fun theRunAttemptCountReachesTheRunner() = runTest {
        var seen = -1
        work(attempt = 3) { seen = it; QuestReminderNext.Stop }
        assertEquals(3, seen)
    }

    @Test
    fun aCrashInsideARunNeverBreaksTheChainAndNeverRetriesInALoop() = runTest {
        assertEquals(ListenableWorker.Result.success(), work { error("boom") })
        assertEquals(listOf("next:${QuestReminderRunner.MAX_GAP}"), scheduler.calls, "the next run is far away, not at once")
    }

    @Test
    fun aCancelledRunIsNotSwallowed() = runTest {
        assertFailsWith<CancellationException> { work { throw CancellationException("stopped") } }
        assertEquals(emptyList<String>(), scheduler.calls)
    }

    @Test
    fun theSchedulerIsOnlyLookedUpWhenAnotherRunIsDue() = runTest {
        var lookups = 0
        runQuestReminderWork(0, { QuestReminderNext.Stop }) { lookups++; scheduler }
        runQuestReminderWork(0, { QuestReminderNext.Retry }) { lookups++; scheduler }
        assertEquals(0, lookups)
        runQuestReminderWork(0, { QuestReminderNext.After(30.minutes) }) { lookups++; scheduler }
        assertEquals(1, lookups)
    }
}
