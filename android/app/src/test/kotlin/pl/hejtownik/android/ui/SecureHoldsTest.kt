package pl.hejtownik.android.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class SecureHoldsTest {

    private val applied = mutableListOf<Boolean>()
    private val holds = SecureHolds { applied += it }

    @Test
    fun theFlagGoesOnWithTheFirstHolderAndOffWithTheLast() {
        holds.acquire()
        assertEquals(listOf(true), applied)
        holds.release()
        assertEquals(listOf(true, false), applied)
        assertEquals(0, holds.count)
    }

    @Test
    fun theOldScreenLeavingAfterTheNewOneArrivedKeepsTheFlag() {
        holds.acquire()
        holds.acquire()
        holds.release()
        assertEquals(listOf(true), applied, "the flag was set once and never cleared")
        assertEquals(1, holds.count)
        holds.release()
        assertEquals(listOf(true, false), applied)
    }

    @Test
    fun theOldScreenLeavingBeforeTheNewOneArrivedClearsAndTheNewOneSetsItAgain() {
        holds.acquire()
        holds.release()
        holds.acquire()
        assertEquals(listOf(true, false, true), applied)
    }

    @Test
    fun aReleaseWithoutAnAcquireChangesNothing() {
        holds.release()
        assertEquals(emptyList(), applied)
        assertEquals(0, holds.count)
        holds.acquire()
        assertEquals(listOf(true), applied)
    }
}
