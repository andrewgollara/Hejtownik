package pl.hejtownik.designsystem.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.mikepenz.markdown.annotator.DefaultAnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.markdownAnnotator
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommentReadModeTest {

    private val settings = DefaultAnnotatorSettings(TextLinkStyles(SpanStyle()), SpanStyle(), markdownAnnotator(), ReferenceLinkHandlerImpl(), null)

    private fun render(markdown: String): AnnotatedString =
        prepareHejtoMarkdown(markdown, "Spoiler").buildMarkdownAnnotatedString(TextStyle.Default, settings, GFMFlavourDescriptor())

    private fun urls(rendered: AnnotatedString): List<String> =
        rendered.getLinkAnnotations(0, rendered.length).mapNotNull { (it.item as? LinkAnnotation.Url)?.url }

    @Test
    fun aLinkWithATextIsTappableAndKeepsItsTarget() {
        val rendered = render("Zobacz [ten wpis](https://www.hejto.pl/wpis/abc) teraz")
        assertEquals(listOf("https://www.hejto.pl/wpis/abc"), urls(rendered))
        assertTrue("ten wpis" in rendered.text)
    }

    @Test
    fun aBareAddressInACommentIsATappableLink() {
        val rendered = render("Patrz https://example.com/strona dalej")
        assertEquals(listOf("https://example.com/strona"), urls(rendered))
    }

    @Test
    fun boldAndItalicAreDrawn() {
        val rendered = render("to jest **mocne** i *pochylone*")
        assertTrue(rendered.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(rendered.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertEquals("to jest mocne i pochylone", rendered.text)
    }

    @Test
    fun aMentionAndAHashtagTypedWithoutTheEditorAreLinks() {
        val rendered = render("hej @kasia i #kotlin")
        assertEquals(listOf("/uzytkownik/kasia", "https://www.hejto.pl/tag/kotlin"), urls(rendered))
    }
}
