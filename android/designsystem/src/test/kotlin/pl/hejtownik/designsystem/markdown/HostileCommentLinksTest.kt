package pl.hejtownik.designsystem.markdown

import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.annotator.DefaultAnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.markdownAnnotator
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HostileCommentLinksTest {

    private val settings = DefaultAnnotatorSettings(
        TextLinkStyles(SpanStyle()),
        SpanStyle(),
        markdownAnnotator(),
        ReferenceLinkHandlerImpl(),
        null,
    )

    private fun render(markdown: String): AnnotatedString =
        markdown.buildMarkdownAnnotatedString(TextStyle.Default, settings, GFMFlavourDescriptor())

    private class RecordingHandler : UriHandler {
        val opened = mutableListOf<String>()
        override fun openUri(uri: String) {
            opened += uri
        }
    }

    private fun tapEveryLink(markdown: String): List<String> {
        val rendered = render(markdown)
        val handler = RecordingHandler()
        for (range in rendered.getLinkAnnotations(0, rendered.length)) {
            val url = (range.item as? LinkAnnotation.Url)?.url ?: continue
            when (val link = classifyHejtoLink(url)) {
                is HejtoLink.External -> handler.openExternalUrl(link.url)
                is HejtoLink.Mention, is HejtoLink.Tag, is HejtoLink.Post -> Unit
            }
        }
        return handler.opened
    }

    @Test
    fun linksWithAHostileSchemeNeverReachTheSystem() {
        val markdown = listOf(
            "[kliknij](javascript:alert(1))",
            "[kliknij](JaVaScRiPt:alert(1))",
            "[kliknij](intent://scan/#Intent;scheme=zxing;package=com.evil;end)",
            "[kliknij](file:///sdcard/Download/x.apk)",
            "[kliknij](content://com.android.contacts/contacts)",
            "[kliknij](data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==)",
            "[kliknij](vbscript:msgbox(1))",
            "[kliknij](tel:+48123456789)",
            "[kliknij](sms:+48123456789?body=x)",
            "[kliknij](market://details?id=com.evil)",
            "[kliknij](hejto://evil)",
            "<javascript:alert(1)>",
            "[ref]\n\n[ref]: javascript:alert(1)",
        ).joinToString("\n\n")
        assertEquals(emptyList(), tapEveryLink(markdown))
    }

    @Test
    fun obfuscatedSchemesAreRefusedToo() {
        val tab = Char(9)
        val newline = Char(10)
        val zeroWidthSpace = Char(0x200B)
        val markdown = listOf(
            "[a](java${tab}script:alert(1))",
            "[b](java&#x09;script:alert(1))",
            "[c](&#106;avascript:alert(1))",
            "[d](jav${zeroWidthSpace}ascript:alert(1))",
            "[e](${newline}javascript:alert(1))",
        ).joinToString("\n\n")
        assertEquals(emptyList(), tapEveryLink(markdown))
    }

    @Test
    fun rawHtmlAndImagesDoNotBecomeOpenableLinks() {
        val markdown = listOf(
            """<a href="javascript:alert(1)">klik</a>""",
            """<img src=x onerror=alert(1)>""",
            "<script>alert(1)</script>",
            "![obrazek](javascript:alert(1))",
            "![obrazek](file:///sdcard/x.png)",
            """<iframe src="https://evil.example"></iframe>""",
        ).joinToString("\n\n")
        assertEquals(emptyList(), tapEveryLink(markdown))
    }

    @Test
    fun aHostileLinkNextToAGoodOneOnlyLetsTheGoodOneThrough() {
        val markdown = "[zły](javascript:alert(1)) a [dobry](https://example.com/a?b=c) i [zły](intent:#Intent;end) i [poczta](mailto:ala@example.com)"
        assertEquals(listOf("https://example.com/a?b=c", "mailto:ala@example.com"), tapEveryLink(markdown))
    }

    @Test
    fun userinfoAndBackslashTricksAreRefused() {
        val markdown = listOf(
            "[a](https://www.hejto.pl@evil.example/x)",
            "[b](https://www.hejto.pl\\@evil.example/x)",
            "[c](https://evil.example\\.hejto.pl/x)",
        ).joinToString("\n\n")
        assertEquals(emptyList(), tapEveryLink(markdown))
    }

    @Test
    fun mentionsHashtagsAndHejtoPostsStayInsideTheApp() {
        val markdown = "[@kasia](/uzytkownik/kasia) [\\#kotlin](https://www.hejto.pl/tag/kotlin) [wpis](/wpis/ala-ma-kota) [wpis](https://www.hejto.pl/wpis/ala-ma-kota)"
        assertEquals(emptyList(), tapEveryLink(markdown))
        val targets = render(markdown).let { r -> r.getLinkAnnotations(0, r.length).mapNotNull { (it.item as? LinkAnnotation.Url)?.url } }
            .map(::classifyHejtoLink)
        assertEquals(
            listOf(HejtoLink.Mention("kasia"), HejtoLink.Tag("kotlin"), HejtoLink.Post("ala-ma-kota"), HejtoLink.Post("ala-ma-kota")),
            targets,
        )
    }

    @Test
    fun aHugeCommentOfHostileLinksRendersWithoutOpeningAnything() {
        val markdown = (1..2_000).joinToString(" ") { "[x$it](javascript:alert($it))" }
        assertTrue(render(markdown).text.length > 2_000)
        assertEquals(emptyList(), tapEveryLink(markdown))
    }
}
