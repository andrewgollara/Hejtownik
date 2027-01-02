package pl.hejtownik.core.livewatch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class RequestBudgetTest {
    private val dayOf: (kotlin.time.Instant) -> Long = { it.toEpochMilliseconds() / 86_400_000L }
    private val t0 = TestEpoch

    private fun budget(burst: Int = 0, restored: DayUsage? = null) = RequestBudget(dayOf, burst, restored)

    @Test
    fun aRequestWaitsUntilTheOldestOneLeavesTheMinute() {
        val b = budget()
        b.record(t0, 1)
        b.record(t0 + 10.seconds, 1)
        assertEquals(t0 + 5.seconds, b.earliestStart(t0 + 5.seconds, 1, perMinute = 3))
        b.record(t0 + 20.seconds, 1)
        assertEquals(t0 + 60.seconds, b.earliestStart(t0 + 30.seconds, 1, perMinute = 3))
        assertEquals(t0 + 70.seconds, b.earliestStart(t0 + 30.seconds, 2, perMinute = 3))
        assertEquals(t0 + 61.seconds, b.earliestStart(t0 + 61.seconds, 1, perMinute = 3))
    }

    @Test
    fun theBurstIsSpentOnceAndNeverCountsAgainstTheMinute() {
        val b = budget(burst = 8)
        repeat(8) { b.record(t0 + it.seconds, 1) }
        assertEquals(8, b.usedToday(t0 + 8.seconds))
        assertEquals(t0 + 8.seconds, b.earliestStart(t0 + 8.seconds, 1, perMinute = 4))
        repeat(4) { b.record(t0 + 9.seconds + it.seconds, 1) }
        assertEquals(t0 + 69.seconds, b.earliestStart(t0 + 14.seconds, 1, perMinute = 4))
    }

    @Test
    fun whatIsLeftOfTheBurstAfterTheOpeningMinuteIsVoid() {
        val b = budget(burst = 8)
        b.record(t0, 1)
        b.record(t0 + 1.seconds, 1)
        assertEquals(t0 + 70.seconds, b.earliestStart(t0 + 70.seconds, 1, perMinute = 2))
        b.record(t0 + 70.seconds, 1)
        b.record(t0 + 71.seconds, 1)
        assertEquals(t0 + 130.seconds, b.earliestStart(t0 + 72.seconds, 1, perMinute = 2))
    }

    @Test
    fun aRequestDearerThanTheCeilingStillGoesWhenTheMinuteIsEmpty() {
        val b = budget()
        assertEquals(t0, b.earliestStart(t0, cost = 2, perMinute = 1))
        b.record(t0, 2)
        assertEquals(t0 + 60.seconds, b.earliestStart(t0 + 1.seconds, cost = 2, perMinute = 1))
    }

    @Test
    fun after429TheCeilingIsHalvedForTwoMinutes() {
        val b = budget()
        assertEquals(11, b.limit(11, t0))
        b.penalize(t0)
        assertTrue(b.penalized(t0 + 119.seconds))
        assertEquals(5, b.limit(11, t0 + 119.seconds))
        assertEquals(1, b.limit(1, t0 + 119.seconds))
        assertFalse(b.penalized(t0 + 2.minutes))
        assertEquals(11, b.limit(11, t0 + 2.minutes))
    }

    @Test
    fun theDayCounterRollsAtTheLocalMidnight() {
        val b = budget()
        b.record(t0 + 1.hours, 3)
        b.record(t0 + 23.hours, 2)
        assertEquals(5, b.usedToday(t0 + 23.hours))
        assertEquals(0, b.usedToday(t0 + 24.hours))
        b.record(t0 + 25.hours, 1)
        assertEquals(1, b.usedToday(t0 + 26.hours))
    }

    @Test
    fun restoredUsageCountsOnlyOnItsOwnDay() {
        val same = budget(restored = DayUsage(dayOf(t0), 412))
        assertEquals(412, same.usedToday(t0 + 1.hours))
        val older = budget(restored = DayUsage(dayOf(t0) - 1, 412))
        assertEquals(0, older.usedToday(t0 + 1.hours))
        assertEquals(DayUsage(dayOf(t0), 0), older.usage(t0 + 1.hours))
    }

    @Test
    fun a429VoidsWhatIsLeftOfTheBurst() {
        val b = budget(burst = 8)
        b.record(t0, 1)
        b.penalize(t0)
        b.record(t0 + 1.seconds, 1)

        assertEquals(t0 + 61.seconds, b.earliestStart(t0 + 2.seconds, 1, perMinute = 2))
    }

    @Test
    fun aRestoredCountOfTodayVoidsTheBurst() {
        val b = budget(burst = 8, restored = DayUsage(dayOf(t0), 3))
        b.record(t0, 1)
        b.record(t0 + 1.seconds, 1)

        assertEquals(t0 + 60.seconds, b.earliestStart(t0 + 2.seconds, 1, perMinute = 2))
    }

    @Test
    fun reconcilingChargesTheRealCount() {
        val b = budget()
        b.record(t0, 1)
        b.reconcile(2)

        assertEquals(3, b.usedToday(t0))
        assertEquals(t0 + 60.seconds, b.earliestStart(t0 + 1.seconds, 1, perMinute = 3))
    }

    @Test
    fun shiftingBackKeepsTheWindowAndThePenaltyRelative() {
        val b = budget()
        b.record(t0, 1)
        b.penalize(t0)
        b.shiftBack(1.hours)

        assertTrue(b.penalized(t0 - 1.hours + 1.minutes))
        assertEquals(t0 - 1.hours + 60.seconds, b.earliestStart(t0 - 1.hours + 1.seconds, 1, perMinute = 2))
    }
}
