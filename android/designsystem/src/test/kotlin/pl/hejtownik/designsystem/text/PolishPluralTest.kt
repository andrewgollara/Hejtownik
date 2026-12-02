package pl.hejtownik.designsystem.text

import kotlin.test.Test
import kotlin.test.assertEquals

class PolishPluralTest {

    private fun komentarze(n: Int) = "$n " + PolishPlural.pick(n, "komentarz", "komentarze", "komentarzy")

    @Test
    fun oneIsOnlyExactlyOne() {
        assertEquals(PolishPluralForm.One, PolishPlural.form(1))
        assertEquals(PolishPluralForm.One, PolishPlural.form(-1))
        assertEquals(PolishPluralForm.Many, PolishPlural.form(21), "21 komentarzy, not komentarz")
        assertEquals(PolishPluralForm.Many, PolishPlural.form(101))
    }

    @Test
    fun fewIsTwoToFourExceptTheTeens() {
        for (n in listOf(2, 3, 4, 22, 23, 24, 32, 102, 1002)) {
            assertEquals(PolishPluralForm.Few, PolishPlural.form(n), "n=$n")
        }
        for (n in listOf(12, 13, 14, 112, 1012)) {
            assertEquals(PolishPluralForm.Many, PolishPlural.form(n), "n=$n")
        }
    }

    @Test
    fun manyCoversZeroFiveToTwentyAndTheRest() {
        for (n in listOf(0, 5, 6, 9, 10, 11, 15, 19, 20, 25, 30, 100, 111, 1000)) {
            assertEquals(PolishPluralForm.Many, PolishPlural.form(n), "n=$n")
        }
    }

    @Test
    fun pickSpellsTheSpecExample() {
        assertEquals("1 komentarz", komentarze(1))
        assertEquals("2 komentarze", komentarze(2))
        assertEquals("5 komentarzy", komentarze(5))
        assertEquals("22 komentarze", komentarze(22))
        assertEquals("0 komentarzy", komentarze(0))
    }
}
