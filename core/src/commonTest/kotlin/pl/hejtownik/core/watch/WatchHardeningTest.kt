package pl.hejtownik.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WatchHardeningTest {

    private val banan = entry("banan", id = "banan")

    private fun matched(text: String, vararg entries: WatchEntry = arrayOf(banan)) = scan(entries.toList(), comment(text)).hits.firstOrNull()?.matched

    private class Counted(val scan: WatchScan, val ops: Long)

    private fun counted(entries: List<WatchEntry>, content: WatchContent): Counted {
        val ops = Ops()
        val scan = WatchMatcher.compile(entries).scanCounted(content, NOW, ops)
        return Counted(scan, ops.n)
    }

    private fun assertWithin(factor: Int, scanned: Int, result: Counted, what: String) {
        assertTrue(result.ops <= factor.toLong() * scanned, "$what: ${result.ops} steps for $scanned characters (limit ${factor.toLong() * scanned})")
    }



    @Test
    fun everyDefaultIgnorableCodePointIsDroppedInsideAWord() {
        val ranges = listOf(
            0xAD..0xAD, 0x061C..0x061C, 0x115F..0x1160, 0x17B4..0x17B5, 0x180B..0x180F, 0x200B..0x200F, 0x202A..0x202E, 0x2060..0x206F,
            0x3164..0x3164, 0xFE00..0xFE0F, 0xFEFF..0xFEFF, 0xFFA0..0xFFA0, 0xFFF0..0xFFF8, 0x1BCA0..0x1BCA3, 0x1D173..0x1D17A, 0xE0000..0xE0FFF,
        )
        val matcher = WatchMatcher.compile(listOf(banan))
        val failures = ArrayList<String>()
        for (range in ranges) {
            for (cp in range) {
                val c = if (cp > 0xFFFF) astral(cp) else cp.toChar().toString()
                if (matcher.scan(comment("ba" + c + "nan"), NOW).hits.size != 1) failures += "U+${cp.toString(16)}"
                if (matcher.scan(comment(c + "banan" + c), NOW).hits.size != 1) failures += "edge U+${cp.toString(16)}"
            }
        }
        assertEquals(emptyList(), failures)
        val tagRun = "b" + (0xE0061..0xE007A).joinToString("") { astral(it) } + "anan"
        assertEquals(tagRun, matched(tagRun))
    }

    @Test
    fun theLongSIsAnS() {
        assertEquals("\u017Famochod", matched("\u017Famochod", entry("samochod")))
        assertEquals("samochod", matched("samochod", entry("\u017Famochod")))
    }

    @Test
    fun bidirectionalControlsNeverReachTheSnippetOrTheMatchedText() {
        val bidi = "\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069\u200E\u200F\u061C"
        val text = "ab ${bidi}banan$bidi cd ba\u202Enan"
        val result = scan(listOf(banan), comment(text))
        val snippet = result.snippet!!
        assertEquals(text.length, snippet.text.length)
        assertTrue(snippet.text.none { it in bidi })
        assertTrue(result.hits.single().matched.none { it in bidi })
        assertEquals("banan", snippet.text.substring(snippet.highlights[0].first, snippet.highlights[0].last + 1))
    }

    @Test
    fun spacedLettersAreJoinedAcrossNewlinesTabsAndCarriageReturns() {
        assertEquals("b\na\nn\na\nn", matched("b\na\nn\na\nn"))
        assertEquals("b\ta\tn\ta\tn", matched("b\ta\tn\ta\tn"))
        assertEquals("b\r\na\r\nn\r\na\r\nn", matched("b\r\na\r\nn\r\na\r\nn"))
        assertEquals("b \t a\n n a\tn", matched("b \t a\n n a\tn"))
        assertEquals(null, matched("b\n\n\n\na\nn\na\nn"))
    }



    @Test
    fun aZeroWidthFloodIsLinear() {
        val text = "ba" + "\u200B".repeat(3990) + "nan"
        val r = counted(listOf(banan, entry("kotek", obfuscation = Obfuscation.Strict)), comment(text))
        assertEquals(1, r.scan.hits.size)
        assertWithin(20, WatchLimits.MAX_SCANNED_CHARS, r, "zero-width flood")
    }

    @Test
    fun aLongTokenAgainstOverlappingContainsEntriesIsLinearAndDeduplicated() {
        val entries = (5..64).map { n -> entry("a".repeat(n), MatchMode.Contains, id = "c$n", exceptions = if (n == 5) List(20) { "b".repeat(64) } else emptyList()) }
        val r = counted(entries, comment("a".repeat(4000)))
        assertEquals(60, r.scan.hits.size)
        assertTrue(r.scan.hits.all { it.matched.length <= WatchLimits.MAX_MATCHED_CHARS })
        assertWithin(70, WatchLimits.MAX_SCANNED_CHARS, r, "overlapping contains")
    }

    @Test
    fun aFloodOfLinksIsLinear() {
        val domains = (1..WatchLimits.MAX_ENTRIES).map { entry("d$it.pl", kind = EntryKind.Domain, id = "d$it") }
        val glued = "http://d5.pl".repeat(333)
        val r = counted(domains, comment(glued))
        assertEquals(listOf("d5"), r.scan.hits.map { it.entryId })
        assertWithin(40, WatchLimits.MAX_SCANNED_CHARS, r, "glued links")
        val spaced = counted(domains, comment("http://d7.pl ".repeat(300)))
        assertEquals(listOf("d7"), spaced.scan.hits.map { it.entryId })
        assertWithin(40, WatchLimits.MAX_SCANNED_CHARS, spaced, "spaced links")
        val users = counted(domains, comment("http://a@".repeat(450) + "d9.pl"))
        assertWithin(40, WatchLimits.MAX_SCANNED_CHARS, users, "user info flood")
    }

    @Test
    fun aFloodOfQuoteMarksIsLinear() {
        for (text in listOf(">".repeat(4000), "> ".repeat(2000), ">\n".repeat(2000), ">>>>\n> > >\n".repeat(300))) {
            val r = counted(listOf(banan), comment(text))
            assertTrue(r.scan.hits.isEmpty())
            assertWithin(20, WatchLimits.MAX_SCANNED_CHARS, r, "quote flood")
        }
        val last = counted(listOf(banan), comment(">".repeat(3990) + "\nbanan"))
        assertEquals(1, last.scan.hits.size)
        assertWithin(20, WatchLimits.MAX_SCANNED_CHARS, last, "quote then word")
    }

    @Test
    fun aFloodOfSpacedLettersMentionsAndMasksIsLinear() {
        val strict = listOf(entry("banan", obfuscation = Obfuscation.Strict), entry("zly pies", kind = EntryKind.Phrase, obfuscation = Obfuscation.Strict))
        for (text in listOf("a ".repeat(2000), "a.".repeat(2000), "@a ".repeat(1300), "a*".repeat(2000), "*a".repeat(2000), "b4 ".repeat(1300))) {
            assertWithin(60, WatchLimits.MAX_SCANNED_CHARS, counted(strict, comment(text)), text.take(6))
        }
    }

    @Test
    fun manyHitsOfOneEntryAreCappedAndStillReported() {
        val text = "banan ".repeat(600)
        val r = scan(listOf(banan), comment(text))
        assertEquals(1, r.hits.size)
        assertTrue(r.snippet!!.highlights.size <= WatchLimits.MAX_RANGES_PER_ENTRY)
    }

    @Test
    fun anExceptionLongerThanTheHitDoesNotCostAFullScan() {
        val ex = List(20) { "x".repeat(64) }
        val entries = listOf(entry("banan", MatchMode.Contains, exceptions = ex))
        val r = counted(entries, comment("banan ".repeat(600)))
        assertWithin(70, WatchLimits.MAX_SCANNED_CHARS, r, "exception loop")
    }

    @Test
    fun scanOfAnEmptyListDoesNothing() {
        assertFalse(WatchMatcher.EMPTY.scan(comment("banan"), NOW).hits.isNotEmpty())
    }

    @Test
    fun aVeryLongUserInfoWithACommaStillResolvesTheRealHost() {
        val spam = entry("spam.pl", kind = EntryKind.Domain, id = "spam")
        val long = "https://" + "u".repeat(300) + "," + "v".repeat(400) + "@spam.pl"
        assertEquals(listOf("spam"), scan(listOf(spam), comment(long)).hits.map { it.entryId })
        val longer = "https://" + "u".repeat(1500) + ",x" + "v".repeat(1500) + "@spam.pl/path"
        assertEquals(listOf("spam"), scan(listOf(spam), comment(longer)).hits.map { it.entryId })
        val fine = "https://" + "u".repeat(700) + ",v@fine.pl"
        assertEquals(emptyList(), scan(listOf(spam), comment(fine)).hits.map { it.entryId })
    }

    @Test
    fun glueAndUserInfoFloodsStayLinear() {
        val spam = entry("spam.pl", kind = EntryKind.Domain, id = "spam")
        for (text in listOf(
            "http://".repeat(570),
            ("http://" + "u".repeat(20) + ",").repeat(160),
            ("http://" + "u".repeat(20) + ",v@").repeat(130),
            "http://u,".repeat(440) + "@spam.pl",
            "www.u,".repeat(660) + "@spam.pl",
        )) {
            assertWithin(40, WatchLimits.MAX_SCANNED_CHARS, counted(listOf(spam), comment(text)), text.take(12))
        }
    }
}
