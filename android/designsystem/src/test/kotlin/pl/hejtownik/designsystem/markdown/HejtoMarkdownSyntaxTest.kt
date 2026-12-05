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

    @Test
    fun mentionsWithUnderscoresKeepTheWholeNameAsLabelAndTarget() {
        val names = listOf("Rybka_z_mordom_jenota", "_lead", "trail_", "dbl__under", "Ab_1_2", "x_y-z.w_q", "A_a")
        for (name in names) {
            val server = "[@" + name.replace("_", "\\_").replace("-", "\\-").replace(".", "\\.") + "](/uzytkownik/$name) hej"
            val (label, url) = links(render(prepareHejtoMarkdown(server, "spoiler"))).single()
            assertEquals("@$name", label, "label for $name")
            assertEquals("/uzytkownik/$name", url, "target for $name")
            val typed = links(render(prepareHejtoMarkdown("@$name hej", "spoiler"))).single()
            assertEquals("@$name", typed.first, "typed label for $name")
            assertEquals("/uzytkownik/$name", typed.second, "typed target for $name")
            val unescaped = links(render("[@$name](/uzytkownik/$name) hej")).single()
            assertEquals("@$name", unescaped.first, "unescaped label for $name")
            assertEquals("/uzytkownik/$name", unescaped.second, "unescaped target for $name")
        }
    }

    @Test
    fun hashtagsWithUnderscoresKeepTheWholeNameAsLabelAndTarget() {
        for (tag in listOf("kot_pies", "a_b_c", "tag_1")) {
            val (label, url) = links(render(prepareHejtoMarkdown("[\\#" + tag.replace("_", "\\_") + "](https://www.hejto.pl/tag/$tag)", "s"))).single()
            assertEquals("#$tag", label)
            assertEquals("https://www.hejto.pl/tag/$tag", url)
            val typed = links(render(prepareHejtoMarkdown("#$tag", "s"))).single()
            assertEquals("#$tag", typed.first)
            assertEquals("https://www.hejto.pl/tag/$tag", typed.second)
        }
    }
}
