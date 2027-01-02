package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.livewatch.DayUsage
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.source.LiveReads
import pl.hejtownik.core.livewatch.source.ReadPage
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class RequestUsageMemoryTest {

    private class FakeReads : LiveReads {
        override val permitted: Boolean = true
        var answers: () -> ApiError? = { null }
        var calls = 0

        private fun <T> page(): ApiResult<ReadPage<T>> {
            calls++
            return answers()?.let { ApiResult.Err(it) } ?: ApiResult.Ok(ReadPage(emptyList(), 0, 10))
        }

        private fun total(): ApiResult<Int> {
            calls++
            return answers()?.let { ApiResult.Err(it) } ?: ApiResult.Ok(0)
        }

        override suspend fun newestPosts(page: Int, limit: Int): ApiResult<ReadPage<Post>> = page()
        override suspend fun newestComments(page: Int, limit: Int): ApiResult<ReadPage<Comment>> = page()
        override suspend fun pendingReports(limit: Int): ApiResult<ReadPage<Report>> = page()
        override suspend fun botPendingTotal(): ApiResult<Int> = total()
        override suspend fun decided(status: ReportStatus, limit: Int): ApiResult<ReadPage<Report>> = page()
        override suspend fun posts24hTotal(): ApiResult<Int> = total()
        override suspend fun usersTotal(): ApiResult<Int> = total()
    }

    private val scheduler = TestCoroutineScheduler()
    private val reads = FakeReads()
    private val memory = RequestUsageMemory()
    private var account: String? = "mod"
    private val sessions = LiveCommandCenterSessions(
        reads = reads,
        clock = VirtualClock(scheduler),
        refreshSession = { true },
        onBaseForbidden = {},
        routeSlow = MutableStateFlow(false),
        account = { account },
        usage = memory,
        dispatcher = { StandardTestDispatcher(scheduler) },
    )

    private fun advance(by: Duration) {
        scheduler.advanceTimeBy(by)
        scheduler.runCurrent()
    }

    private fun runFor(by: Duration): CommandCenterSession {
        val session = sessions.open(LiveProfile.Zwykly)
        session.start()
        scheduler.runCurrent()
        session.setScreenStarted(true)
        advance(by)
        return session
    }

    @Test
    fun reopeningThePanelKeepsTheDayCountAndGoesOnCountingFromIt() {
        val first = runFor(30.seconds)
        val spent = first.state.value.status.usedToday
        assertTrue(spent > 0)
        first.close()
        scheduler.runCurrent()

        val callsBefore = reads.calls
        val second = sessions.open(LiveProfile.Zwykly)
        assertEquals(spent, second.state.value.status.usedToday, "the day count is not reset by a new session")
        second.start()
        scheduler.runCurrent()
        second.setScreenStarted(true)
        advance(59.seconds)
        val sent = reads.calls - callsBefore
        assertTrue(sent > 0)
        assertEquals(spent + sent, second.state.value.status.usedToday, "the count of the first session goes on, it does not start again")
        second.close()
    }

    @Test
    fun aRateLimitAndItsRetryAfterStillHoldAfterTheSessionWasClosedAndOpenedAgain() {
        reads.answers = { ApiError.RateLimited(retryAfter = 3.minutes) }
        val first = runFor(5.seconds)
        assertTrue(first.state.value.status.rateLimited)
        first.close()
        scheduler.runCurrent()

        reads.calls = 0
        val second = sessions.open(LiveProfile.Zwykly)
        assertTrue(second.state.value.status.rateLimited, "the halved rate after a 429 goes on")
        second.start()
        scheduler.runCurrent()
        second.setScreenStarted(true)
        advance(90.seconds)
        assertEquals(0, reads.calls, "nothing is sent while the Retry-After of the closed session is in force")
        second.close()
    }

    @Test
    fun anotherAccountStartsWithAnEmptyBudget() {
        val first = runFor(30.seconds)
        assertTrue(first.state.value.status.usedToday > 0)
        first.close()
        scheduler.runCurrent()

        account = "other"
        val other = sessions.open(LiveProfile.Zwykly)
        assertEquals(0, other.state.value.status.usedToday)
        assertFalse(other.state.value.status.rateLimited)
        other.close()
    }

    @Test
    fun aResetEmptiesTheBudgetOfTheSameAccountToo() {
        val first = runFor(30.seconds)
        first.close()
        scheduler.runCurrent()
        assertNotNull(memory.restoreFor("mod"))

        memory.reset()

        assertNull(memory.restoreFor("mod"))
        assertEquals(0, sessions.open(LiveProfile.Zwykly).state.value.status.usedToday)
    }

    @Test
    fun theMemoryKeepsOneAccountAtATimeAndIgnoresTheCaseOfTheName() {
        val usage = DayUsage(20_726L, 7, penaltyUntil = Instant.fromEpochMilliseconds(1))
        memory.keep("Mod", usage)
        assertEquals(usage, memory.restoreFor("mod"))
        assertNull(memory.restoreFor("other"))
        memory.keep("other", DayUsage(20_726L, 1))
        assertNull(memory.restoreFor("mod"), "the count of the earlier account is gone")
    }
}
