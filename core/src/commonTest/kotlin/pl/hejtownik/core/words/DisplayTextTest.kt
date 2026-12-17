package pl.hejtownik.core.words

import kotlin.test.Test
import kotlin.test.assertEquals

class DisplayTextTest {

    @Test
    fun controlZeroWidthAndBidiCharactersAreRemovedAndWhitespaceCollapsed() {
        val dirty = "  Ja\u0000n\u200b \u202eK\u2066o\u2069wal\ufeffski \n\t x\u007f"
        assertEquals("Jan Kowalski x", DisplayText.sanitize(dirty, 40))
    }

    @Test
    fun theLengthIsCappedWithoutSplittingASurrogatePair() {
        assertEquals("abc", DisplayText.sanitize("abcdef", 3))
        assertEquals("ab", DisplayText.sanitize("ab\uD83D\uDE00cd", 3))
        assertEquals("", DisplayText.sanitize(null, 10))
        assertEquals("", DisplayText.sanitize("\u200b\u200b", 10))
    }

    @Test
    fun theCapsAreTheDesignOnes() {
        assertEquals(24, DisplayText.RANK_MAX)
        assertEquals(30, DisplayText.CHIP_MAX)
        assertEquals(120, DisplayText.TITLE_MAX)
        assertEquals(40, DisplayText.NAME_LIMIT)
        assertEquals(24, DisplayText.sanitize("x".repeat(100), DisplayText.RANK_MAX).length)
    }
}
