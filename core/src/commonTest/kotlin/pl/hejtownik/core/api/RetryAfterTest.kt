@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class RetryAfterTest {

    private val now = Instant.fromEpochMilliseconds(1_790_751_775_000L)

    @Test
    fun integerSecondsAreParsed() {
        assertEquals(30.seconds, RetryAfter.parse("30", now))
        assertEquals(0.seconds, RetryAfter.parse(" 0 ", now))
    }

    @Test
    fun negativeIntegerClampsToZero() {
        assertEquals(0.seconds, RetryAfter.parse("-5", now))
    }

    @Test
    fun httpDateIsRelativeToNow() {
        assertEquals(10.seconds, RetryAfter.parse("Wed, 30 Sep 2026 07:03:05 GMT", now))
    }

    @Test
    fun httpDateInThePastIsZero() {
        assertEquals(0.seconds, RetryAfter.parse("Wed, 30 Sep 2026 07:00:00 GMT", now))
    }

    @Test
    fun missingOrGarbageIsNull() {
        assertNull(RetryAfter.parse(null, now))
        assertNull(RetryAfter.parse("", now))
        assertNull(RetryAfter.parse("soon", now))
    }

    @Test
    fun fractionalOrOverflowingNumbersAreNullNotAnException() {
        assertNull(RetryAfter.parse("1.5", now))
        assertNull(RetryAfter.parse("99999999999999999999", now))
    }
}
