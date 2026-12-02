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
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import pl.hejtownik.designsystem.text.cleanExcerpt
import pl.hejtownik.designsystem.text.stripInvisibleChars
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HejtoMarkdownSyntaxTest {

    private val settings = DefaultAnnotatorSettings(
        TextLinkStyles(SpanStyle()),
        SpanStyle(),
        markdownAnnotator(),
        ReferenceLinkHandlerImpl(),
        null,
    )

    private fun render(markdown: String): AnnotatedString =
        markdown.buildMarkdownAnnotatedString(TextStyle.Default, settings, GFMFlavourDescriptor())

    private fun links(rendered: AnnotatedString): List<Pair<String, String>> =
        rendered.getLinkAnnotations(0, rendered.length).map { range ->
            val url = assertNotNull(range.item as? LinkAnnotation.Url, "expected a LinkAnnotation.Url").url
            rendered.text.substring(range.start, range.end) to url
        }

    @Test
    fun mentionReachesTheUriHandlerAsTheRelativePath() {
        val rendered = render("Cześć [@kasia](/uzytkownik/kasia)!")
        assertEquals("Cześć @kasia!", rendered.text)
        val (label, url) = links(rendered).single()
        assertEquals("@kasia", label)
        assertEquals("/uzytkownik/kasia", url)
        assertEquals(HejtoLink.Mention("kasia"), classifyHejtoLink(url))
    }

    @Test
    fun hashtagWithAnEscapedHashShowsAPlainHashAndClassifiesAsATag() {
        val markdown = "[\\#kotlin](https://www.hejto.pl/tag/kotlin)"
        assertTrue("\\#kotlin" in markdown, "the source really contains the backslash escape")
        val rendered = render(markdown)
        assertEquals("#kotlin", rendered.text)
        val (label, url) = links(rendered).single()
        assertEquals("#kotlin", label)
        assertEquals(HejtoLink.Tag("kotlin"), classifyHejtoLink(url))
    }

    @Test
    fun escapedParenthesesLoseTheirBackslash() {
        assertEquals("zobacz (prawie) wszystko", render("zobacz \\(prawie\\) wszystko").text)
    }

    @Test
    fun emojiShortcodesStayVerbatimBecauseNothingMapsThemToEmoji() {
        assertEquals("no nie :confounded: wcale", render("no nie :confounded: wcale").text)
    }

    @Test
    fun htmlEntitiesAreNotDecodedByTheRendererSoTheCardMustDoIt() {
        assertEquals("Tom &amp; Jerry", render("Tom &amp; Jerry").text)
        assertEquals("Tom & Jerry", render(cleanExcerpt("Tom &amp; Jerry")).text)
    }

    @Test
    fun aDecodedEntityIsNotDecodedAgainByTheRenderer() {

        assertEquals("&lt;", render(cleanExcerpt("&amp;lt;")).text)
    }

    private fun ASTNode.contains(type: IElementType): Boolean = this.type == type || children.any { it.contains(type) }

    @Suppress("DEPRECATION")
    private fun hasHeading(markdown: String): Boolean =
        MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(markdown).contains(MarkdownElementTypes.ATX_1)

    @Test
    fun aLeadingByteOrderMarkBreaksAHeadingUntilItIsStripped() {
        val withBom = "﻿# Tytuł"
        assertFalse(hasHeading(withBom), "a BOM before '#' hides the heading")
        assertTrue(hasHeading(stripInvisibleChars(withBom)))
    }
}
