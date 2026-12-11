package pl.hejtownik.designsystem.text

import kotlin.test.Test
import kotlin.test.assertEquals

class QuotableTextTest {
    private fun q(s: String) = quotableText(s, "Spoiler")

    @Test
    fun plainTextStaysAsItIs() {
        assertEquals("Ala ma kota\nkot ma Ale", q("Ala ma kota\nkot ma Ale"))
    }

    @Test
    fun linksAreTheirLabelsAndPicturesGo() {
        assertEquals("pisze @jan o stronie", q("pisze [@jan](/uzytkownik/jan) o [stronie](https://example.com/a_b)"))
        assertEquals("a  b", q("a ![obraz](https://example.com/x.png) b"))
    }

    @Test
    fun aSpoilerIsNotQuotedOpen() {
        assertEquals("zaskoczenie: Spoiler", q("zaskoczenie: ||morderca to ogrodnik||"))
    }

    @Test
    fun marksOfBoldStrikeAndHeadingsAreDropped() {
        assertEquals("Tytul\nto jest ważne i skreślone", q("## Tytul\nto jest **ważne** i ~~skreślone~~"))
    }

    @Test
    fun anEscapedMarkIsTheMark() {
        assertEquals("2 * 3 = 6", q("2 \\* 3 = 6"))
    }

    @Test
    fun blankInGivesBlankOut() {
        assertEquals("", q("  \n "))
    }
}
