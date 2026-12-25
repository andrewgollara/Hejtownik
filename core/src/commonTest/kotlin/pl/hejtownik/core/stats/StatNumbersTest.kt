package pl.hejtownik.core.stats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatNumbersTest {

    @Test
    fun parsesPolishFormats() {
        assertEquals(listOf(655.0), StatNumbers.all("655 km"))
        assertEquals(listOf(17107.0), StatNumbers.all("17 107 km"))
        assertEquals(listOf(330.44), StatNumbers.all("330,44 km"))
        assertEquals(listOf(1528.0), StatNumbers.all("1\u00A0528 km"))
        assertEquals(listOf(25484000.0), StatNumbers.all("25 484 000"))
        assertEquals(listOf(43504.4), StatNumbers.all("43 504,40"))
        assertEquals(listOf(4253.3), StatNumbers.all("4253.30"))
    }

    @Test
    fun otherThousandSeparatorsAndSigns() {
        assertEquals(listOf(1234567.0), StatNumbers.all("1\u202F234\u202F567"))
        assertEquals(listOf(1234.0), StatNumbers.all("1'234"))
        assertEquals(listOf(-22258.0), StatNumbers.all("-22 258 km"))
        assertEquals(listOf(-0.6), StatNumbers.all("(\u22120,6 kg)"))
        assertEquals(listOf(-0.5), StatNumbers.all("-0,5"))
    }

    @Test
    fun aSpaceThatIsNotAThousandGroupSeparatesTwoNumbers() {
        assertEquals(listOf(20.0, 18.0), StatNumbers.all("20 18"))
        assertEquals(listOf(5.0, 1234.0), StatNumbers.all("5 1234"))
        assertEquals(listOf(12345.0, 6.0), StatNumbers.all("12 345 6"))
    }

    @Test
    fun severalNumbersInOneText() {
        assertEquals(listOf(94.5, 94.0, -0.5), StatNumbers.all("94,5 -> 94,0 (-0,5)"))
    }

    @Test
    fun noNumberGivesNullAndEmpty() {
        assertNull(StatNumbers.first("brak"))
        assertEquals(emptyList(), StatNumbers.all(""))
        assertEquals(emptyList(), StatNumbers.all("-"))
    }

    @Test
    fun absurdlyLongDigitRunsAreRefusedNotOverflowed() {
        assertNull(StatNumbers.first("9".repeat(40)))
        assertEquals(listOf(7.0), StatNumbers.all("9".repeat(40) + " 7"))
    }

    @Test
    fun unitIsTheWordAfterTheFirstNumber() {
        assertEquals("km", StatNumbers.unitAfterFirst("655 km"))
        assertEquals("g", StatNumbers.unitAfterFirst("1 770 g"))
        assertEquals("szt.", StatNumbers.unitAfterFirst("5 szt."))
        assertNull(StatNumbers.unitAfterFirst("20"))
        assertNull(StatNumbers.unitAfterFirst("no number"))
        assertNull(StatNumbers.unitAfterFirst("5 a unit that is far too long to be one, really"))
    }

    @Test
    fun equationOfACountUpPost() {
        val e = StatNumbers.equation("420 395 + 19 = 420 414")!!
        assertEquals(420395.0, e.start)
        assertEquals(listOf(19.0), e.terms)
        assertEquals(420414.0, e.end)
    }

    @Test
    fun equationOfACountDownPostKeepsTheSigns() {
        val e = StatNumbers.equation("287 895,12 - 2,46 - 3,14 = 287 889,52")!!
        assertEquals(287895.12, e.start)
        assertEquals(listOf(-2.46, -3.14), e.terms)
        assertEquals(287889.52, e.end)
    }

    @Test
    fun equationToleratesNoSpacesAndOddSeparators() {
        val e = StatNumbers.equation("384386,5-5,3=384381,2")!!
        assertEquals(384386.5, e.start)
        assertEquals(listOf(-5.3), e.terms)
        assertEquals(384381.2, e.end)
        val f = StatNumbers.equation("1\u00A0000 + 5 + 6 = 1\u00A0011")!!
        assertEquals(listOf(5.0, 6.0), f.terms)
    }

    @Test
    fun notAnEquation() {
        assertNull(StatNumbers.equation("Bęben: 94,5cm (-0,5cm)"))
        assertNull(StatNumbers.equation("= 5"))
        assertNull(StatNumbers.equation("5 + 6"))
        assertNull(StatNumbers.equation(""))
    }

    @Test
    fun anEquationWithManyTermsIsCapped() {
        val text = "0" + " + 1".repeat(1000) + " = 1000"
        val e = StatNumbers.equation(text)!!
        assertEquals(StatNumbers.MAX_TERMS, e.terms.size)
    }
}
