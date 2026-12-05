package pl.hejtownik.designsystem.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.annotator.DefaultAnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.markdownAnnotator
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import kotlin.test.Test
import kotlin.test.assertEquals

class HejtoMarkdownGoldenTest {

    private val spoilerLabel = "Spoiler (dotknij, aby odsłonić)"

    private val settings = DefaultAnnotatorSettings(
        TextLinkStyles(SpanStyle()),
        SpanStyle(),
        markdownAnnotator(),
        ReferenceLinkHandlerImpl(),
        null,
    )

    private fun resource(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/golden/$name")) { "missing golden fixture $name" }
            .readBytes().toString(Charsets.UTF_8).replace("\r\n", "\n")

    private fun linkKind(url: String): String = when {
        url == SPOILER_REVEAL_URI -> "spoiler"
        url == SPOILER_HIDE_URI -> "hide"
        else -> when (val link = classifyHejtoLink(url)) {
            is HejtoLink.Tag -> "tag:${link.tag}"
            is HejtoLink.Mention -> "user:${link.username}"
            is HejtoLink.Post -> "post:${link.slug}"
            is HejtoLink.External -> "url:${link.url}"
        }
    }

    private fun paragraphText(markdown: String): String {
        val rendered: AnnotatedString = markdown.buildMarkdownAnnotatedString(TextStyle.Default, settings, GFMFlavourDescriptor())
        val sb = StringBuilder()
        var at = 0
        for (range in rendered.getLinkAnnotations(0, rendered.length).sortedBy { it.start }) {
            sb.append(rendered.text, at, range.start)
            val url = (range.item as LinkAnnotation.Url).url
            sb.append('⟦').append(rendered.text, range.start, range.end).append('→').append(linkKind(url)).append('⟧')
            at = range.end
        }
        sb.append(rendered.text, at, rendered.length)
        val text = sb.toString().replace("\n", "⏎").trim()
        return text.ifEmpty { "<blank>" }
    }

    private fun outline(node: ASTNode, source: String, indent: String, out: MutableList<String>) {
        for (child in node.children) {
            when (child.type) {
                MarkdownElementTypes.PARAGRAPH ->
                    out += "${indent}P|" + paragraphText(source.substring(child.startOffset, child.endOffset))
                MarkdownElementTypes.UNORDERED_LIST, MarkdownElementTypes.ORDERED_LIST -> {
                    out += indent + if (child.type == MarkdownElementTypes.UNORDERED_LIST) "UL" else "OL"
                    for (item in child.children.filter { it.type == MarkdownElementTypes.LIST_ITEM }) {
                        val texts = item.children.filter { it.type == MarkdownElementTypes.PARAGRAPH }
                            .joinToString(" ") { paragraphText(source.substring(it.startOffset, it.endOffset)) }
                        out += "$indent  LI|$texts"
                    }
                }
                MarkdownElementTypes.BLOCK_QUOTE -> {
                    out += "${indent}BQ"
                    outline(child, source, "$indent  ", out)
                }
                MarkdownTokenTypes.HORIZONTAL_RULE -> out += "${indent}HR"
                else -> Unit
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun outlineOf(markdown: String, spoilerLabel: String?): String {
        val prepared = prepareHejtoMarkdown(markdown, spoilerLabel)
        val tree = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(prepared)
        val out = ArrayList<String>()
        outline(tree, prepared, "", out)
        return out.joinToString("\n") + "\n"
    }

    private fun assertGolden(name: String, spoilerLabel: String? = this.spoilerLabel) {
        assertEquals(resource("$name.blocks"), outlineOf(resource("$name.md"), spoilerLabel), "golden $name")
    }

    @Test fun poemKeepsEveryVerseAParagraphAndTheEmptyLines() = assertGolden("poem")

    @Test fun looseBulletListThenAnEmptyLineThenTags() = assertGolden("list")

    @Test fun numberedListWithEmojiAndMentionThenAParagraphWithoutAGap() = assertGolden("numbered-list")

    @Test fun blockQuoteAndRunsOfBlankLines() = assertGolden("quote")

    @Test fun singleLineBreaksAreSpacesAndEscapesAreGone() = assertGolden("soft-breaks")

    @Test fun ruleAndPlainMentionsAndTagsAreLinks() = assertGolden("rule-and-plain-mentions")

    @Test fun commentWithMentionQuoteBackslashBreakAndAHiddenSpoiler() = assertGolden("comment-quote-spoiler")

    @Test fun postWithAWholeLineSpoilerHidesItBehindTheRevealLink() = assertGolden("post-block-spoiler")

    @Test fun commentEmojiEscapesAndUnderscoresInNames() = assertGolden("comment-emoji")

    @Test
    fun aRevealedSpoilerIsJustItsText() {
        assertEquals(
            "P|⟦@Czokowoko→user:Czokowoko⟧\nBQ\n  P|Opowiedzcie jak oświadczyliście się swojej babe\nP|picrel niżej⏎niemniej historia Twoja zacne, zazdro :)\n",
            outlineOf(resource("comment-quote-spoiler.md"), null),
        )
    }

    @Test
    fun aRevealedWholeLineSpoilerShowsItsTextAndAHideLink() {
        val prepared = prepareHejtoMarkdown(resource("post-block-spoiler.md"), null, "ukryj")
        val tree = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(prepared)
        val out = ArrayList<String>()
        outline(tree, prepared, "", out)
        assertEquals(
            "P|Jakaś firma zamówiła życzenia. Yup, serio jakaś firma zamówiła życzenia dla pracowników u Chajzera XD ⟦ukryj→hide⟧ ⟦#pracbaza→tag:pracbaza⟧ ⟦#praca→tag:praca⟧",
            out.joinToString("\n"),
        )
    }
}
