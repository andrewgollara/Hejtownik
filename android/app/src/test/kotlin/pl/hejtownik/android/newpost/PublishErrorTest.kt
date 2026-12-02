package pl.hejtownik.android.newpost

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PublishErrorTest {

    @Test
    fun anOrdinarySentenceIsShownAsItIs() {
        assertEquals("Treść wpisu jest za krótka.", PublishError.boundDetail("Treść wpisu jest za krótka."))
    }

    @Test
    fun linesAndRunsOfBlanksBecomeSingleSpaces() {
        assertEquals("pierwsza druga trzecia", PublishError.boundDetail("  pierwsza\n\ndruga\t\t  trzecia \r\n"))
    }

    @Test
    fun controlAndFormatCharactersNeverReachTheScreen() {
        val bell = Char(7)
        val escape = Char(27)
        val bidiOverride = Char(0x202E)
        val zeroWidthSpace = Char(0x200B)
        val cleaned = PublishError.boundDetail("a${bell}b${escape}[31mc${bidiOverride}d${zeroWidthSpace}e")
        assertEquals("ab[31mcde", cleaned)
        assertTrue(cleaned.none { it.isISOControl() })
    }

    @Test
    fun aLongExplanationIsCutWithAnEllipsisAtTheBound() {
        val cleaned = PublishError.boundDetail("x".repeat(5_000))
        assertEquals(PublishError.MAX_DETAIL_LENGTH + 1, cleaned.length)
        assertTrue(cleaned.endsWith("…"))
    }

    @Test
    fun theCutNeverSplitsAnEmoji() {
        val smile = String(Character.toChars(0x1F600))
        val cleaned = PublishError.boundDetail("a".repeat(PublishError.MAX_DETAIL_LENGTH - 1) + smile + "tail")
        assertFalse(cleaned.dropLast(1).last().isHighSurrogate(), "no half of a surrogate pair is left at the cut")
    }

    @Test
    fun aDetailThatIsNothingButBlanksIsEmpty() {
        assertEquals("", PublishError.boundDetail(" \n\t "))
    }
}
