package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InitialsTest {

    @Test
    fun singleWordTakesTwoLetters() {
        assertEquals("KA", initialsOf("kasia"))
        assertEquals("A", initialsOf("a"))
    }

    @Test
    fun separatedPartsTakeOneLetterEach() {
        assertEquals("JK", initialsOf("jan_kowalski"))
        assertEquals("AM", initialsOf("anna-maria.k"))
        assertEquals("JK", initialsOf("Jan Kowalski"))
    }

    @Test
    fun polishLettersUppercase() {
        assertEquals("ŁU", initialsOf("łukasz"))
        assertEquals("ŻZ", initialsOf("żaba_zielona"))
    }

    @Test
    fun blankBecomesQuestionMark() {
        assertEquals("?", initialsOf(""))
        assertEquals("?", initialsOf("   "))
        assertEquals("?", initialsOf("__"))
    }

    @Test
    fun theStyleSizeIsKeptWhileItFitsTheCircle() {

        assertEquals(14f, initialsFontSizeSp(styleSp = 14f, circleDp = 40f, fontScale = 1f))
        assertEquals(22f, initialsFontSizeSp(styleSp = 22f, circleDp = 64f, fontScale = 1f))
    }

    @Test
    fun theSizeIsCappedToAFractionOfTheCircleOnceTheFontScaleIsApplied() {

        assertEquals(9f, initialsFontSizeSp(styleSp = 14f, circleDp = 40f, fontScale = 2f), 0.001f)
        assertEquals(18f / 1.3f, initialsFontSizeSp(styleSp = 14f, circleDp = 40f, fontScale = 1.3f), 0.001f)
        assertEquals(64f * 0.45f / 2f, initialsFontSizeSp(styleSp = 22f, circleDp = 64f, fontScale = 2f), 0.001f)
    }

    @Test
    fun theRenderedSizeNeverExceedsTheCapForAnyFontScale() {
        for (scale in listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f, 2f, 3f)) {
            val rendered = initialsFontSizeSp(styleSp = 14f, circleDp = 40f, fontScale = scale) * scale
            assertTrue(rendered <= 40f * 0.45f + 0.001f, "scale $scale rendered $rendered dp")
        }
    }

    @Test
    fun aBrokenFontScaleIsTreatedAsOne() {
        assertEquals(14f, initialsFontSizeSp(styleSp = 14f, circleDp = 40f, fontScale = 0f))
        assertEquals(14f, initialsFontSizeSp(styleSp = 14f, circleDp = 40f, fontScale = -2f))
    }
}
