package pl.hejtownik.android.automation

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.core.automation.AutomationKind
import pl.hejtownik.core.automation.AutomationState
import pl.hejtownik.core.automation.DryRunEntry
import pl.hejtownik.core.automation.QuestAutomationLimits
import pl.hejtownik.core.automation.StopReason
import pl.hejtownik.core.automation.StopRecord
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class QuestAutomationViewModelTest {

    private val now = Instant.fromEpochMilliseconds(1_790_751_775_000L)
    private val fixedClock = object : Clock { override fun now() = now }
    private val state = MutableStateFlow(AutomationState())
    private val unlocked = MutableStateFlow(true)
    private var stops = 0
    private lateinit var prefs: AutomationPrefsStore

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(AutomationPrefsStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        prefs = AutomationPrefsStore.of(context)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.vm(): QuestAutomationViewModel {
        val vm = QuestAutomationViewModel(prefs, state, { stops++ }, unlocked, fixedClock)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.ui.collect { } }
        return vm
    }

    @Test
    fun offByDefaultWithEveryKindOffAndNothingConfirmed() {
        val p = prefs.state.value
        assertFalse(p.enabled)
        assertFalse(p.piorun)
        assertFalse(p.start)
        assertFalse(p.comment)
        assertFalse(p.consented)
        assertEquals(emptyList(), p.comments)
    }

    @Test
    fun theFirstSwitchOnOnlyAsksAndChangesNothing() = runTest {
        val vm = vm()
        vm.setEnabled(true)
        runCurrent()
        assertTrue(vm.ui.value.askingConsent)
        assertFalse(prefs.state.value.enabled)
        assertFalse(prefs.state.value.consented)
        assertFalse(vm.ui.value.on)
    }

    @Test
    fun cancellingTheQuestionLeavesItOff() = runTest {
        val vm = vm()
        vm.setEnabled(true)
        vm.dismissConsent()
        runCurrent()
        assertFalse(vm.ui.value.askingConsent)
        assertFalse(prefs.state.value.enabled)
        assertFalse(prefs.state.value.consented)
        vm.confirmConsent()
        runCurrent()
        assertFalse(prefs.state.value.enabled, "a confirmation with no question open does nothing")
    }

    @Test
    fun confirmingSwitchesItOnAndTheQuestionIsNotAskedAgain() = runTest {
        val vm = vm()
        vm.setEnabled(true)
        vm.confirmConsent()
        runCurrent()
        assertTrue(prefs.state.value.enabled)
        assertTrue(prefs.state.value.consented)
        assertTrue(vm.ui.value.on)
        vm.setEnabled(false)
        runCurrent()
        assertEquals(1, stops)
        prefs.update { it.copy(enabled = false) }
        vm.setEnabled(true)
        runCurrent()
        assertFalse(vm.ui.value.askingConsent, "asked once")
        assertTrue(prefs.state.value.enabled)
    }

    @Test
    fun withTheEliteOptionsLockedItIsNotOnEvenIfChosen() = runTest {
        prefs.update { it.copy(enabled = true, consented = true) }
        unlocked.value = false
        val vm = vm()
        runCurrent()
        assertFalse(vm.ui.value.on)
    }

    @Test
    fun aStopKeepsItOffAndRefusesToSwitchOnFor24Hours() = runTest {
        prefs.update { it.copy(consented = true) }
        state.value = AutomationState(stoppedUntil = now + 20.hours, lastStop = StopRecord(StopReason.TooManyRequests, now - 4.hours))
        val vm = vm()
        runCurrent()
        assertNotNull(vm.ui.value.lockedUntil)
        vm.setEnabled(true)
        runCurrent()
        assertFalse(prefs.state.value.enabled)
        assertFalse(vm.ui.value.askingConsent)
        state.value = AutomationState(stoppedUntil = now - 1.hours, lastStop = StopRecord(StopReason.TooManyRequests, now - 25.hours))
        runCurrent()
        assertNull(vm.ui.value.lockedUntil)
        vm.setEnabled(true)
        runCurrent()
        assertTrue(prefs.state.value.enabled)
    }

    @Test
    fun theKindSwitchesAreIndependent() = runTest {
        val vm = vm()
        vm.setPiorun(true)
        vm.setStart(true)
        vm.setComment(true)
        runCurrent()
        assertTrue(prefs.state.value.piorun && prefs.state.value.start && prefs.state.value.comment)
        vm.setStart(false)
        assertTrue(prefs.state.value.piorun && !prefs.state.value.start && prefs.state.value.comment)
    }

    @Test
    fun theCommentListIsTheOwnersAndIsCleanedAndKept() = runTest {
        val vm = vm()
        vm.saveComments("  Dobre \n\nCiekawe\nDobre\n")
        runCurrent()
        assertEquals(listOf("Dobre", "Ciekawe"), prefs.state.value.comments)

        val again = AutomationPrefsStore.of(ApplicationProvider.getApplicationContext<Context>())
        assertEquals(listOf("Dobre", "Ciekawe"), again.state.value.comments)
        assertTrue(QuestAutomationLimits.MAX_COMMENTS > 1)
    }

    @Test
    fun theCountersComeFromTheState() = runTest {
        state.value = AutomationState(actions = listOf(now - 10.hours, now - 30.minutes, now - 5.minutes))
        val vm = vm()
        runCurrent()
        assertEquals(2, vm.ui.value.counters.lastHour)
        assertEquals(3, vm.ui.value.counters.lastDay)
    }

    @Test
    fun theRehearsalAndTheQuietHoursAreChosenOnTheScreenAndTheRehearsalListIsShown() = runTest {
        val model = vm()
        model.setDryRun(true)
        model.setQuiet(false)
        state.value = AutomationState(dryLog = listOf(DryRunEntry(now, AutomationKind.Piorun, "p1")))
        runCurrent()

        assertTrue(prefs.state.value.dryRun)
        assertFalse(prefs.state.value.quiet)
        assertEquals("p1", model.ui.value.dryLog.single().postSlug)
    }
}
