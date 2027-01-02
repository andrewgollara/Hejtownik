package pl.hejtownik.android.automation

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.route.FakeRoutePolicy
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.automation.QuestAutomationEngine
import pl.hejtownik.core.automation.QuestAutomationRunner
import pl.hejtownik.core.automation.StopReason
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteState
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class QuestAutomationControllerTest {

    private class Scheduler : AutomationScheduler {
        val calls = mutableListOf<String>()
        override fun ensureScheduled(delay: Duration) { calls += "ensure" }
        override fun scheduleNext(delay: Duration) { calls += "next" }
        override fun cancel() { calls += "cancel" }
    }

    private class Notifier : AutomationNotifier {
        val calls = mutableListOf<String>()
        var canPost = true
        override fun running(): Boolean { if (canPost) calls += "running"; return canPost }
        override fun cancelRunning() { calls += "cancelRunning" }
        override fun stopped(reason: StopReason) { calls += "stopped:$reason" }
    }

    private val loggedIn = SessionState.LoggedIn("ola", Instant.parse("2027-01-01T00:00:00Z"))
    private val clock = MovingClock()
    private val api = ScriptedApi(clock)
    private val session = MutableStateFlow<SessionState>(loggedIn)
    private val foreground = MutableStateFlow(false)
    private val unlocked = MutableStateFlow(true)
    private val scheduler = Scheduler()
    private val notifier = Notifier()
    private val store = MemoryAutomationStore()
    private var allowed = true
    private var route: RoutePolicy = RoutePolicy.Off
    private lateinit var prefs: AutomationPrefsStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(AutomationPrefsStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        prefs = AutomationPrefsStore.of(context)
    }

    private fun on(piorun: Boolean = true) = prefs.update { it.copy(enabled = true, consented = true, piorun = piorun, quiet = false) }

    private fun TestScope.controller(): QuestAutomationController {
        val engine = QuestAutomationEngine(
            api = api, store = store, settings = { prefs.state.value.settings(unlocked.value) }, account = { "ola" },
            route = route, clock = clock, random = Random(3), utcOffset = { Duration.ZERO },
        )
        return QuestAutomationController(
            engine = engine, runner = QuestAutomationRunner(engine, clock), prefs = prefs, eliteUnlocked = unlocked, sessions = session,
            foreground = foreground, scheduler = scheduler, notifier = notifier, notificationsAllowed = { allowed }, route = route,
            scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
            sleep = { d -> clock.current += d; delay(d) },
        )
    }



    @Test
    fun inTheForegroundItGivesPioruniesUpToTheThresholdAndNoMore() = runTest {
        on()
        foreground.value = true
        controller().start()
        advanceTimeBy(20.minutes.inWholeMilliseconds)
        runCurrent()

        assertEquals(3, api.likes)
    }

    @Test
    fun withTheAppInTheBackgroundTheForegroundLoopDoesNothing() = runTest {
        on()
        controller().start()
        advanceTimeBy(20.minutes.inWholeMilliseconds)
        runCurrent()

        assertEquals(emptyList(), api.calls)
    }

    @Test
    fun withTheOptionOffNothingRunsAndNothingIsScheduled() = runTest {
        foreground.value = true
        controller().start()
        advanceTimeBy(5.minutes.inWholeMilliseconds)
        runCurrent()

        assertEquals(emptyList(), api.calls)
        assertEquals(listOf("cancel"), scheduler.calls)
    }

    @Test
    fun lockingTheEliteOptionsSwitchesItOffInEffect() = runTest {
        on()
        unlocked.value = false
        foreground.value = true
        controller().start()
        advanceTimeBy(5.minutes.inWholeMilliseconds)
        runCurrent()

        assertEquals(emptyList(), api.calls)
    }

    @Test
    fun onlyWhileLoggedIn() = runTest {
        on()
        foreground.value = true
        session.value = SessionState.Unknown
        controller().start()
        advanceTimeBy(5.minutes.inWholeMilliseconds)
        runCurrent()
        assertEquals(emptyList(), api.calls)
        assertEquals(emptyList(), scheduler.calls)
    }

    @Test
    fun theOptionIsScheduledOnlyWhileOnAndLoggedIn() = runTest {
        controller().start()
        assertEquals(listOf("cancel"), scheduler.calls)
        on()
        assertEquals(listOf("cancel", "ensure"), scheduler.calls)
        prefs.update { it.copy(enabled = false) }
        assertEquals(listOf("cancel", "ensure", "cancel"), scheduler.calls)
    }

    @Test
    fun leavingTheAppMidRunStopsTheForegroundLoopAtOnce() = runTest {
        on()
        foreground.value = true
        controller().start()
        advanceTimeBy(30_000)
        runCurrent()
        val soFar = api.likes
        assertTrue(soFar in 1..2, "a first like or two: $soFar")

        foreground.value = false
        advanceTimeBy(20.minutes.inWholeMilliseconds)
        runCurrent()

        assertEquals(soFar, api.likes, "nothing more once the app is not in front")
    }

    @Test
    fun lockingTheEliteOptionsSwitchesTheOptionOffForGood() = runTest {
        on()
        controller().start()
        unlocked.value = false
        runCurrent()
        assertFalse(prefs.state.value.enabled)
        unlocked.value = true
        runCurrent()
        assertFalse(prefs.state.value.enabled, "unlocking again does not bring it back")
    }

    @Test
    fun aLogoutAlsoForgetsTheConfirmation() = runTest {
        on()
        controller().start()
        session.value = SessionState.LoggedOut(null)
        runCurrent()
        assertFalse(prefs.state.value.consented)
    }

    @Test
    fun aFailingEngineEndsTheOptionAndNeverTheApp() = runTest {
        on()
        foreground.value = true
        store.failSaves = true
        controller().start()
        advanceTimeBy(5.minutes.inWholeMilliseconds)
        runCurrent()

        assertFalse(prefs.state.value.enabled)
        assertTrue(notifier.calls.any { it.startsWith("stopped") }, notifier.calls.toString())
        assertEquals(0, api.likes, "the journal could not be saved, so nothing was sent")
    }

    @Test
    fun theReceiversStopIsOffWhenItReturns() = runTest {
        on()
        controller().requestStop()
        assertFalse(prefs.state.value.enabled)
        runCurrent()
        assertEquals(StopReason.Manual, store.state.lastStop?.reason)
    }

    @Test
    fun aNotificationThatCannotBeShownMeansNoBackgroundRunAndNoRunUsedUp() = runTest {
        on()
        notifier.canPost = false
        assertEquals(BackgroundRun.Skipped, controller().runInBackground())
        assertEquals(emptyList(), api.calls)
        assertEquals(emptyList(), store.state.workRuns)
    }



    @Test
    fun aStopOfTheEngineSwitchesTheOptionOffCancelsTheJobAndSaysWhy() = runTest {
        on()
        api.failure = ApiResult.Err(ApiError.Forbidden)
        foreground.value = true
        controller().start()
        advanceTimeBy(5.minutes.inWholeMilliseconds)
        runCurrent()

        assertFalse(prefs.state.value.enabled)
        assertTrue("cancel" in scheduler.calls)
        assertTrue("stopped:Forbidden" in notifier.calls, notifier.calls.toString())
        assertEquals(1, api.calls.size, "one request, then silence")
        assertEquals(StopReason.Forbidden, store.state.lastStop?.reason)
        assertTrue(store.state.stoppedUntil != null)
    }

    @Test
    fun theOwnersStopIsOffAtOnceAndLocksNothing() = runTest {
        on()
        val c = controller()
        c.stopNow()

        assertFalse(prefs.state.value.enabled)
        assertTrue("cancel" in scheduler.calls)
        assertTrue("cancelRunning" in notifier.calls)
        assertEquals(StopReason.Manual, store.state.lastStop?.reason)
        assertEquals(null, store.state.stoppedUntil)
        assertTrue(prefs.state.value.consented, "the one-time confirmation is kept")
    }

    @Test
    fun aLogoutWithdrawsTheOption() = runTest {
        on()
        controller().start()
        session.value = SessionState.LoggedOut(null)
        runCurrent()

        assertFalse(prefs.state.value.enabled)
    }



    @Test
    fun aBackgroundRunGivesPioruniesAndShowsTheOngoingNotification() = runTest {
        on()
        val result = controller().runInBackground()

        assertEquals(BackgroundRun.Done, result)
        assertEquals(3, api.likes)
        assertEquals("running", notifier.calls.first())
        assertEquals("cancelRunning", notifier.calls.last())
    }

    @Test
    fun aBackgroundRunDoesNotStartWhileTheAppIsInFront() = runTest {
        on()
        foreground.value = true
        assertEquals(BackgroundRun.Skipped, controller().runInBackground())
        assertEquals(emptyList(), api.calls)
    }

    @Test
    fun aBackgroundRunNeverWorksUnseen() = runTest {
        on()
        allowed = false
        assertEquals(BackgroundRun.Skipped, controller().runInBackground())
        assertEquals(emptyList(), api.calls)
        assertEquals(emptyList(), notifier.calls)
    }

    @Test
    fun aBackgroundRunFailsClosedOnARouteThatIsNotReady() = runTest {
        on()
        route = FakeRoutePolicy(mode = RouteMode.Tor, state = RouteState.Blocked(RouteBlock.TunnelDown))
        assertEquals(BackgroundRun.Skipped, controller().runInBackground())
        assertEquals(emptyList(), api.calls)
        assertEquals(emptyList(), notifier.calls)
        assertEquals(null, store.state.workRuns.firstOrNull(), "no run was claimed")
    }

    @Test
    fun aBackgroundRunWithTheOptionOffIsNotWanted() = runTest {
        assertEquals(BackgroundRun.NotWanted, controller().runInBackground())
        assertEquals(emptyList(), api.calls)
    }

    @Test
    fun atMostFourBackgroundRunsInADay() = runTest {
        on(piorun = false)
        val c = controller()
        repeat(4) { assertEquals(BackgroundRun.Done, c.runInBackground()) }
        assertEquals(BackgroundRun.Skipped, c.runInBackground())
        clock.current += 25.hours
        assertEquals(BackgroundRun.Done, c.runInBackground())
    }

    @Test
    fun aBackgroundStopEndsTheOptionToo() = runTest {
        on()
        api.failure = ApiResult.Err(ApiError.RateLimited(null))
        controller().runInBackground()

        assertFalse(prefs.state.value.enabled)
        assertTrue("stopped:TooManyRequests" in notifier.calls)
        assertEquals("cancelRunning", notifier.calls.last { it.startsWith("cancel") })
    }

    @Test
    fun theNextRunIsChainedOnlyWhileTheOptionIsOn() = runTest {
        val c = controller()
        c.chainNext()
        assertEquals(emptyList(), scheduler.calls)
        on()
        c.chainNext()
        assertEquals(listOf("next"), scheduler.calls)
    }
}
