package pl.hejtownik.android.feed

import pl.hejtownik.android.detail.toPostDetailUi
import pl.hejtownik.core.model.PostType
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class LeadingHashtagRunTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")

    private fun card(
        content: String,
        excerpt: String,
        title: String = excerpt,
        tags: List<String>,
        type: PostType = PostType.Discussion,
    ) = testPost(title = title, excerpt = excerpt, content = content, tags = tags, type = type)
        .toFeedItem(TestNow, warsaw, TestFeedStrings).card

    @Test
    fun theOwnersPostStartsWithTheTextNotWithFourTags() {
        val rest = "Aplikacja Hejtownik rozwija się bardzo szybko. Dzięki waszym komentarzom mam też do tego motywację. " +
            "Zapraszam do testowania: https://example.com/apka Znane problemy: brak."
        val card = card(
            content = "#hejtownik #hejtoapka #apka #hejto $rest",
            excerpt = "hejtownik hejtoapka apka hejto $rest",
            title = "hejtownik hejtoapka apka hejto Aplikacja Hejtownik rozwija się bardzo szybko. Dzięki waszym…",
            tags = listOf("hejto", "apka", "hejtoapka", "hejtownik"),
        )
        assertEquals("", card.title)
        assertEquals(rest, card.excerptMarkdown)
        assertEquals(listOf("hejto", "apka", "hejtoapka", "hejtownik"), card.tags)
    }

    @Test
    fun anExcerptThatKeptSomeOfTheHashesIsStrippedAllTheSame() {
        val card = card("#a #b #c Tekst", "a #b #c Tekst", tags = listOf("a", "b", "c"))
        assertEquals("Tekst", card.excerptMarkdown)
    }

    @Test
    fun aSingleTagInASentenceStaysWithItsHash() {
        assertEquals("#hejtownik rozwija się szybko", card("#hejtownik rozwija się szybko", "hejtownik rozwija się szybko", tags = listOf("hejtownik")).excerptMarkdown)
    }

    @Test
    fun aSingleTagFollowedByALineBreakIsStripped() {
        assertEquals("Tekst w nowej linii", card("#a\nTekst w nowej linii", "a Tekst w nowej linii", tags = listOf("a")).excerptMarkdown)
        assertEquals("Tekst", card("#a\n\nTekst", "a Tekst", tags = listOf("a")).excerptMarkdown)
    }

    @Test
    fun aRunThenALineBreakIsStripped() {
        assertEquals("Tekst w nowej linii", card("#a #b\nTekst w nowej linii", "a b Tekst w nowej linii", tags = listOf("a", "b")).excerptMarkdown)
    }

    @Test
    fun aLeadingTagThatIsNotATagOfThePostStopsTheRunAndKeepsTheWholeRunWithItsHashes() {
        val card = card("#nietag #apka Tekst", "nietag apka Tekst", tags = listOf("apka"))
        assertEquals("#nietag #apka Tekst", card.excerptMarkdown)
    }

    @Test
    fun onlyTheTagsOfThePostAreStrippedFromTheRun() {
        assertEquals("#inny Tekst", card("#a #b #inny Tekst", "a b inny Tekst", tags = listOf("a", "b")).excerptMarkdown)
        assertEquals("#a #inny Tekst", card("#a #inny Tekst", "a inny Tekst", tags = listOf("a")).excerptMarkdown)
    }

    @Test
    fun tagsInAnotherCaseAreMatched() {
        assertEquals("Tekst", card("#HejtoApka #APKA Tekst", "HejtoApka APKA Tekst", tags = listOf("hejtoapka", "Apka")).excerptMarkdown)
    }

    @Test
    fun tagsWithPolishLettersAreMatchedInAnyUnicodeForm() {
        assertEquals("Tekst", card("#zażółć #gęślą Tekst", "zażółć gęślą Tekst", tags = listOf("zażółć", "gęślą")).excerptMarkdown)
        val decomposed = "zaz\u0307o\u0301\u0142c\u0301"
        assertEquals("Tekst", card("#zażółć #b Tekst", "zażółć b Tekst", tags = listOf(decomposed, "b")).excerptMarkdown)
    }

    @Test
    fun markdownLinkTagsAreStrippedToo() {
        val card = card("[#a](/tag/a) [#b](/tag/b) Tekst dalej", "a b Tekst dalej", tags = listOf("a", "b"))
        assertEquals("Tekst dalej", card.excerptMarkdown)
    }

    @Test
    fun escapedTagsAreStrippedToo() {
        assertEquals("Tekst", card("\\#a \\#b Tekst", "a b Tekst", tags = listOf("a", "b")).excerptMarkdown)
    }

    @Test
    fun aRunAfterAnEmojiIsNotALeadingRun() {
        assertEquals("🚗 #a #b Tekst", card("🚗 #a #b Tekst", "🚗 #a #b Tekst", tags = listOf("a", "b")).excerptMarkdown)
    }

    @Test
    fun aTextOfOnlyHashtagsKeepsThemAll() {
        val card = card("#a #b #c", "a b c", tags = listOf("a", "b", "c"))
        assertEquals("#a #b #c", card.excerptMarkdown)
        assertEquals("", card.title)
        assertEquals("#a #b #nietag", card("#a #b #nietag", "a b nietag", tags = listOf("a", "b")).excerptMarkdown)
    }

    @Test
    fun theRunAndTheTrailingHashtagsAreBothDropped() {
        assertEquals("Tekst", card("#a #b Tekst #c", "a b Tekst #c", title = "a b Tekst", tags = listOf("a", "b", "c")).excerptMarkdown)
    }

    @Test
    fun anExcerptThatDivergesFromTheContentIsNeverHalfRestored() {
        assertEquals("a x Tekst", card("#a #b Tekst", "a x Tekst", tags = listOf("c")).excerptMarkdown)
        assertEquals("a x Tekst", card("#a #b Tekst", "a x Tekst", tags = listOf("a", "b")).excerptMarkdown)
    }

    @Test
    fun anExcerptThatEndsInsideTheRunIsRestoredWholeOrStrippedWhole() {
        assertEquals("#a #b", card("#a #b #c #d Tekst", "a b", tags = listOf("x")).excerptMarkdown)
    }

    @Test
    fun aTitleTheAuthorWroteIsLeftAloneAndTheTextLosesTheRun() {
        val card = card("#a #b tekst", "a b tekst", title = "Mój tytuł", tags = listOf("a", "b"), type = PostType.Link)
        assertEquals("Mój tytuł", card.title)
        assertEquals("tekst", card.excerptMarkdown)
    }

    @Test
    fun aGeneratedTitleThatIsNotTheTextLosesTheRunToo() {
        val card = card("#a #b Tekst", "a b Tekst", title = "a b Całkiem inny tytuł", tags = listOf("a", "b"))
        assertEquals("Całkiem inny tytuł", card.title)
    }

    @Test
    fun theOpenPostIsShownAsTheAuthorWroteIt() {
        val post = testPost(
            title = "a b Tekst", excerpt = "a b Tekst", content = "#a #b Tekst", tags = listOf("a", "b"),
        )
        val detail = post.toPostDetailUi(TestNow, warsaw, TestFeedStrings)
        assertEquals("#a #b Tekst", detail.contentMarkdown)
        assertEquals("", detail.title)
    }
}
