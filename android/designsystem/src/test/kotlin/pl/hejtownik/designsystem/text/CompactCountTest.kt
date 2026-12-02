package pl.hejtownik.designsystem.text

import kotlin.test.Test
import kotlin.test.assertEquals

class CompactCountTest {

    @Test
    fun belowAThousandIsVerbatim() {
        assertEquals("0", compactCount(0))
        assertEquals("7", compactCount(7))
        assertEquals("999", compactCount(999))
    }

    @Test
    fun thousandsUseTysWithOneTruncatedDecimalBelowTen() {
        assertEquals("1 tys.", compactCount(1_000))
        assertEquals("1 tys.", compactCount(1_050))
        assertEquals("1,5 tys.", compactCount(1_500))
        assertEquals("1,9 tys.", compactCount(1_999))
        assertEquals("9,9 tys.", compactCount(9_999))
        assertEquals("10 tys.", compactCount(10_000))
        assertEquals("123 tys.", compactCount(123_456))
        assertEquals("999 tys.", compactCount(999_999))
    }

    @Test
    fun millionsUseMln() {
        assertEquals("1 mln", compactCount(1_000_000))
        assertEquals("2,5 mln", compactCount(2_500_000))
        assertEquals("12 mln", compactCount(12_000_000))
    }

    @Test
    fun negativeKeepsTheSign() {
        assertEquals("-3", compactCount(-3))
        assertEquals("-1,2 tys.", compactCount(-1_200))
    }
}

class PillCountTest {

    @Test
    fun aZeroCountIsHidden() {
        assertEquals(null, pillCount(0, showCounters = true))
        assertEquals(null, pillCount(-3, showCounters = true))
    }

    @Test
    fun aPositiveCountIsTheCompactCount() {
        assertEquals("7", pillCount(7, showCounters = true))
        assertEquals("1,2 tys.", pillCount(1_234, showCounters = true))
    }

    @Test
    fun withCountersSwitchedOffNothingIsShown() {
        assertEquals(null, pillCount(7, showCounters = false))
        assertEquals(null, pillCount(0, showCounters = false))
    }
}
