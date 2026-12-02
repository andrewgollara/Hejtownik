package pl.hejtownik.designsystem.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MarkdownBlocksTest {

    @Test
    fun blankInputHasNoBlocks() {
        assertEquals(emptyList(), splitMarkdownBlocks(""))
        assertEquals(emptyList(), splitMarkdownBlocks("  \n\n \t\n"))
    }

    @Test
    fun aShortTextIsOneBlock() {
        assertEquals(listOf("Pierwszy akapit.\n\nDrugi akapit."), splitMarkdownBlocks("Pierwszy akapit.\n\nDrugi akapit."))
    }

    @Test
    fun paragraphsAreGroupedUpToTheLimitAndNothingIsLost() {
        val paragraphs = (1..40).map { "Akapit numer $it, " + "słowo ".repeat(20).trim() + "." }
        val text = paragraphs.joinToString("\n\n")
        val blocks = splitMarkdownBlocks(text, maxChars = 500)
        assertTrue(blocks.size > 5, "40 paragraphs of ~140 characters do not fit in a few blocks of 500")
        assertTrue(blocks.all { it.length <= 500 }, "no block exceeds the limit when no single paragraph does")
        assertEquals(text, blocks.joinToString("\n\n"))
    }

    @Test
    fun aParagraphIsNeverCutBetweenBlocksWhenItFitsOnItsOwn() {
        val long = "x".repeat(300)
        val blocks = splitMarkdownBlocks("$long\n\n$long\n\n$long", maxChars = 500)
        assertEquals(listOf("$long", "$long", "$long"), blocks)
    }

    @Test
    fun aCodeFenceKeepsItsBlankLinesAndStaysInOneBlock() {
        val fence = "```kotlin\nval a = 1\n\n\nval b = 2\n```"
        val text = "przed\n\n$fence\n\npo"
        val blocks = splitMarkdownBlocks(text, maxChars = 10)
        assertTrue(fence in blocks, "the fenced code is one block, blank lines inside included: $blocks")
        assertEquals("przed", blocks.first())
        assertEquals("po", blocks.last())
    }

    @Test
    fun aTildeFenceIsAFenceToo() {
        val fence = "~~~\nline\n\nline\n~~~"
        assertTrue(fence in splitMarkdownBlocks("a\n\n$fence\n\nb", maxChars = 5))
    }

    @Test
    fun threeBackticksAroundCodeOnOneLineAreInlineCodeNotAFence() {
        assertEquals(listOf("```a``` inline", "next", "last"), splitMarkdownBlocks("```a``` inline\n\nnext\n\nlast", maxChars = 5))
    }

    @Test
    fun aLongFencedBlockIsNeverCut() {
        val fence = "```\n" + "line\n".repeat(5_000) + "```"
        assertEquals(listOf(fence), splitMarkdownBlocks(fence, maxChars = 100, maxParagraphChars = 100))
    }

    @Test
    fun windowsLineEndingsAreNormalised() {
        assertEquals(listOf("a\n\nb"), splitMarkdownBlocks("a\r\n\r\nb"))
    }

    @Test
    fun anOverlongParagraphIsCutAtASpaceAndNothingIsLost() {
        val words = (1..2_000).joinToString(" ") { "w$it" }
        val blocks = splitMarkdownBlocks(words, maxChars = 500, maxParagraphChars = 1_000)
        assertTrue(blocks.size >= words.length / 1_000)
        assertTrue(blocks.all { it.length <= 1_000 })
        assertEquals(words, blocks.joinToString(" "))
    }

    @Test
    fun anOverlongParagraphWithoutAnySpaceIsCutHard() {
        val blocks = splitMarkdownBlocks("a".repeat(2_500), maxChars = 500, maxParagraphChars = 1_000)
        assertEquals(listOf(1_000, 1_000, 500), blocks.map { it.length })
    }

    @Test
    fun anEmptyParagraphInsideABlockIsKeptAsAFullBlankRun() {

        assertEquals(listOf("a\n\n\n\nb\n\nc"), splitMarkdownBlocks("a\n\n\n\n\n\nb\n\nc"))
    }

    @Test
    fun aBlockThatStartsAfterAnEmptyParagraphStartsWithOne() {
        val long = "x".repeat(300)
        val blocks = splitMarkdownBlocks("$long\n\n\n\n$long\n\n$long", maxChars = 500)
        assertEquals(listOf(long, " \n\n$long", long), blocks)
    }

    @Test
    fun theIndentedBlankLineAfterAListItemIsNotAnEmptyParagraph() {
        assertEquals(listOf("*   a\n\n*   b\n\nc"), splitMarkdownBlocks("*   a\n    \n*   b\n    \n\nc"))
    }

    @Test
    fun aHugeArticleIsSplitQuickly() {
        val article = (1..20_000).joinToString("\n\n") { "Akapit $it. " + "Lorem ipsum dolor sit amet. ".repeat(5) }
        val blocks = splitMarkdownBlocks(article)
        assertTrue(blocks.size in 100..20_000)
        assertEquals(article, blocks.joinToString("\n\n"))
    }
}
