package pl.hejtownik.core.livewatch.source

import pl.hejtownik.core.livewatch.source.StreamCursor.Verdict
import pl.hejtownik.core.testing.TestClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class StreamCursorTest {

    private val clock = TestClock(at(3600))

    private fun primed(capacity: Int = 600, vararg keys: Pair<String, Int>): StreamCursor {
        val cursor = StreamCursor(clock, capacity)
        val tick = cursor.begin()
        keys.forEach { (key, n) -> tick.offer(key, at(n)) }
        tick.commit()
        return cursor
    }

    @Test
    fun theFirstTickIsTheBaselineAndEverythingInItIsNew() {
        val cursor = StreamCursor(clock)
        assertFalse(cursor.isPrimed)
        val tick = cursor.begin()
        assertTrue(tick.baseline)
        assertEquals(Verdict.New, tick.offer("a", at(5)))
        assertEquals(Verdict.New, tick.offer("b", at(1)))
        tick.commit()
        assertTrue(cursor.isPrimed)
        assertFalse(cursor.begin().baseline)
    }

    @Test
    fun anEmptyBaselineStillPrimesTheCursor() {
        val cursor = StreamCursor(clock)
        cursor.begin().commit()
        assertTrue(cursor.isPrimed)
    }

    @Test
    fun aSeenKeyIsNotNewAgainAndANewerOneIs() {
        val cursor = primed(600, "a" to 1, "b" to 2)
        val tick = cursor.begin()
        assertEquals(Verdict.Seen, tick.offer("b", at(2)))
        assertEquals(Verdict.New, tick.offer("c", at(3)))
    }

    @Test
    fun aPageThatIsOnlyReSortedIsNotNew() {
        val cursor = primed(600, "a" to 1, "b" to 2, "c" to 3)
        val tick = cursor.begin()
        listOf("a" to 1, "c" to 3, "b" to 2).forEach { (key, n) -> assertEquals(Verdict.Seen, tick.offer(key, at(n))) }
    }

    @Test
    fun anItemWithTheNewestTimestampButAnotherKeyIsNew() {
        val cursor = primed(600, "a" to 5)
        val tick = cursor.begin()
        assertEquals(Verdict.New, tick.offer("b", at(5)))
    }

    @Test
    fun anUnseenItemOlderThanTheCursorSlidIntoThePageAndIsNotNews() {
        val cursor = primed(600, "a" to 1000, "b" to 990)
        val tick = cursor.begin()
        assertEquals(Verdict.Older, tick.offer("z", at(3)))
        tick.commit()
        assertEquals(Verdict.Seen, cursor.begin().offer("z", at(3)))
    }

    @Test
    fun theSameKeyTwiceInOneTickIsOneItem() {
        val cursor = primed(600, "a" to 1)
        val tick = cursor.begin()
        assertEquals(Verdict.New, tick.offer("b", at(2)))
        assertEquals(Verdict.Seen, tick.offer("b", at(2)))
    }

    @Test
    fun anItemWithoutATimeIsNewOnlyOnce() {
        val cursor = primed(600, "a" to 10)
        val tick = cursor.begin()
        assertEquals(Verdict.New, tick.offer("r1", null))
        tick.commit()
        assertEquals(Verdict.Seen, cursor.begin().offer("r1", null))
    }

    @Test
    fun aTickThatIsNotCommittedRemembersNothing() {
        val cursor = primed(600, "a" to 1)
        val dropped = cursor.begin()
        dropped.offer("b", at(2))
        assertEquals(Verdict.New, cursor.begin().offer("b", at(2)))
    }

    @Test
    fun theRingForgetsTheOldestKeyPastItsCapacity() {
        val cursor = primed(3, "a" to 1000, "b" to 1100, "c" to 1200)
        val tick = cursor.begin()
        tick.offer("d", at(1300))
        tick.commit()
        val next = cursor.begin()
        assertEquals(Verdict.Seen, next.offer("d", at(1300)))
        assertEquals(Verdict.Seen, next.offer("c", at(1200)))
        assertEquals(Verdict.Seen, next.offer("b", at(1100)))
        assertEquals(Verdict.Older, next.offer("a", at(1000)))
    }

    @Test
    fun aBurstOfFortyInOneTickIsAllNewOnceAndNoneTwice() {
        val cursor = primed(600, "a" to 1)
        val tick = cursor.begin()
        val verdicts = (2..41).map { tick.offer("k$it", at(it)) }
        assertTrue(verdicts.all { it == Verdict.New })
        tick.commit()
        val again = cursor.begin()
        assertTrue((2..41).all { again.offer("k$it", at(it)) == Verdict.Seen })
    }

    @Test
    fun resetMakesTheNextTickABaselineAgain() {
        val cursor = primed(600, "a" to 1)
        cursor.reset()
        assertTrue(cursor.begin().baseline)
    }

    @Test
    fun anItemThatShowsUpLateButWithinTheSlackIsStillNews() {
        val cursor = primed(600, "a" to 1000)
        val tick = cursor.begin()
        assertEquals(Verdict.New, tick.offer("late", at(1000) - 90.seconds))
        assertEquals(Verdict.Older, tick.offer("very-late", at(1000) - 150.seconds))
    }

    @Test
    fun aFutureDatedItemInTheBaselineDoesNotPinTheCursor() {
        val cursor = StreamCursor(clock)
        val first = cursor.begin()
        first.offer("far", FAR_FUTURE)
        first.commit()
        assertEquals(Verdict.New, cursor.begin().offer("real-now", at(3600)))
        clock.current = at(4000)
        assertEquals(Verdict.New, cursor.begin().offer("real-later", at(3990)))
    }

    @Test
    fun aFutureDatedItemInALaterTickDoesNotPinTheCursorEither() {
        val cursor = primed(600, "a" to 3500)
        val tick = cursor.begin()
        assertEquals(Verdict.New, tick.offer("far", FAR_FUTURE))
        tick.commit()
        clock.current = at(3700)
        val next = cursor.begin()
        assertEquals(Verdict.New, next.offer("real", at(3690)))
        assertEquals(Verdict.New, next.offer("real-2", at(3700)))
    }

    @Test
    fun theClampedTimeIsAtMostFiveMinutesAheadOfTheClock() {
        assertEquals(at(3600) + 5.minutes, FAR_FUTURE.clampedTo(at(3600)))
        assertEquals(at(100), at(100).clampedTo(at(3600)))
    }

    private companion object {
        val FAR_FUTURE: Instant = Instant.parse("2099-01-01T00:00:00Z")
    }
}
