package pl.hejtownik.designsystem.markdown

import org.intellij.markdown.IElementType
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import kotlin.test.Test
import kotlin.test.assertTrue

class StoredStrikethroughTest {
    private fun types(node: ASTNode, into: MutableSet<IElementType> = LinkedHashSet()): Set<IElementType> {
        into += node.type
        node.children.forEach { types(it, into) }
        return into
    }

    private fun read(stored: String): Set<IElementType> =
        types(MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(prepareHejtoMarkdown(stored, "Spoiler")))

    @Test
    fun doubleTildeIsStruck() {
        assertTrue(GFMElementTypes.STRIKETHROUGH in read("a ~~b~~ c"))
    }

    @Test
    fun singleTildeIsStruck() {
        assertTrue(GFMElementTypes.STRIKETHROUGH in read("~20-22.11.2026 Norwegia K90 & Szwecja K140~"), "a single-tilde span is struck on the site")
    }

    @Test
    fun aLoneTildeIsNotStruck() {
        assertTrue(GFMElementTypes.STRIKETHROUGH !in read("okolo ~5 minut i potem 10"))
        assertTrue(GFMElementTypes.STRIKETHROUGH !in read("~ a ~ b"))
    }

    @Test
    fun aStrikeNeverSpansCodeOrAnAddress() {
        for (text in listOf("~5 min `a~b`", "~5 min", "https://x.com/~u", "\\~a~ b", "~zobacz https://x.com~ i", "a ~b `c` d~")) {
            assertTrue(GFMElementTypes.STRIKETHROUGH !in read(text), text)
        }
    }

    @Test
    fun theRewrittenTextIsNotStruckAgain() {
        val once = prepareHejtoMarkdown("~a b~", "Spoiler")
        assertTrue(once == "~~a b~~")
        assertTrue(prepareHejtoMarkdown(once, "Spoiler") == once)
    }

    @Test
    fun aQuotedMentionWrittenOutStaysPlainText() {
        val tree = read("> \\@jan_kowalski pisze")
        assertTrue(tree.none { it.toString().contains("INLINE_LINK") }, "no link is made from an escaped mention")
        assertTrue("[@jan_kowalski]" !in prepareHejtoMarkdown("\\@jan_kowalski", "Spoiler"))
    }
}
