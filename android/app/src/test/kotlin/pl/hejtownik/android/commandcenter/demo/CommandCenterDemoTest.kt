package pl.hejtownik.android.commandcenter.demo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.commandcenter.VirtualClock
import pl.hejtownik.core.livewatch.Freshness
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.demo.DemoPhase
import pl.hejtownik.core.livewatch.freshness
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

@OptIn(ExperimentalCoroutinesApi::class)
class CommandCenterDemoTest {
    private val scheduler = TestCoroutineScheduler()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher(scheduler))

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val runs = mutableListOf<DemoRun>()

    private val demoRuns = DemoRuns { profile ->
        buildDemoRun(profile, VirtualClock(scheduler), StandardTestDispatcher(scheduler)).also { runs += it }
    }

    private fun step(seconds: Int) {
        scheduler.advanceTimeBy(seconds.seconds)
        scheduler.runCurrent()
    }

    private fun viewModel(store: ViewModelStore): CommandCenterDemoViewModel =
        ViewModelProvider(store, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = CommandCenterDemoViewModel(demoRuns) as T
        })[CommandCenterDemoViewModel::class.java]

    @Test
    fun theWholeScenarioPlaysThroughTheRealSessionWithNothingToSendWith() {
        val store = ViewModelStore()
        val vm = viewModel(store)
        vm.setScreenStarted(true)
        scheduler.runCurrent()
        val seen = linkedSetOf<Freshness>()
        val phases = linkedSetOf<DemoPhase>()
        var peak = 0
        repeat(16 * 60) {
            step(1)
            val state = vm.state.value
            val panel = state.panel.state
            seen += freshness(panel.status, runs.single().clock.now())
            phases += state.phase
            peak = maxOf(peak, panel.pulse.pending.value ?: 0)
            if (panel.status.phase == LivePhase.SessionExpired) vm.retrySession()
        }
        assertEquals(DemoPhase.entries.toList(), phases.toList())
        for (word in listOf(Freshness.Live, Freshness.Stale, Freshness.Offline, Freshness.SessionExpired, Freshness.DayLimit)) {
            assertTrue(word in seen, "$word never shown, saw $seen")
        }
        assertTrue(peak >= 28, "the pending queue rose to $peak")
        store.clear()
    }

    @Test
    fun leavingTheScreenEndsTheDemoAndTheNextOneStartsOver() {
        val first = ViewModelStore()
        val vm = viewModel(first)
        vm.setScreenStarted(true)
        step(120)
        assertTrue((vm.state.value.panel.state.pulse.pending.value ?: 0) > 0, "the demo has data after two minutes")
        first.clear()
        assertNull(runs[0].session.feed.reports.value.total, "what the demo held is dropped when it is left")
        val closedState = runs[0].session.state.value

        val second = viewModel(ViewModelStore())
        assertEquals(2, runs.size, "a new open makes a new run")
        assertEquals(DemoPhase.Calm, second.state.value.phase)
        assertNull(second.state.value.panel.state.pulse.pending.value, "nothing is carried over")
        step(10)
        assertEquals(closedState, runs[0].session.state.value, "the closed run does not tick on")
    }

    @Test
    fun theDemoViewModelIsBuiltFromDemoRunsAlone() {
        val params = CommandCenterDemoViewModel::class.java.constructors.flatMap { it.parameterTypes.toList() }
        assertEquals(listOf(DemoRuns::class.java), params)
    }

    @Test
    fun theDemoProfileIsItsOwnAndIsKeptInMemory() {
        val vm = viewModel(ViewModelStore())
        vm.setProfile(LiveProfile.Czujny)
        scheduler.runCurrent()
        assertEquals(LiveProfile.Czujny, vm.state.value.panel.profile)
        assertEquals(LiveProfile.Czujny, vm.state.value.panel.state.status.profile)
    }

    @Test
    fun przyspieszRunsTheScenarioAtOneMinutePerSecondAndIsOffByDefault() {
        val time = DemoTime()
        assertEquals(1, time.factor())
        time.setFast(true)
        assertEquals(DEMO_FAST_FACTOR, time.factor())
        val before = time.now()
        val took = measureTime { runBlocking(time.dispatcher) { delay(60.seconds) } }
        val moved = time.now() - before
        assertTrue(took < 10.seconds, "a minute of the scenario passed in $took")
        assertTrue(moved >= 55.seconds, "the demo clock ran on: $moved")
        time.setFast(false)
        assertEquals(1, time.factor())
        time.close()
    }
}
