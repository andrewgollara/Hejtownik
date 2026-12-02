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
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HejtoMarkdownPrepareTest {

    private val label = "Spoiler"
    private val nbsp = " "

    private fun prepare(text: String, spoilerLabel: String? = label) = prepareHejtoMarkdown(text, spoilerLabel)

    @Test
    fun aSingleBlankLineIsAnOrdinaryParagraphBreak() {
        assertEquals("a\n\nb", prepare("a\n\nb"))
    }

    @Test
    fun aRunOfBlankLinesIsExactlyOneEmptyParagraphHoweverLong() {
        val expected = "a\n\n$nbsp\n\nb"
        assertEquals(expected, prepare("a\n\n\n\nb"))
        assertEquals(expected, prepare("a\n\n\n\n\n\nb"))
        assertEquals(expected, prepare("a" + "\n".repeat(14) + "b"))
        assertEquals(expected, prepare("a\r\n\r\n\r\n\r\nb"))
        assertEquals(expected, prepare("a\n  \n\t\n\nb"), "blank lines may hold spaces")
    }

    @Test
    fun leadingAndTrailingBlankLinesAreDropped() {
        assertEquals("a", prepare("\n\n\n\na\n\n\n\n"))
        assertEquals("", prepare("\n\n\n\n"))
    }

    @Test
    fun theIndentedBlankLineAfterAListItemBelongsToTheList() {
        assertEquals("*   a\n*   b\n\nc", prepare("*   a\n    \n*   b\n    \n\nc"))
        assertEquals("*   a\n\n$nbsp\n\nc", prepare("*   a\n    \n\n\n\nc"))
    }

    @Test
    fun blankLinesInsideAFencedCodeBlockAreCode() {
        val code = "```\nx\n\n\n\n#y @z\n```"
        assertEquals("a\n\n$code\n\nb", prepare("a\n\n$code\n\nb"))
    }

    @Test
    fun aPlainTagBecomesTheLinkHejtoWritesItself() {
        assertEquals("[\\#kotlin](https://www.hejto.pl/tag/kotlin)", prepare("#kotlin"))
        assertEquals("a [\\#b\\_c](https://www.hejto.pl/tag/b_c), d", prepare("a #b_c, d"))
        assertEquals("[\\#świąteczne](https://www.hejto.pl/tag/%C5%9Bwi%C4%85teczne)", prepare("#świąteczne"))
    }

    @Test
    fun aPlainMentionBecomesALink() {
        assertEquals("[@Marvin](/uzytkownik/Marvin) certified!", prepare("@Marvin certified!"))
        assertEquals("[@Mr\\.Pseudo](/uzytkownik/Mr.Pseudo)", prepare("@Mr.Pseudo"))
        assertEquals("[@tomek\\-kowalski](/uzytkownik/tomek-kowalski)", prepare("@tomek-kowalski"))
        assertEquals("[@kasia](/uzytkownik/kasia).", prepare("@kasia."), "a full stop ends the name")
    }

    @Test
    fun nothingThatIsNotATagOrMentionIsTouched() {
        for (text in listOf(
            "# Nagłówek", "numer #1", "#123", "a#b", "adres kontakt@firma.pl", "https://hejto.pl/#tag", "www.x.pl/#tag",
            "`#tag @user`", "``a #tag``", "[#tag](/tag/tag)", "[a @user b](https://x.pl)", "![#x](https://x.pl/a.png)",
            "<https://x.pl/#a>", "\\#tag", "\\@user", "godz. 12:30:45", "a || b || c", "&#39;",
        )) {
            assertEquals(text, prepare(text), text)
        }
    }

    @Test
    fun codeIsLeftAloneAroundWhatIsRewritten() {
        assertEquals("`#a` [\\#b](https://www.hejto.pl/tag/b) `@c`", prepare("`#a` #b `@c`"))
        assertEquals("```kotlin\n#a @b :wink: ||c||\n```", prepare("```kotlin\n#a @b :wink: ||c||\n```"))
        assertEquals("~~~\n#a\n~~~", prepare("~~~\n#a\n~~~"))
    }

    @Test
    fun textRightAfterATagCannotBecomeALinkTarget() {

        val urls = "#a](javascript:alert(1)) @b](javascript:alert(2))".render(label).links()
        assertTrue(urls.isNotEmpty())
        assertTrue(urls.all { classifyHejtoLink(it) is HejtoLink.Tag || classifyHejtoLink(it) is HejtoLink.Mention }, "$urls")
    }

    @Test
    fun shortcodesBecomeEmojiAndUnknownNamesStayAsWritten() {
        assertEquals("😉 ❌ ?😄", prepare(":wink: :x: ?:smile:"))
        assertEquals(":nie_ma_takiego: 12:30:45", prepare(":nie_ma_takiego: 12:30:45"))
        assertEquals("🇵🇱", prepare(":flag-pl:"))
        assertEquals("👍", prepare(":+1:"))
    }

    @Test
    fun aHiddenSpoilerIsALinkThatRevealsAndCarriesNoneOfItsText() {
        val out = prepare("a ||secret #tag|| b")
        assertEquals("a [Spoiler]($SPOILER_REVEAL_URI) b", out)
        assertFalse("secret" in out)
    }

    @Test
    fun aRevealedSpoilerIsItsText() {
        assertEquals("a secret [\\#tag](https://www.hejto.pl/tag/tag) b", prepare("a ||secret #tag|| b", spoilerLabel = null))
    }

    @Test
    fun theSpoilerLabelIsEscapedSoItCannotMakeMarkup() {
        assertEquals("[a\\]\\(b\\)\\*]($SPOILER_REVEAL_URI)".replace("\\]", "\\]"), prepare("||x||", "a](b)*"))
    }

    private fun String.render(spoilerLabel: String?): AnnotatedString = prepare(this, spoilerLabel).buildMarkdownAnnotatedString(
        TextStyle.Default,
        DefaultAnnotatorSettings(TextLinkStyles(SpanStyle()), SpanStyle(), markdownAnnotator(), ReferenceLinkHandlerImpl(), null),
        GFMFlavourDescriptor(),
    )

    private fun AnnotatedString.links(): List<String> =
        getLinkAnnotations(0, length).map { (it.item as LinkAnnotation.Url).url }

    @Test
    fun aBackslashAtTheEndOfALineIsALineBreakAndLeavesNoBackslash() {
        assertEquals("a\nb", "a\\\nb".render(label).text)
    }

    @Test
    fun aSingleNewlineIsASpaceAndTwoTrailingSpacesAreALineBreak() {
        assertEquals("a b", "a\nb".render(label).text)
        assertEquals("a\nb", "a  \nb".render(label).text)
    }

    @Test
    fun aHtmlLookingWordIsShownAsWritten() {
        assertEquals("zobacz <machającypapaj.jpg>.", "zobacz <machającypapaj.jpg>.".render(label).text)
    }
}
