package pl.hejtownik.designsystem.markdown

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.IElementType
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditorOutputParityTest {

    private fun types(node: ASTNode, into: MutableSet<IElementType> = LinkedHashSet()): Set<IElementType> {
        into += node.type
        node.children.forEach { types(it, into) }
        return into
    }

    private fun typesOf(written: String): Set<IElementType> {
        val prepared = prepareHejtoMarkdown(written, "Spoiler")
        val flavour = GFMFlavourDescriptor()
        return types(MarkdownParser(flavour).buildMarkdownTreeFromString(prepared))
    }

    private fun assertRead(written: String, vararg expected: IElementType) {
        val found = typesOf(written)
        for (type in expected) assertTrue(type in found, "'$written' should read as $type, read as $found")
    }

    @Test
    fun inlineMarksAreReadAsTheyWereMeant() {
        assertRead("**ala**", MarkdownElementTypes.STRONG)
        assertRead("*ala*", MarkdownElementTypes.EMPH)
        assertRead("***ala***", MarkdownElementTypes.STRONG, MarkdownElementTypes.EMPH)
        assertRead("~~ala~~", GFMElementTypes.STRIKETHROUGH)
        assertRead("`ala`", MarkdownElementTypes.CODE_SPAN)
        assertRead("``a`b``", MarkdownElementTypes.CODE_SPAN)
        assertRead("**@ala** i ||#kot||", MarkdownElementTypes.STRONG, MarkdownElementTypes.INLINE_LINK)
    }

    @Test
    fun blocksAreReadAsTheyWereMeant() {
        assertRead("> ala", MarkdownElementTypes.BLOCK_QUOTE)
        assertRead("> a\n>\n> b", MarkdownElementTypes.BLOCK_QUOTE)
        assertRead("- a\n- b", MarkdownElementTypes.UNORDERED_LIST)
        assertRead("1. a\n2. b", MarkdownElementTypes.ORDERED_LIST)
        assertRead("```\nala\n```", MarkdownElementTypes.CODE_FENCE)
        assertRead("````\na ``` b\n````", MarkdownElementTypes.CODE_FENCE)
        assertRead("> - a\n> - b", MarkdownElementTypes.BLOCK_QUOTE, MarkdownElementTypes.UNORDERED_LIST)
    }

    @Test
    fun aLinkIsReadAsALinkWithItsTarget() {
        assertRead("[ala](https://example.com/a%20b)", MarkdownElementTypes.INLINE_LINK)
        assertRead("[a \\[b\\] c](https://example.com/)", MarkdownElementTypes.INLINE_LINK)
    }

    @Test
    fun aSpoilerIsHiddenForTheReaderAndReadAsTextWhenRevealed() {
        assertTrue("(" + SPOILER_REVEAL_URI + ")" in prepareHejtoMarkdown("||ala||", "Spoiler"))
        assertEquals("ala", prepareHejtoMarkdown("||ala||", null))
        assertEquals("a **b** c", prepareHejtoMarkdown("a ||**b**|| c", null))

        assertEquals(2, SPOILER_REVEAL_URI.let { prepareHejtoMarkdown("||a||\n||b||", "S").split("(" + it + ")").size - 1 })
    }

    @Test
    fun aSpoilerOfFiveHundredCharactersIsReadButSixHundredIsNot() {
        val ok = "a".repeat(500)
        assertTrue(SPOILER_REVEAL_URI in prepareHejtoMarkdown("||$ok||", "S"))
        val tooLong = "a".repeat(501)
        assertEquals("||$tooLong||", prepareHejtoMarkdown("||$tooLong||", "S"))
    }
}
