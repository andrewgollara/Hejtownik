package pl.hejtownik.android.messages

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ForegroundStateTest {

    @Test
    fun nothingIsStartedAtFirst() {
        assertFalse(ForegroundState().isForeground)
    }

    @Test
    fun aStartedActivityMakesItForegroundAndTheLastStopEndsIt() {
        val state = ForegroundState()
        state.activityStarted()
        assertTrue(state.isForeground)
        state.activityStarted()
        state.activityStopped()
        assertTrue(state.isForeground, "one of two is still up")
        state.activityStopped()
        assertFalse(state.isForeground)
    }

    @Test
    fun aStrayStopNeverGoesBelowZero() {
        val state = ForegroundState()
        state.activityStopped()
        state.activityStopped()
        assertFalse(state.isForeground)
        state.activityStarted()
        assertTrue(state.isForeground, "one start is one start, whatever stray stops came before")
    }

    @Test
    fun theFlowFollowsTheCount() {
        val state = ForegroundState()
        assertFalse(state.foreground.value)
        state.activityStarted()
        state.activityStarted()
        assertTrue(state.foreground.value)
        state.activityStopped()
        assertTrue(state.foreground.value, "one of two is still up")
        state.activityStopped()
        assertFalse(state.foreground.value)
        state.activityStopped()
        assertFalse(state.foreground.value)
    }
}
