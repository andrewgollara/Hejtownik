package pl.hejtownik.android.feed

import pl.hejtownik.core.model.PostType
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class GluedLeadingHashtagTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")

    private fun card(content: String, excerpt: String, title: String = excerpt, tags: List<String>) =
        testPost(title = title, excerpt = excerpt, content = content, tags = tags, type = PostType.Discussion)
            .toFeedItem(TestNow, warsaw, TestFeedStrings).card

    @Test
    fun aGluedRunOfTheOwnTagsIsLeftToTheHashtagLine() {
        val card = card("#a#b #c Tekst", "a#b #c Tekst", tags = listOf("a", "b", "c"))
        assertEquals("Tekst", card.excerptMarkdown)
    }

    @Test
    fun aGluedRunWithTwoOwnTagsIsLeftToTheHashtagLine() {
        val card = card("#a#b Tekst", "a#b Tekst", tags = listOf("a", "b"))
        assertEquals("Tekst", card.excerptMarkdown)
    }

    @Test
    fun aGluedRunIsRestoredAsAWholeWhenTheTagsAreNotTheOwn() {
        assertEquals("#a#b Tekst", withLeadingHashtags("a#b Tekst", "#a#b Tekst", null))
        assertEquals("#a#b Tekst", withLeadingHashtags("a#b Tekst", "#a#b Tekst", listOf("x")))
    }

    @Test
    fun aGluedLinkedRunIsRestoredAsAWhole() {
        assertEquals("#a#b Tekst", withLeadingHashtags("a#b Tekst", "[#a](/tag/a)[#b](/tag/b) Tekst", null))
    }

    @Test
    fun theEvidenceTextKeepsItsTagsInTheBody() {
        val content = "Makao i po makale xD\n\n#krolikspamuje#heheszki #gownowpis #zajebanezjbzd"
        val card = card(content, "Makao i po makale xD krolikspamuje#heheszki #gownowpis #zajebanezjbzd", tags = listOf("gownowpis", "zajebanezjbzd"))
        assertEquals(content, card.excerptMarkdown.replace("\n\n\n", "\n\n").trim())
    }
}
