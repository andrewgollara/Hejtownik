package pl.hejtownik.android.stats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MyMonthFiguresTest {

    @Test
    fun aFigureIsKeptPerChallengeAndFoundWhateverTheTagWasWrittenLike() {
        val figures = MyMonthFigures()
        figures.remember("#Bebensmalcu", "2026-12", cell("83,2 kg"))
        figures.remember("rowerowyrownik", "2026-12", cell("900 km"))
        assertEquals("83,2 kg", figures.of("bębensmalcu", 2026, 12)?.text)
        assertEquals("900 km", figures.of("rowerowyrownik", 2026, 12)?.text)
        assertNull(figures.of("sztafeta", 2026, 12))
    }

    @Test
    fun aFigureOfAnotherMonthIsNotShownAsThisMonths() {
        val figures = MyMonthFigures()
        figures.remember("rowerowyrownik", "2026-11", cell("900 km"))
        assertNull(figures.of("rowerowyrownik", 2026, 12))
        assertEquals("900 km", figures.of("rowerowyrownik", 2026, 11)?.text)
    }

    @Test
    fun theSitesShortAndLongMonthLabelsAreTheSameMonthAndAnOddLabelIsNotRemembered() {
        val figures = MyMonthFigures()
        figures.remember("sztafeta", "2026-1", cell("12 km"))
        assertEquals("12 km", figures.of("sztafeta", 2026, 1)?.text)
        figures.remember("sztafeta", "ten miesiąc", cell("99 km"))
        figures.remember("sztafeta", null, cell("99 km"))
        assertEquals("12 km", figures.of("sztafeta", 2026, 1)?.text)
    }

    @Test
    fun clearForgetsEverything() {
        val figures = MyMonthFigures()
        figures.remember("sztafeta", "2026-12", cell("12 km"))
        figures.clear()
        assertTrue(figures.figures.value.isEmpty())
    }
}
