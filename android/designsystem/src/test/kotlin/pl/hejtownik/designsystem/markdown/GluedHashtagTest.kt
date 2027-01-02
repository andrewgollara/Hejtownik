package pl.hejtownik.designsystem.markdown

import kotlin.test.Test
import kotlin.test.assertEquals

class GluedHashtagTest {

    private fun tag(name: String) = "[\\#$name](https://www.hejto.pl/tag/$name)"

    private fun prepare(text: String) = prepareHejtoMarkdown(text, "Spoiler")

    @Test
    fun twoTagsWithoutASpaceAreTwoLinks() {
        assertEquals(tag("krolikspamuje") + tag("heheszki"), prepare("#krolikspamuje#heheszki"))
    }

    @Test
    fun theEvidencePostLineLinksAllFourTags() {
        assertEquals(
            tag("krolikspamuje") + tag("heheszki") + " " + tag("gownowpis") + " " + tag("zajebanezjbzd"),
            prepare("#krolikspamuje#heheszki #gownowpis #zajebanezjbzd"),
        )
    }

    @Test
    fun threeGluedTagsAfterALinkedOne() {
        assertEquals(
            "[#krolikspamuje](/tag/krolikspamuje) [#alkoholizm](/tag/alkoholizm)" + tag("alkoholizm") + tag("kontrolanietrzezwosci"),
            prepare("[#krolikspamuje](/tag/krolikspamuje) [#alkoholizm](/tag/alkoholizm)#alkoholizm#kontrolanietrzezwosci"),
        )
    }

    @Test
    fun aTagGluedToALinkedOneIsLinked() {
        assertEquals("[#a](/tag/a)" + tag("b"), prepare("[#a](/tag/a)#b"))
    }

    @Test
    fun aHashGluedToAnOrdinaryWordStaysPlain() {
        assertEquals("krolikspamuje#heheszki", prepare("krolikspamuje#heheszki"))
        assertEquals("Makao i po makale xD krolikspamuje#heheszki", prepare("Makao i po makale xD krolikspamuje#heheszki"))
        assertEquals("C#heheszki", prepare("C#heheszki"))
    }

    @Test
    fun aTagThatFollowsAPlainGluedHashStaysPlainToo() {
        assertEquals("/strona#a#b", prepare("/strona#a#b"))
    }

    @Test
    fun aHashAfterALetterWithNoWordAfterItStaysPlain() {
        assertEquals("Piszę w C# i F# oraz C#.", prepare("Piszę w C# i F# oraz C#."))
        assertEquals("C# F#", prepare("C# F#"))
    }

    @Test
    fun aHashInsideAWebAddressStaysPlain() {
        assertEquals("https://example.com/a#heheszki", prepare("https://example.com/a#heheszki"))
        assertEquals("www.example.com#heheszki", prepare("www.example.com#heheszki"))
        assertEquals("<https://example.com/a#heheszki>", prepare("<https://example.com/a#heheszki>"))
        assertEquals("[x](https://example.com/a#heheszki)", prepare("[x](https://example.com/a#heheszki)"))
        assertEquals("example.com/strona#sekcja", prepare("example.com/strona#sekcja"))
        assertEquals("example.com#sekcja", prepare("example.com#sekcja"))
        assertEquals("/strona#sekcja", prepare("/strona#sekcja"))
    }

    @Test
    fun aHashInsideAnEmailAddressStaysPlain() {
        assertEquals("jan@example.com#tag", prepare("jan@example.com#tag"))
        assertEquals("pisz: jan.kowalski@example.pl#heheszki", prepare("pisz: jan.kowalski@example.pl#heheszki"))
    }

    @Test
    fun anAnchorAndAnEntityStayPlain() {
        assertEquals("&#39;ok&#x41;", prepare("&#39;ok&#x41;"))
        assertEquals("[do góry](#gora)", prepare("[do góry](#gora)"))
    }

    @Test
    fun aHeadingAndAnEscapeStayAsBefore() {
        assertEquals("## Nagłówek", prepare("## Nagłówek"))
        assertEquals("##tag", prepare("##tag"))
        assertEquals("\\#tag", prepare("\\#tag"))
        assertEquals("a\\#tag", prepare("a\\#tag"))
        assertEquals("`a#tag`", prepare("`a#tag`"))
    }

    @Test
    fun aNumberIsNoTag() {
        assertEquals("pokój 12#3 i #123#456", prepare("pokój 12#3 i #123#456"))
    }
}
