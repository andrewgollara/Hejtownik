package pl.hejtownik.core.markup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNull

private fun enter(spec: String): String? {
    val caret = spec.indexOf('¦')
    val text = spec.replace("¦", "")
    val edit = MarkupFormat.continueList(text, caret) ?: return null
    return edit.text.substring(0, edit.start) + "¦" + edit.text.substring(edit.end)
}

class ListContinuationTest {
    @Test
    fun enterAfterABulletStartsTheNext() {
        assertEquals("- a\n- ¦", enter("- a\n¦"))
        assertEquals("* a\n* ¦", enter("* a\n¦"))
        assertEquals("+ a\n+ ¦", enter("+ a\n¦"))
    }

    @Test
    fun enterAfterANumberCountsOn() {
        assertEquals("1. a\n2. ¦", enter("1. a\n¦"))
        assertEquals("9. a\n10. ¦", enter("9. a\n¦"))
        assertEquals("3) a\n4) ¦", enter("3) a\n¦"))
    }

    @Test
    fun indentIsKept() {
        assertEquals("  - a\n  - ¦", enter("  - a\n¦"))
    }

    @Test
    fun insideAQuoteTheQuoteMarkIsKept() {
        assertEquals("> - a\n> - ¦", enter("> - a\n¦"))
        assertEquals("> 1. a\n> 2. ¦", enter("> 1. a\n¦"))
    }

    @Test
    fun enterOnAnEmptyItemLeavesTheList() {
        assertEquals("- a\n¦", enter("- a\n- \n¦"))
        assertEquals("1. a\n¦", enter("1. a\n2. \n¦"))
        assertEquals("¦", enter("- \n¦"))
        assertEquals("> ¦", enter("> - \n¦"))
    }

    @Test
    fun enterInTheMiddleOfAnItemSplitsIt() {
        assertEquals("- ab\n- ¦cd", enter("- ab\n¦cd"))
    }

    @Test
    fun enterInFrontOfAnItemsTextLeavesAnEmptyLineNotAnEmptyItem() {
        assertEquals("\n- ¦text", enter("- \n¦text"))
        assertEquals("a\n> \n> - ¦text", enter("a\n> - \n¦text"))
    }

    @Test
    fun enterOnAnEmptyNestedItemStepsOutOneLevel() {
        assertEquals("- a\n- ¦", enter("- a\n  - \n¦"))
        assertEquals("- a\n    - ¦", enter("- a\n      - \n¦"))
        assertEquals("- a\n  1. ¦", enter("- a\n    1. \n¦"))
        assertEquals("- a\n- ¦", enter("- a\n\t- \n¦"))
        assertEquals("> - a\n> - ¦", enter("> - a\n>   - \n¦"))
    }

    @Test
    fun aCaretAtTheStartOrAVeryLongLineDoesNothing() {
        assertNull(MarkupFormat.continueList("\n- a", 0))
        val long = "- " + "a".repeat(10_050)
        assertNull(MarkupFormat.continueList(long + "\n", long.length + 1))
    }

    @Test
    fun textBelowIsKept() {
        assertEquals("- a\n- ¦\nkoniec", enter("- a\n¦\nkoniec"))
    }

    @Test
    fun aPlainLineIsLeftAlone() {
        assertNull(enter("a\n¦"))
        assertNull(enter("-a\n¦"))
        assertNull(enter("\n¦"))
    }

    @Test
    fun insideACodeFenceNothingHappens() {
        assertNull(enter("```\n- a\n¦"))
        assertEquals("```\n- a\n```\n- b\n- ¦", enter("```\n- a\n```\n- b\n¦"))
    }

    @Test
    fun aCaretNotAfterANewlineDoesNothing() {
        assertNull(MarkupFormat.continueList("- a", 3))
        assertNull(MarkupFormat.continueList("- a\n", 0))
        assertNull(MarkupFormat.continueList("", 0))
        assertNull(MarkupFormat.continueList("- a\n", 99))
    }

    @Test
    fun theResultIsAlwaysWithinTheText() {
        for (spec in listOf("- a\n¦", "1. \n¦", "> > - x\n¦", "😀 - a\n¦", "- 😀\n¦")) {
            val caret = spec.indexOf('¦')
            val text = spec.replace("¦", "")
            val edit = MarkupFormat.continueList(text, caret) ?: continue
            assertTrue(edit.start in 0..edit.text.length && edit.end in 0..edit.text.length)
        }
    }
}

class LinkOnPasteTest {
    private fun paste(spec: String, pasted: String): String? {
        val a = spec.indexOf('‹')
        val b = spec.indexOf('›')
        val text = if (a >= 0) spec.replace("‹", "").replace("›", "") else spec.replace("¦", "")
        val (s, e) = if (a >= 0) a to b - 1 else spec.indexOf('¦') to spec.indexOf('¦')
        val edit = MarkupFormat.linkOnPaste(text, s, e, pasted) ?: return null
        return edit.text.substring(0, edit.start) + "¦" + edit.text.substring(edit.end)
    }

    @Test
    fun aUrlOverASelectionMakesALink() {
        assertEquals("zobacz [ten wpis](https://example.com/a)¦ teraz", paste("zobacz ‹ten wpis› teraz", "https://example.com/a"))
    }

    @Test
    fun wwwGetsHttps() {
        assertEquals("[a](https://www.example.com)¦", paste("‹a›", "www.example.com"))
    }

    @Test
    fun theLabelIsEscaped() {
        assertEquals("[a \\[b\\]](https://example.com/)¦", paste("‹a [b]›", "https://example.com/"))
    }

    @Test
    fun surroundingSpacesOfThePastedTextAreIgnored() {
        assertEquals("[a](https://example.com/)¦", paste("‹a›", "  https://example.com/\n"))
    }

    @Test
    fun aUrlOnAnEmptySelectionStaysPlain() {
        assertNull(paste("a ¦b", "https://example.com/"))
    }

    @Test
    fun otherTextOverASelectionStaysAPlainReplacement() {
        assertNull(paste("‹a›", "to nie link"))
        assertNull(paste("‹a›", "https://example.com/ i dalej"))
        assertNull(paste("‹a›", "javascript:alert(1)"))
        assertNull(paste("‹a›", "ftp://example.com/"))
        assertNull(paste("‹a›", "https://"))
    }

    @Test
    fun aSelectionOverSeveralLinesOrBlankIsLeftAlone() {
        assertNull(paste("‹a\nb›", "https://example.com/"))
        assertNull(paste("a‹ ›b", "https://example.com/"))
    }

    @Test
    fun aSelectionThatIsAUrlItselfIsReplacedPlainly() {
        assertNull(paste("‹https://old.example/›", "https://example.com/"))
    }

    @Test
    fun aSelectionTouchingALinkIsLeftAlone() {
        assertNull(paste("‹a [b](https://x.example/) c›", "https://y.example/"))
        assertNull(paste("a ‹[b](https://x.example/›) c", "https://y.example/"))
        assertNull(paste("[b](https://x.example/‹) c›", "https://y.example/"))
    }

    @Test
    fun aSelectionInInlineCodeOrWithBackticksIsLeftAlone() {
        assertNull(paste("`a ‹b› c`", "https://y.example/"))
        assertNull(paste("a ‹`b`› c", "https://y.example/"))
    }

    @Test
    fun anExclamationMarkRightBeforeTheSelectionStopsAnImageEmbed() {
        assertNull(paste("!‹a›", "https://y.example/x.png"))
        assertEquals("! [a](https://y.example/x.png)¦", paste("! ‹a›", "https://y.example/x.png"))
    }

    @Test
    fun aSelectionInsideALinkOrACodeFenceIsLeftAlone() {
        assertNull(paste("[‹a›](https://example.com/)", "https://x.example/"))
        assertNull(paste("```\n‹a›\n```", "https://x.example/"))
    }

    @Test
    fun aVeryLongSelectionIsLeftAlone() {
        assertNull(paste("‹" + "a".repeat(400) + "›", "https://example.com/"))
    }
}
