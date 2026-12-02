package pl.hejtownik.android.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SecretTapCounterTest {

    private fun counter() = SecretTapCounter()

    @Test
    fun sevenQuickTapsOpenItAndTheThirdOneStartsTheCountdown() {
        val counter = counter()
        val outcomes = (1..7).map { counter.tap(nowMillis = it * 400L) }
        assertEquals(
            listOf(
                SecretTap.Quiet, SecretTap.Quiet,
                SecretTap.Countdown(4), SecretTap.Countdown(3), SecretTap.Countdown(2), SecretTap.Countdown(1),
                SecretTap.Open,
            ),
            outcomes,
        )
    }

    @Test
    fun afterItOpenedTheCountStartsOverAndAnEighthTapIsJustTheFirst() {
        val counter = counter()
        repeat(7) { counter.tap(it * 100L) }
        assertEquals(SecretTap.Quiet, counter.tap(800))
        assertEquals(SecretTap.Quiet, counter.tap(900))
        assertEquals(SecretTap.Countdown(4), counter.tap(1_000))
    }

    @Test
    fun aPauseOverTheGapStartsOverButExactlyTheGapDoesNot() {
        val counter = counter()
        val gap = counter.maxGapMillis
        repeat(5) { counter.tap(it * 100L) }

        assertEquals(SecretTap.Countdown(1), counter.tap(400 + gap))

        val slow = counter()
        repeat(5) { slow.tap(it * 100L) }

        assertEquals(SecretTap.Quiet, slow.tap(400 + gap + 1))
        assertEquals(SecretTap.Quiet, slow.tap(400 + gap + 2))
        assertEquals(SecretTap.Countdown(4), slow.tap(400 + gap + 3))
    }

    @Test
    fun aClockThatWentBackwardsStartsOverInsteadOfCountingForever() {
        val counter = counter()
        repeat(5) { counter.tap(10_000L + it) }
        assertEquals(SecretTap.Quiet, counter.tap(5_000))
    }

    @Test
    fun theHintShowsOnlyForTheTapsBetweenTheThirdAndTheLast() {
        val counter = counter()
        val hints = (1..7).map { (counter.tap(it * 10L) as? SecretTap.Countdown)?.remaining }
        assertEquals(listOf(null, null, 4, 3, 2, 1, null), hints)
    }

    @Test
    fun theNumbersCanBeChosenButMustMakeSense() {
        val two = SecretTapCounter(required = 2, hintFrom = 1)
        assertEquals(SecretTap.Countdown(1), two.tap(0))
        assertEquals(SecretTap.Open, two.tap(1))
        assertFailsWith<IllegalArgumentException> { SecretTapCounter(required = 0) }
        assertFailsWith<IllegalArgumentException> { SecretTapCounter(required = 3, hintFrom = 3) }
        assertFailsWith<IllegalArgumentException> { SecretTapCounter(required = 3, hintFrom = 0) }
        assertFailsWith<IllegalArgumentException> { SecretTapCounter(maxGapMillis = 0) }
    }
}
