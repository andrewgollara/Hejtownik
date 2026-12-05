package pl.hejtownik.designsystem.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.VerbatimTtsAnnotation
import com.mikepenz.markdown.annotator.DefaultAnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTextApi::class)
class SpoilerAnnotatorTest {

    private val barColor = Color(0xFF111111)
    private val hiddenLabel = "Spoiler"
    private val hideLabel = "ukryj"
    private val linkColor = Color(0xFF0000EE)

    private fun resource(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/golden/$name")) { "missing golden fixture $name" }
            .readBytes().toString(Charsets.UTF_8).replace("\r\n", "\n")

    private fun render(text: String, revealed: Boolean): AnnotatedString {
        val prepared = prepareHejtoMarkdown(text, if (revealed) null else hiddenLabel, if (revealed) hideLabel else null)
        val annotator = spoilerAnnotator(
            hiddenLabel = hiddenLabel,
            hideLabel = hideLabel,
            hiddenSpoken = "Spoiler, ukryty",
            hideSpoken = "Spoiler odsłonięty, ukryj",
            hiddenStyle = SpanStyle(background = barColor),
            hideStyle = SpanStyle(color = Color.Gray),
        )
        return prepared.buildMarkdownAnnotatedString(
            TextStyle.Default,
            DefaultAnnotatorSettings(TextLinkStyles(SpanStyle(color = linkColor)), SpanStyle(), annotator, ReferenceLinkHandlerImpl(), null),
            GFMFlavourDescriptor(),
        )
    }

    private fun AnnotatedString.url(i: Int = 0) = (getLinkAnnotations(0, length)[i].item as LinkAnnotation.Url)

    @Test
    fun aHiddenBlockSpoilerIsABarAndNotALinkStyledSpan() {
        val out = render(resource("post-block-spoiler.md"), revealed = false)
        assertFalse("Yup" in out.text)
        assertTrue(hiddenLabel in out.text)
        val link = out.url(0)
        assertEquals(SPOILER_REVEAL_URI, link.url)
        assertEquals(barColor, link.styles?.style?.background)
        assertTrue(out.spanStyles.none { it.item.color == linkColor })
    }

    @Test
    fun aHiddenSpoilerIsSpokenAsHidden() {
        val out = render(resource("post-block-spoiler.md"), revealed = false)
        val tts = out.getTtsAnnotations(0, out.length)
        assertEquals(listOf("Spoiler, ukryty"), tts.map { (it.item as VerbatimTtsAnnotation).verbatim })
        assertEquals(hiddenLabel, out.text.substring(tts[0].start, tts[0].end))
    }

    @Test
    fun aRevealedSpoilerShowsItsTextAndAHideControl() {
        val out = render(resource("post-block-spoiler.md"), revealed = true)
        assertTrue("Yup, serio jakaś firma zamówiła życzenia dla pracowników u Chajzera XD" in out.text)
        val hide = out.url(0)
        assertEquals(SPOILER_HIDE_URI, hide.url)
        val range = out.getLinkAnnotations(0, out.length)[0]
        assertEquals(hideLabel, out.text.substring(range.start, range.end))
        assertEquals(listOf("Spoiler odsłonięty, ukryj"), out.getTtsAnnotations(0, out.length).map { (it.item as VerbatimTtsAnnotation).verbatim })
    }

    @Test
    fun linksInsideARevealedSpoilerKeepTheirOwnTargets() {
        val out = render("a ||see [x](https://example.com/p) and #tag|| b", revealed = true)
        val urls = out.getLinkAnnotations(0, out.length).map { (it.item as LinkAnnotation.Url).url }
        assertEquals(listOf("https://example.com/p", "https://www.hejto.pl/tag/tag", SPOILER_HIDE_URI), urls)
    }

    @Test
    fun aSpoilerNeverCarriesItsTextInATarget() {
        val out = render("||https://evil.example/x [a](javascript:alert(1))||", revealed = false)
        assertEquals(listOf(SPOILER_REVEAL_URI), out.getLinkAnnotations(0, out.length).map { (it.item as LinkAnnotation.Url).url })
        assertNotNull(out.text)
        assertFalse("evil" in out.text)
    }

    @Test
    fun anOrdinaryLinkIsStillALink() {
        val out = render("[x](https://example.com)", revealed = false)
        assertEquals("https://example.com", out.url(0).url)
        assertEquals(null, out.getTtsAnnotations(0, out.length).firstOrNull())
    }

    @Test
    fun inlineSpoilersInOneLineAreEachABar() {
        val out = render("a ||one|| b ||two|| c", revealed = false)
        assertEquals(2, out.getLinkAnnotations(0, out.length).size)
        assertEquals("a $hiddenLabel b $hiddenLabel c", out.text.trim())
    }
}
