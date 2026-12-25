package pl.hejtownik.android.quests.reminder

import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.messages.PollSession
import pl.hejtownik.android.quests.FakeQuestRepository
import pl.hejtownik.android.quests.QuestNow
import pl.hejtownik.android.quests.TestClock
import pl.hejtownik.android.quests.userQuest
import pl.hejtownik.android.settings.QuietHoursSetting
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

private class MemoryStore(var state: QuestReminderState = QuestReminderState()) : QuestReminderStore {
    override suspend fun load() = state
    override suspend fun save(state: QuestReminderState) { this.state = state }
    override suspend fun clear() { state = QuestReminderState() }
}

private class RecordingNotifier : QuestNotifier {
    val events = mutableListOf<String>()
    override fun offerReady() { events += "offer" }
    override fun endingSoon() { events += "ending" }
    override fun cancelOffer() { events += "cancelOffer" }
    override fun cancelEnding() { events += "cancelEnding" }
    val posted get() = events.filter { it == "offer" || it == "ending" }
}

class QuestReminderRunnerTest {
    private val clock = TestClock(QuestNow)
    private val repo = FakeQuestRepository()
    private val store = MemoryStore()
    private val notifier = RecordingNotifier()
    private var user: String? = "ola"
    private var on = true
    private var quiet = QuietHoursSetting()
    private var allowed = true
    private var foreground = false
    private var route: RoutePolicy = RoutePolicy.Off

    private fun runner() = QuestReminderRunner(
        session = object : PollSession { override suspend fun loggedInUser() = user },
        quests = repo,
        store = store,
        enabled = { on },
        quietHours = { quiet },
        notificationsAllowed = { allowed },
        isForeground = { foreground },
        notifier = notifier,
        clock = clock,
        zone = { ZoneId.of("UTC") },
        route = route,
    )

    @Test
    fun theFirstRunOnlyRecordsAndPostsNothing() = runTest {
        repo.items = listOf(userQuest(uuid = "a", status = QuestStatus.Completed, created = QuestNow - 10.hours))
        val next = runner().run(0)
        assertTrue(notifier.posted.isEmpty())
        assertTrue(store.state.baselined)
        assertEquals(1, repo.lists)
        assertTrue(next is QuestReminderNext.After)
    }

    @Test
    fun aReminderIsMadeOnceWhenTheNextQuestCanBeStarted() = runTest {
        repo.items = listOf(userQuest(uuid = "a", status = QuestStatus.Completed, created = QuestNow - 3.hours, expires = QuestNow - 1.hours))
        runner().run(0)
        clock.advance(4.hours)
        runner().run(0)
        assertEquals(listOf("offer"), notifier.posted)
        clock.advance(4.hours)
        runner().run(0)
        assertEquals(listOf("offer"), notifier.posted, "not repeated for the same quest")
    }

    @Test
    fun noOfferReminderWhileAQuestRuns() = runTest {
        repo.items = listOf(userQuest(uuid = "a", created = QuestNow - 1.hours, expires = QuestNow + 20.hours))
        runner().run(0)
        clock.advance(2.hours)
        runner().run(0)
        assertTrue(notifier.posted.isEmpty())
    }

    @Test
    fun theEndingReminderComesThreeHoursBeforeTheEnd() = runTest {
        repo.items = listOf(userQuest(uuid = "a", created = QuestNow - 1.hours, expires = QuestNow + 5.hours, progress = 3))
        runner().run(0)
        clock.advance(1.hours)
        runner().run(0)
        assertTrue(notifier.posted.isEmpty(), "four hours left: too early")
        clock.advance(1.hours + 30.minutes)
        runner().run(0)
        assertEquals(listOf("ending"), notifier.posted)
        clock.advance(1.hours)
        runner().run(0)
        assertEquals(listOf("ending"), notifier.posted, "once")
    }

    @Test
    fun nothingIsPostedInQuietHoursOrWithoutPermissionButItStaysDue() = runTest {
        repo.items = listOf(userQuest(uuid = "a", status = QuestStatus.Completed, created = QuestNow - 3.hours, expires = QuestNow - 1.hours))
        runner().run(0)
        clock.advance(4.hours)
        allowed = false
        runner().run(0)
        assertTrue(notifier.posted.isEmpty())
        allowed = true
        clock.advance(1.hours)
        runner().run(0)
        assertEquals(listOf("offer"), notifier.posted)
    }

    @Test
    fun quietHoursHoldTheReminderBackUntilTheyEnd() = runTest {
        repo.items = listOf(userQuest(uuid = "a", status = QuestStatus.Completed, created = QuestNow - 3.hours, expires = QuestNow - 1.hours))
        runner().run(0)
        clock.advance(4.hours)
        quiet = QuietHoursSetting(enabled = true, fromMinute = 15 * 60, toMinute = 18 * 60)
        runner().run(0)
        assertTrue(notifier.posted.isEmpty())
        clock.advance(3.hours)
        runner().run(0)
        assertEquals(listOf("offer"), notifier.posted)
    }

    @Test
    fun theAppInTheForegroundAsksNothing() = runTest {
        foreground = true
        runner().run(0)
        assertEquals(0, repo.lists)
    }

    @Test
    fun noMoreThanTheDailyCapOfReads() = runTest {
        repo.items = listOf(userQuest())
        repeat(QuestReminderRunner.MAX_REQUESTS_PER_DAY + 4) { runner().run(0) }
        assertEquals(QuestReminderRunner.MAX_REQUESTS_PER_DAY, repo.lists)
        clock.advance(24.hours)
        runner().run(0)
        assertEquals(QuestReminderRunner.MAX_REQUESTS_PER_DAY + 1, repo.lists, "a new day, a new count")
    }

    @Test
    fun aRateLimitIsWaitedOutAndNothingIsAskedBefore() = runTest {
        repo.listFailure = ApiError.RateLimited(30.minutes)
        val first = runner().run(0)
        assertTrue(first is QuestReminderNext.After)
        assertEquals(1, repo.lists)
        repo.listFailure = null
        clock.advance(10.minutes)
        runner().run(0)
        assertEquals(1, repo.lists, "still waiting")
        clock.advance(30.minutes)
        runner().run(0)
        assertEquals(2, repo.lists)
    }

    @Test
    fun aNetworkFailureRetriesOnceThenWaits() = runTest {
        repo.listFailure = ApiError.Network(RuntimeException("x"))
        assertEquals(QuestReminderNext.Retry, runner().run(0))
        assertTrue(runner().run(1) is QuestReminderNext.After)
    }

    @Test
    fun anExpiredSessionNeverEndsTheSessionAndEndsTheRun() = runTest {
        repo.listFailure = ApiError.Unauthorized
        assertTrue(runner().run(0) is QuestReminderNext.After)
    }

    @Test
    fun loggedOutOrSwitchedOffStops() = runTest {
        user = null
        assertEquals(QuestReminderNext.Stop, runner().run(0))
        user = "ola"
        on = false
        assertEquals(QuestReminderNext.Stop, runner().run(0))
        assertEquals(0, repo.lists)
    }

    @Test
    fun anotherAccountStartsFromABlankState() = runTest {
        repo.items = listOf(userQuest())
        runner().run(0)
        user = "ala"
        runner().run(0)
        assertEquals("ala", store.state.account)
        assertEquals(1, store.state.requestsToday)
    }

    @Test
    fun theNextRunStaysBetweenOneAndSixHours() = runTest {
        repo.items = listOf(userQuest(created = QuestNow - 1.hours, expires = QuestNow + 20.hours))
        val next = runner().run(0) as QuestReminderNext.After
        assertTrue(next.delay >= QuestReminderRunner.MIN_GAP && next.delay <= QuestReminderRunner.MAX_GAP)
    }

    @Test
    fun theRunnerNeverStartsAQuest() = runTest {
        repo.items = emptyList()
        runner().run(0)
        clock.advance(7.hours)
        runner().run(0)
        assertEquals(0, repo.starts)
    }



    @Test
    fun withTorNotReadyTheRunAsksNothingSpendsNoDailyBudgetAndRetriesOnce() = runTest {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy)) {
            route = RouteController(mode)
            assertEquals(QuestReminderNext.Retry, runner().run(0), "$mode")
            assertEquals(QuestReminderNext.After(QuestReminderRunner.MIN_GAP), runner().run(1), "$mode: then the next run is an hour away, not a loop")
        }
        assertEquals(0, repo.lists, "no request at all")
        assertEquals(0, store.state.requestsToday, "a blocked route does not use up the day's reads")
        assertTrue(notifier.events.isEmpty())
    }

    @Test
    fun onceTheRouteIsReadyTheRunReadsOverIt() = runTest {
        val controller = RouteController(RouteMode.Tor)
        route = controller
        repo.items = listOf(userQuest(uuid = "a", status = QuestStatus.Completed, created = QuestNow - 10.hours))
        assertEquals(QuestReminderNext.Retry, runner().run(0))
        controller.reportReady(RouteMode.Tor, 9050)
        assertTrue(runner().run(0) is QuestReminderNext.After)
        assertEquals(1, repo.lists)
    }
}
