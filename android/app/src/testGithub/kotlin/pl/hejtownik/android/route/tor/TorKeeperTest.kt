package pl.hejtownik.android.route.tor

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TorKeeperTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private class RecordingStarter(var failWith: Exception? = null) : TorStarter {
        var starts = 0

        override fun start() {
            failWith?.let { throw it }
            starts++
        }
    }

    private val visible = MutableStateFlow(false)
    private val background = MutableStateFlow(false)
    private val starter = RecordingStarter()
    private val keeper = TorKeeper(starter, visible, background, idleAfter = 2.minutes)



    @Test
    fun nothingIsStartedWhileTheAppIsNotVisible() = runTest(dispatcher) {
        var result: TorStart? = null
        scope.launch { result = keeper.startWhenVisible() }
        advanceTimeBy(10.minutes)
        runCurrent()
        assertEquals(0, starter.starts, "a process started by a worker or at boot is not visible: the service is not started")
        assertEquals(null, result)
    }

    @Test
    fun theServiceIsStartedOnceTheAppBecomesVisible() = runTest(dispatcher) {
        var result: TorStart? = null
        scope.launch { result = keeper.startWhenVisible() }
        advanceUntilIdle()
        assertEquals(0, starter.starts)
        visible.value = true
        advanceUntilIdle()
        assertEquals(1, starter.starts)
        assertEquals(TorStart.Started, result)
    }

    @Test
    fun aVisibleAppStartsImmediatelyAndExactlyOnce() = runTest(dispatcher) {
        visible.value = true
        assertEquals(TorStart.Started, keeper.startWhenVisible())
        assertEquals(1, starter.starts)
    }

    @Test
    fun aRefusalOfThePlatformIsReportedAndNotRetried() = runTest(dispatcher) {
        visible.value = true
        starter.failWith = IllegalStateException("not allowed")
        assertEquals(TorStart.Refused, keeper.startWhenVisible())
        advanceTimeBy(10.minutes)
        assertEquals(0, starter.starts)
    }

    @Test
    fun aSecurityRefusalIsAlsoAnAnswerNotACrash() = runTest(dispatcher) {
        visible.value = true
        starter.failWith = SecurityException("missing permission")
        assertEquals(TorStart.Refused, keeper.startWhenVisible())
    }



    private fun watchIdle(): () -> Boolean {
        var idle = false
        scope.launch {
            keeper.awaitIdle()
            idle = true
        }
        return { idle }
    }

    @Test
    fun aVisibleAppIsNeverIdle() = runTest(dispatcher) {
        visible.value = true
        val idle = watchIdle()
        advanceTimeBy(30.minutes)
        runCurrent()
        assertFalse(idle())
    }

    @Test
    fun anAppInTheBackgroundWithNothingToPollIsIdleAfterTwoMinutes() = runTest(dispatcher) {
        val idle = watchIdle()
        advanceTimeBy(2.minutes - 1.seconds)
        runCurrent()
        assertFalse(idle(), "not before the two minutes are over")
        advanceTimeBy(2.seconds)
        runCurrent()
        assertTrue(idle())
    }

    @Test
    fun messageNotificationsOrQuestRemindersKeepTorInTheBackground() = runTest(dispatcher) {
        background.value = true
        val idle = watchIdle()
        advanceTimeBy((24 * 60).minutes)
        runCurrent()
        assertFalse(idle())
    }

    @Test
    fun comingBackWithinTheTwoMinutesStartsTheCountAgain() = runTest(dispatcher) {
        val idle = watchIdle()
        advanceTimeBy(1.minutes + 59.seconds)
        visible.value = true
        runCurrent()
        visible.value = false
        runCurrent()
        advanceTimeBy(1.minutes + 59.seconds)
        runCurrent()
        assertFalse(idle(), "the two minutes count from the last time the app was left")
        advanceTimeBy(2.seconds)
        runCurrent()
        assertTrue(idle())
    }

    @Test
    fun switchingTheNeedForBackgroundOffStartsTheCountFromThen() = runTest(dispatcher) {
        background.value = true
        val idle = watchIdle()
        advanceTimeBy(10.minutes)
        background.value = false
        runCurrent()
        advanceTimeBy(1.minutes + 59.seconds)
        runCurrent()
        assertFalse(idle())
        advanceTimeBy(2.seconds)
        runCurrent()
        assertTrue(idle())
    }
}
