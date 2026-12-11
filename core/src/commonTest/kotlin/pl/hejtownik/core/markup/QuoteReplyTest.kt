package pl.hejtownik.core.markup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuoteReplyTest {
    @Test
    fun everyLineGetsAQuoteMark() {
        assertEquals("> ala\n> ma kota", QuoteReply.block("ala\nma kota"))
    }

    @Test
    fun blankLinesInsideStayAsABareMarkAndEdgeBlanksGo() {
        assertEquals("> a\n>\n> b", QuoteReply.block("\n\n a \n\n\n\nb\n\n"))
    }

    @Test
    fun lineEndingsAreFoldedAndInvisibleCharactersDropped() {
        assertEquals("> a\n> b", QuoteReply.block("a\r\nb"))
        assertEquals("> ab", QuoteReply.block("a​b"))
    }

    @Test
    fun nothingToQuoteGivesNull() {
        assertNull(QuoteReply.block(""))
        assertNull(QuoteReply.block(" \n \t\n"))
    }

    @Test
    fun markdownThatWouldChangeTheStructureIsEscaped() {
        assertEquals("> a \\* b", QuoteReply.block("a * b"))
        assertEquals("> \\_x\\_", QuoteReply.block("_x_"))
        assertEquals("> \\~x\\~", QuoteReply.block("~x~"))
        assertEquals("> a \\|\\| b", QuoteReply.block("a || b"))
        assertEquals("> \\[x\\](y)", QuoteReply.block("[x](y)"))
        assertEquals("> \\`x\\`", QuoteReply.block("`x`"))
        assertEquals("> \\<b>", QuoteReply.block("<b>"))
        assertEquals("> a\\\\b", QuoteReply.block("a\\b"))
    }

    @Test
    fun blockStartsAreEscapedOnlyAtTheStartOfALine() {
        assertEquals("> \\# tytul", QuoteReply.block("# tytul"))
        assertEquals("> \\- a", QuoteReply.block("- a"))
        assertEquals("> \\+ a", QuoteReply.block("+ a"))
        assertEquals("> 1\\. a", QuoteReply.block("1. a"))
        assertEquals("> \\> a", QuoteReply.block("> a"))
        assertEquals("> \\---", QuoteReply.block("---"))
        assertEquals("> a - b # c 1. d", QuoteReply.block("a - b # c 1. d"))
    }

    @Test
    fun namesWithUnderscoresStayMentions() {
        assertEquals("> \\@jan_kowalski pisze", QuoteReply.block("@jan_kowalski pisze"))
        assertEquals("> a_b_c", QuoteReply.block("a_b_c"))
    }

    @Test
    fun aMentionIsWrittenOutSoTheQuoteDoesNotNotifyAnyone() {
        assertEquals("> \\@jan i \\@ola", QuoteReply.block("@jan i @ola"))
        assertEquals("> a \\@b", QuoteReply.block("a @b"))
    }

    @Test
    fun setextUnderlinesAndRulesAreWrittenOut() {
        assertEquals("> a\n> \\===", QuoteReply.block("a\n==="))
        assertEquals("> a\n> \\--", QuoteReply.block("a\n--"))
        assertEquals("> \\=", QuoteReply.block("="))
    }

    @Test
    fun aBareAddressIsLeftAsItWas() {
        assertEquals("> zobacz https://example.com/_next/a_b?a[]=1&x=*~user", QuoteReply.block("zobacz https://example.com/_next/a_b?a[]=1&x=*~user"))
        assertEquals("> www.example.com/~u/[x]", QuoteReply.block("www.example.com/~u/[x]"))
        assertEquals("> \\*a\\* https://e.com/*a* \\*b\\*", QuoteReply.block("*a* https://e.com/*a* *b*"))
    }

    @Test
    fun aLongQuoteIsCutAtAWordAndMarked() {
        val long = (1..400).joinToString(" ") { "slowo$it" }
        val block = assertNotNull(QuoteReply.block(long, maxChars = 100))
        assertTrue(block.length <= 100, "length ${block.length}")
        assertTrue(block.endsWith("…"))
        assertTrue(!block.dropLast(1).endsWith(" "))
        assertTrue(block.startsWith("> slowo1 slowo2"))
    }

    @Test
    fun aLongQuoteOfManyLinesStopsAtTheBudgetWithoutBreakingTheMarks() {
        val lines = (1..200).joinToString("\n") { "linia $it" }
        val block = assertNotNull(QuoteReply.block(lines, maxChars = 120))
        assertTrue(block.length <= 120)
        assertTrue(block.lines().all { it.startsWith("> ") || it == ">" })
        assertTrue(block.endsWith("…"))
    }

    @Test
    fun aTinyBudgetQuotesNothing() {
        assertNull(QuoteReply.block("ala ma kota", maxChars = 3))
    }

    @Test
    fun aSurrogatePairIsNeverCut() {
        val text = "😀".repeat(60)
        val block = assertNotNull(QuoteReply.block(text, maxChars = 41))
        assertTrue(block.withIndex().none { (i, c) -> c.isHighSurrogate() && (i + 1 >= block.length || !block[i + 1].isLowSurrogate()) }, "lone high surrogate")
        assertTrue(block.length <= 41)
    }

    @Test
    fun anEmptyDraftGetsTheMentionTheQuoteAndRoomToType() {
        val d = assertNotNull(QuoteReply.draftWith(existing = "", author = "ala", selected = "ala ma kota\nkot ma ale"))
        assertEquals("@ala\n\n> ala ma kota\n> kot ma ale\n\n", d.text)
        assertEquals(d.text.length, d.caret)
    }

    @Test
    fun noAuthorMeansNoMentionLine() {
        val d = assertNotNull(QuoteReply.draftWith("", null, "x"))
        assertEquals("> x\n\n", d.text)
    }

    @Test
    fun anAuthorNameThatIsNotAMentionGivesNoMentionLine() {
        val d = assertNotNull(QuoteReply.draftWith("", "ala ma", "x"))
        assertEquals("> x\n\n", d.text)
    }

    @Test
    fun anExistingDraftIsKeptAndTheQuoteComesAfterIt() {
        val d = assertNotNull(QuoteReply.draftWith("Zgadzam sie", "ala", "x"))
        assertEquals("Zgadzam sie\n\n@ala\n\n> x\n\n", d.text)
        assertEquals("a\n\n@ala\n\n> x\n\n", QuoteReply.draftWith("a\n", "ala", "x")!!.text)
        assertEquals("a\n\n@ala\n\n> x\n\n", QuoteReply.draftWith("a\n\n", "ala", "x")!!.text)
    }

    @Test
    fun theMentionLineCanBeLeftOutWhenTheSendAddsIt() {
        val d = assertNotNull(QuoteReply.draftWith("Zgadzam sie", "ala", "x", mention = false))
        assertEquals("Zgadzam sie\n\n> x\n\n", d.text)
    }

    @Test
    fun theWholeDraftStaysWithinTheLimitWithRoomForTheReply() {
        val limit = MarkupLimits.COMMENT
        val d = assertNotNull(QuoteReply.draftWith("", "ala", "x ".repeat(5_000)))
        assertTrue(d.text.length <= limit - QuoteReply.REPLY_ROOM, "length ${d.text.length}")
        val big = QuoteReply.draftWith("b".repeat(limit - 100), "ala", "x")
        assertNull(big, "no room left: the draft is not touched")
    }

    @Test
    fun aQuoteOfNothingChangesNothing() {
        assertNull(QuoteReply.draftWith("abc", "ala", "  "))
    }

    @Test
    fun theDraftReadsBackAsAQuoteForTheFormatter() {
        val d = assertNotNull(QuoteReply.draftWith("", "ala", "a\nb"))
        val state = MarkupFormat.stateAt(d.text, d.text.indexOf("> a") + 3, d.text.indexOf("> a") + 3)
        assertTrue(state.quote)
    }
}
