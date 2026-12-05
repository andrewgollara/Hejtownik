package pl.hejtownik.android.editor

import pl.hejtownik.core.markup.MarkupFormat
import kotlin.test.Test
import kotlin.test.assertEquals

class FormatterParityTest {
    @Test
    fun theFormatterWritesWhatTheRendererIsTestedWith() {
        assertEquals("**ala**", MarkupFormat.toggleBold("ala", 0, 3).text)
        assertEquals("*ala*", MarkupFormat.toggleItalic("ala", 0, 3).text)
        assertEquals("***ala***", MarkupFormat.toggleItalic("**ala**", 2, 5).text)
        assertEquals("~~ala~~", MarkupFormat.toggleStrike("ala", 0, 3).text)
        assertEquals("`ala`", MarkupFormat.toggleInlineCode("ala", 0, 3).text)
        assertEquals("``a`b``", MarkupFormat.toggleInlineCode("a`b", 0, 3).text)
        assertEquals("||ala||", MarkupFormat.toggleSpoiler("ala", 0, 3).text)
        assertEquals("||a||\n||b||", MarkupFormat.toggleSpoiler("a\nb", 0, 3).text)
        assertEquals("> ala", MarkupFormat.toggleQuote("ala", 0, 3).text)
        assertEquals("> a\n>\n> b", MarkupFormat.toggleQuote("a\n\nb", 0, 4).text)
        assertEquals("- a\n- b", MarkupFormat.toggleBullets("a\nb", 0, 3).text)
        assertEquals("1. a\n2. b", MarkupFormat.toggleNumbers("a\nb", 0, 3).text)
        assertEquals("> - a\n> - b", MarkupFormat.toggleBullets("> a\n> b", 0, 7).text)
        assertEquals("```\nala\n```", MarkupFormat.toggleCodeBlock("ala", 0, 3).text)
        assertEquals("````\na ``` b\n````", MarkupFormat.toggleCodeBlock("a ``` b", 0, 7).text)
        assertEquals("[ala](https://example.com/a%20b)", MarkupFormat.insertLink("ala", 0, 3, "example.com/a b")!!.text)
        assertEquals("**@ala**", MarkupFormat.toggleBold("@ala", 0, 4).text)
    }
}
