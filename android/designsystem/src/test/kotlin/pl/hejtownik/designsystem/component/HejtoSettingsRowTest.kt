package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HejtoSettingsRowTest {

    @Test
    fun aShortValueStaysAtTheEndOfTheRowAtANormalFont() {
        assertFalse(settingsValueGoesUnderText("Jak na koncie", fontScale = 1f))
        assertFalse(settingsValueGoesUnderText("Gorące", fontScale = 1.15f))
    }

    @Test
    fun aRowWithAnInfoIconStacksAValueSoonerBecauseTheIconTakesTheTitlesRoom() {
        assertFalse(settingsValueGoesUnderText("Wszystkie", fontScale = 1f, hasInfo = true))
        assertTrue(settingsValueGoesUnderText("Gorące, 24 godz.", fontScale = 1f, hasInfo = true))
        assertFalse(settingsValueGoesUnderText("Gorące, 24 godz.", fontScale = 1f, hasInfo = false))
    }

    @Test
    fun aLongValueGoesUnderTheText() {
        assertTrue(settingsValueGoesUnderText("Brak (ostatnio używana)", fontScale = 1f))
    }

    @Test
    fun anyValueGoesUnderTheTextAtALargeFont() {
        assertTrue(settingsValueGoesUnderText("Jak na koncie", fontScale = 1.3f))
    }
}
