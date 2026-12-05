package pl.hejtownik.designsystem.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsSearchTest {

    @Test
    fun caseAndPolishLettersDoNotCount() {
        assertEquals("zolty zrodlo lodz", SettingsSearch.normalize("ŻÓŁTY Źródło Łódź"))
        assertEquals("czarne tlo", SettingsSearch.normalize("Czarne tło"))
    }

    @Test
    fun aQueryWithoutAccentsFindsTheAccentedRow() {
        assertTrue(SettingsSearch.matches("zolty", "Żółty kolor"))
        assertTrue(SettingsSearch.matches("TLO", "Czarne tło (AMOLED)"))
        assertTrue(SettingsSearch.matches("ciemny", "Motyw", "Jasny, ciemny albo taki jak w telefonie."))
        assertTrue(SettingsSearch.matches("czarne", "Czarne tło (AMOLED)", null, "czarny czerń"))
    }

    @Test
    fun aQueryWithAccentsFindsTextWithout() {
        assertTrue(SettingsSearch.matches("czerń", "czern"))
    }

    @Test
    fun everyWordMustBeThereInAnyOrder() {
        assertTrue(SettingsSearch.matches("tlo czarne", "Czarne tło"))
        assertFalse(SettingsSearch.matches("czarne okno", "Czarne tło"))
    }

    @Test
    fun aBlankQueryMatchesEverythingAndAWordInsideAWordCounts() {
        assertTrue(SettingsSearch.matches("", "cokolwiek"))
        assertTrue(SettingsSearch.matches("   ", "cokolwiek"))
        assertTrue(SettingsSearch.matches("oty", "Motyw jasny"))
    }

    @Test
    fun nothingMatchesWhenNoFieldHasTheWord() {
        assertFalse(SettingsSearch.matches("xyz", "Motyw", null, ""))
        assertEquals(emptyList(), SettingsSearch.words("  "))
    }
}
