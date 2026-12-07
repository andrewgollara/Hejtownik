package pl.hejtownik.designsystem.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.annotator.DefaultAnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.markdownAnnotator
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import pl.hejtownik.designsystem.text.cleanExcerpt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class PostTextRenderingTest {

    private val bs = "\\"

    private fun render(markdown: String): AnnotatedString = markdown.buildMarkdownAnnotatedString(
        TextStyle.Default,
        DefaultAnnotatorSettings(TextLinkStyles(SpanStyle()), SpanStyle(), markdownAnnotator(), ReferenceLinkHandlerImpl(), null),
        GFMFlavourDescriptor(),
    )

    private fun shown(stored: String): List<String> =
        prepareHejtoMarkdown(stored, "Spoiler").split("\n\n").filter { it.isNotBlank() }.map { render(it).text }

    private val jobPost =
        "Prawda?$bs\n\nOtóż nie koniecznie... rozsyłam co poniedziałek...$bs\n\nOtóż responsywność jest bliska zeru.$bs\n\n\n\n" +
            "Ogłosiłem się na LinkedInie. Możecie tam dać lajka.$bs\n[https://example.com/p/abc](https://example.com/p/abc)\n\n\n\n" +
            "Hej serio \"code for food\" xD$bs\n$bs\n[#it](/tag/it) [#praca](/tag/praca)"

    @Test
    fun aBackslashAtTheEndOfAParagraphIsNotShown() {
        val all = shown(jobPost)
        assertFalse(all.any { bs in it }, "no backslash on screen: $all")
        assertEquals("Prawda?", all.first())
    }

    @Test
    fun aBackslashAtTheEndOfTheWholeTextIsNotShown() {
        assertEquals(listOf("koniec"), shown("koniec$bs"))
        assertEquals(listOf("koniec"), shown("koniec$bs\n"))
        assertEquals(listOf("koniec"), shown("koniec$bs\n\n\n"))
    }

    @Test
    fun aBackslashLineBreakInsideAParagraphStaysALineBreak() {
        assertEquals("a\nb", render(prepareHejtoMarkdown("a$bs\nb", null)).text)
    }

    @Test
    fun aLoneBackslashLineIsAnEmptyLineNotABackslash() {
        val text = render(prepareHejtoMarkdown("xD$bs\n$bs\n[#it](/tag/it)", null)).text
        assertFalse(bs in text, text)
        assertEquals(3, text.lines().size, text)
    }

    @Test
    fun anEscapedBackslashAtTheEndOfALineIsOneBackslash() {
        assertEquals(listOf("C:$bs"), shown("C:$bs$bs"))
    }

    @Test
    fun aBackslashAtTheEndOfACodeLineStays() {
        val code = "```\nx$bs\n```"
        assertEquals(code, prepareHejtoMarkdown(code, null))
    }

    @Test
    fun everyMarkdownEscapeTheEditorWritesLosesItsBackslash() {
        val escaped = "_ * # . - ! > + ~ | [ ] ( ) : & { } ` $bs".split(" ").joinToString(" ") { bs + it }
        val text = render(prepareHejtoMarkdown(escaped, null)).text
        assertEquals("_ * # . - ! > + ~ | [ ] ( ) : & { } ` $bs", text)
    }

    @Test
    fun theTitleOfThePostHasItsBolt() {
        assertEquals("⚡ Ostatnie 7 dni w europejskim AI", cleanExcerpt(":zap: Ostatnie 7 dni w europejskim AI"))
    }

    @Test
    fun countryCodesAreFlags() {
        assertEquals("🇫🇷 MISTRAL", cleanExcerpt(":fr: MISTRAL"))
        assertEquals("🇩🇪 NIEMCY", cleanExcerpt(":de: NIEMCY"))
        assertEquals("🇪🇸 HISZPANIA", cleanExcerpt(":es: HISZPANIA"))
        assertEquals("🇪🇺 UNIA", cleanExcerpt(":flag-eu: UNIA"))
        assertEquals("🇵🇱 POLSKA", cleanExcerpt(":flag-pl: POLSKA"))
        assertEquals("🇯🇵", cleanExcerpt(":flag-jp:"))
        assertEquals("🇬🇧", cleanExcerpt(":uk:"))
    }

    @Test
    fun theBodyOfThePostShowsBoltAndFlags() {
        val body = prepareHejtoMarkdown(":zap: Ostatnie 7 dni$bs\n$bs\n:fr: MISTRAL$bs\n$bs* Crashtral$bs\n$bs\n:de: NIEMCY", null)
        assertEquals("⚡ Ostatnie 7 dni\n\n🇫🇷 MISTRAL\n* Crashtral\n\n🇩🇪 NIEMCY", render(body).text)
    }

    @Test
    fun theShortcodeInPlainTextLeavesUrlsCodeTimesAndEmoticonsAlone() {
        for (text in listOf("https://example.com/a:fr:b", "o 12:30:15 w domu", "`:fr:`", "tak :) i :D i :P", "a:fr:b", "[x](https://e.com/:fr:)", "$bs:fr$bs:")) {
            assertEquals(text, cleanExcerpt(text), text)
        }
    }

    @Test
    fun shortcodesThatAreNotCountriesStayAsWritten() {
        assertEquals(":xx: :nieznany: :zz:", cleanExcerpt(":xx: :nieznany: :zz:"))
    }

    @Test
    fun skinTonesFollowTheirEmoji() {
        assertEquals("👍🏽", cleanExcerpt(":+1::skin-tone-4:"))
        assertEquals("👋🏻", cleanExcerpt(":wave::skin-tone-2:"))
    }
}
