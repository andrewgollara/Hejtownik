package pl.hejtownik.android.feed

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TagInputTest {

    @Test
    fun aPlainTagPassesThroughAsTyped() {
        assertEquals("kotlin", normalizeTag("kotlin"))
        assertEquals("Kotlin", normalizeTag("Kotlin"), "case is not guessed at")
        assertEquals("tag_2026", normalizeTag("tag_2026"))
        assertEquals("zażółć", normalizeTag("zażółć"))
        assertEquals("7ciekawostekprzyrodniczych", normalizeTag("7ciekawostekprzyrodniczych"))
    }

    @Test
    fun blanksAndEveryLeadingHashAreStripped() {
        assertEquals("kotlin", normalizeTag(" #kotlin "))
        assertEquals("kotlin", normalizeTag("###kotlin"))
        assertEquals("kotlin", normalizeTag("# #kotlin"))
        assertEquals("kotlin", normalizeTag("\t#\n#kotlin\t"))
    }

    @Test
    fun nothingLeftMeansNoTag() {
        for (raw in listOf("", "   ", "#", "###", "# # #")) {
            assertNull(normalizeTag(raw), raw)
        }
    }

    @Test
    fun spacesAndPunctuationInsideAreRefusedNotRepaired() {
        for (raw in listOf("ko tlin", "kot-lin", "kot.lin", "kot,lin", "kot!", "a#b", "kot/lin", "kot%20", "kot?x=1", "<b>", "kot\nlin", "kot'")) {
            assertNull(normalizeTag(raw), raw)
        }
    }

    @Test
    fun invisibleCharactersAreRefused() {
        assertNull(normalizeTag("kot${Char(0x200B)}lin"))
        assertNull(normalizeTag("${Char(0xFEFF)}kotlin"))
    }

    @Test
    fun anAbsurdlyLongTagIsRefused() {
        assertEquals("a".repeat(64), normalizeTag("a".repeat(64)))
        assertNull(normalizeTag("a".repeat(65)))
    }

    @Test
    fun theSearchTextLosesEveryLeadingHashButKeepsTheRest() {
        assertEquals("kot li", stripLeadingHashes("  ## #kot li "))
        assertEquals("", stripLeadingHashes(" # "))
    }
}
