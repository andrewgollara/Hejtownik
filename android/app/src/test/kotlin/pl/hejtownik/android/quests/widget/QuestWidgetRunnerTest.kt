package pl.hejtownik.android.quests.widget

import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.messages.PollSession
import pl.hejtownik.android.quests.FakeQuestRepository
import pl.hejtownik.android.quests.QuestNow
import pl.hejtownik.android.quests.TestClock
import pl.hejtownik.android.quests.userQuest
import pl.hejtownik.android.settings.QuietHoursSetting
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

internal class MemoryWidgetStore : QuestWidgetStore {
    var stored: QuestWidgetSnapshot? = null
    var counters = QuestWidgetCounters()
    override suspend fun snapshot() = stored
    override suspend fun writeSnapshot(snapshot: QuestWidgetSnapshot) { stored = snapshot }
    override suspend fun markFailed() { stored = stored?.copy(failed = true) }
    override suspend fun counters() = counters
    override suspend fun writeCounters(counters: QuestWidgetCounters) { this.counters = counters }
    override suspend fun clearSnapshot() { stored = null }
}

internal class FakeHost(var placed: Boolean = true) : QuestWidgetHost {
    var refreshes = 0
    override fun placed() = placed
    override suspend fun refresh() { refreshes++ }
}

class QuestWidgetRunnerTest {
    private val clock = TestClock(QuestNow)
    private val repo = FakeQuestRepository()
    private val store = MemoryWidgetStore()
    private val host = FakeHost()
    private var user: String? = "ola"
    private var off = false
    private var quiet = QuietHoursSetting()
    private var foreground = false
    private var route: RoutePolicy = RoutePolicy.Off

    private fun runner() = QuestWidgetRunner(
        session = object : PollSession { override suspend fun loggedInUser() = user },
        quests = repo,
        store = store,
        host = host,
        questsOff = { off },
        quietHours = { quiet },
        isForeground = { foreground },
        clock = clock,
        zone = { ZoneId.of("UTC") },
        route = route,
    )

    @Test
    fun aReadWritesTheSnapshotAndRedrawsTheWidget() = runTest {
        repo.items = listOf(userQuest(progress = 7, expires = QuestNow + 20.hours))
        assertEquals(QuestWidgetRun.Read, runner().run())
        val snapshot = assertNotNull(store.stored)
        assertEquals(QuestWidgetKind.Running, snapshot.kind)
        assertEquals(7, snapshot.progress)
        assertEquals(1, repo.lists)
        assertEquals(1, host.refreshes)
        assertEquals(1, store.counters.requestsToday)
        assertEquals(0, repo.starts)
    }

    @Test
    fun nothingIsReadWithoutAWidget() = runTest {
        host.placed = false
        assertEquals(QuestWidgetRun.NoWidget, runner().run())
        assertEquals(0, repo.lists)
        assertEquals(0, host.refreshes)
    }

    @Test
    fun aLoggedOutPhoneForgetsTheSnapshotAndAsksNothing() = runTest {
        store.stored = QuestWidgetSnapshot(QuestWidgetKind.Idle, "ola", writtenAt = QuestNow)
        user = null
        assertEquals(QuestWidgetRun.SignedOut, runner().run())
        assertNull(store.stored)
        assertEquals(0, repo.lists)
        assertEquals(1, host.refreshes)
    }

    @Test
    fun theSnapshotCarriesTheAccountItWasReadFor() = runTest {
        repo.items = listOf(userQuest())
        runner().run()
        assertEquals("ola", store.stored?.account)
    }

    @Test
    fun aLogoutDuringTheReadDropsTheResultAndLeavesNoSnapshot() = runTest {
        store.stored = QuestWidgetSnapshot(QuestWidgetKind.Idle, "ola", writtenAt = QuestNow - 1.hours)
        repo.items = listOf(userQuest())
        val reader = object : pl.hejtownik.core.repo.QuestReader {
            override suspend fun list(page: Int, pageSize: Int, refreshOn401: Boolean): pl.hejtownik.core.api.ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.UserQuest>> {
                user = null
                return repo.list(page, pageSize, refreshOn401)
            }
        }
        val run = QuestWidgetRunner(
            session = object : PollSession { override suspend fun loggedInUser() = user },
            quests = reader, store = store, host = host, questsOff = { off }, quietHours = { quiet },
            isForeground = { foreground }, clock = clock, zone = { ZoneId.of("UTC") }, route = route,
        )
        assertEquals(QuestWidgetRun.AccountChanged, run.run())
        assertNull(store.stored)
        assertEquals(1, store.counters.requestsToday, "the counters are not part of the snapshot")
    }

    @Test
    fun aSwitchToAnotherAccountDuringTheReadDropsTheResultToo() = runTest {
        repo.items = listOf(userQuest())
        val reader = object : pl.hejtownik.core.repo.QuestReader {
            override suspend fun list(page: Int, pageSize: Int, refreshOn401: Boolean): pl.hejtownik.core.api.ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.UserQuest>> {
                user = "ala"
                return repo.list(page, pageSize, refreshOn401)
            }
        }
        val run = QuestWidgetRunner(
            session = object : PollSession { override suspend fun loggedInUser() = user },
            quests = reader, store = store, host = host, questsOff = { off }, quietHours = { quiet },
            isForeground = { foreground }, clock = clock, zone = { ZoneId.of("UTC") }, route = route,
        )
        assertEquals(QuestWidgetRun.AccountChanged, run.run())
        assertNull(store.stored)
    }

    @Test
    fun atMostSixReadsPerLocalDay() = runTest {
        repeat(6) { assertEquals(QuestWidgetRun.Read, runner().run()) }
        assertEquals(QuestWidgetRun.Capped, runner().run())
        assertEquals(6, repo.lists)
        clock.advance(24.hours)
        assertEquals(QuestWidgetRun.Read, runner().run())
        assertEquals(7, repo.lists)
        assertEquals(1, store.counters.requestsToday)
    }

    @Test
    fun nothingIsReadWhileTheAppIsOpen() = runTest {
        foreground = true
        assertEquals(QuestWidgetRun.AppOpen, runner().run())
        assertEquals(0, repo.lists)
        assertEquals(0, store.counters.requestsToday)
    }

    @Test
    fun nothingIsReadInQuietHours() = runTest {
        quiet = QuietHoursSetting(enabled = true, fromMinute = 11 * 60, toMinute = 13 * 60)
        assertEquals(QuestWidgetRun.Quiet, runner().run())
        assertEquals(0, repo.lists)
        assertEquals(0, store.counters.requestsToday)
    }

    @Test
    fun aRateLimitPausesUntilItsWaitIsOver() = runTest {
        repo.listFailure = ApiError.RateLimited(retryAfter = 30.minutes)
        assertEquals(QuestWidgetRun.Paused, runner().run())
        assertEquals(QuestNow + 30.minutes, store.counters.notBefore)
        repo.listFailure = null
        clock.advance(10.minutes)
        assertEquals(QuestWidgetRun.Paused, runner().run())
        assertEquals(1, repo.lists, "no request while paused")
        clock.advance(21.minutes)
        assertEquals(QuestWidgetRun.Read, runner().run())
        assertNull(store.counters.notBefore)
    }

    @Test
    fun aRateLimitWithoutAWaitIsFifteenMinutes() = runTest {
        repo.listFailure = ApiError.RateLimited(retryAfter = null)
        runner().run()
        assertEquals(QuestNow + 15.minutes, store.counters.notBefore)
    }

    @Test
    fun aFailedReadKeepsTheLastValuesAndMarksThemFailed() = runTest {
        repo.items = listOf(userQuest(progress = 7))
        runner().run()
        clock.advance(1.hours)
        repo.listFailure = ApiError.Network(RuntimeException("x"))
        assertEquals(QuestWidgetRun.Failed, runner().run())
        val snapshot = assertNotNull(store.stored)
        assertTrue(snapshot.failed)
        assertEquals(7, snapshot.progress)
        assertEquals(2, host.refreshes)
    }

    @Test
    fun aFailureWithNothingStoredStaysNothing() = runTest {
        repo.listFailure = ApiError.Unauthorized
        assertEquals(QuestWidgetRun.Failed, runner().run())
        assertNull(store.stored)
    }

    @Test
    fun switchedOffQuestsAreRecordedWithoutARequest() = runTest {
        off = true
        assertEquals(QuestWidgetRun.Off, runner().run())
        assertEquals(QuestWidgetKind.Off, store.stored?.kind)
        assertEquals(0, repo.lists)
        assertEquals(0, store.counters.requestsToday)
    }

    @Test
    fun aClosedRouteSpendsNoRead() = runTest {
        route = RouteController(RouteMode.Tor)
        assertEquals(QuestWidgetRun.RouteBlocked, runner().run())
        assertEquals(0, repo.lists)
        assertEquals(0, store.counters.requestsToday)
    }
}
