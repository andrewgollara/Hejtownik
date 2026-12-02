package pl.hejtownik.android.feed

import pl.hejtownik.android.detail.toPostDetailUi
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class LeadingHashtagTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val rest = "Skoro benzyniaki dostają mandaty za włączony podczas odmrazania samochodu silnik, to co dostaną elektryki za używanie AC na postoju ?"

    private fun post(content: String, excerpt: String, title: String = excerpt.take(60) + "…") =
        testPost(title = title, excerpt = excerpt, content = content, tags = listOf("przemyslenia", "autaelektryczne"))

    private fun card(content: String, excerpt: String, title: String = excerpt.take(60) + "…") =
        post(content, excerpt, title).toFeedItem(TestNow, warsaw, TestFeedStrings).card

    @Test
    fun theFirstHashtagKeepsItsHashInTheTitleAndTheExcerpt() {
        val shown = "autaelektryczne #przemyslenia $rest"
        val title = "autaelektryczne #przemyslenia Skoro benzyniaki dostają mandaty za włączony…"
        val card = card("#autaelektryczne #przemyslenia $rest", shown, title)
        assertEquals("", card.title, "the generated title repeats the text and is dropped")
        assertEquals("#autaelektryczne #przemyslenia $rest", card.excerptMarkdown)
    }

    @Test
    fun aTitleThatStaysAlsoKeepsTheHash() {
        val card = card("#autaelektryczne Coś zupełnie innego", "autaelektryczne Coś zupełnie innego", "autaelektryczne Inny tytuł")
        assertEquals("#autaelektryczne Coś zupełnie innego", card.excerptMarkdown)
        assertEquals("#autaelektryczne Inny tytuł", card.title.takeIf { it.startsWith("#") } ?: card.title.let { "#$it" }.takeIf { false } ?: card.title)
    }

    @Test
    fun aTagThatIsOnlyALineKeepsItsHash() {
        assertEquals("#autaelektryczne", card("#autaelektryczne", "autaelektryczne", "autaelektryczne").excerptMarkdown)
    }

    @Test
    fun theHashIsRestoredFromEscapedAndLinkedContentToo() {
        assertEquals("#kawa i ciastko", card("\\#kawa i ciastko", "kawa i ciastko", "kawa i ciastko").excerptMarkdown)
        assertEquals("#kawa i ciastko", card("[#kawa](/tag/kawa) i ciastko", "kawa i ciastko", "kawa i ciastko").excerptMarkdown)
    }

    @Test
    fun anExcerptThatAlreadyHasTheHashIsLeftAlone() {
        assertEquals("#kawa i ciastko", card("#kawa i ciastko", "#kawa i ciastko", "#kawa i ciastko").excerptMarkdown)
    }

    @Test
    fun aTagAfterAnEmojiOrInTheMiddleIsUntouched() {
        assertEquals("🚗 #auta są fajne", card("🚗 #auta są fajne", "🚗 #auta są fajne", "🚗 #auta są fajne").excerptMarkdown)
        assertEquals("Ale #auta są fajne", card("Ale #auta są fajne", "Ale #auta są fajne", "Ale #auta są fajne").excerptMarkdown)
    }

    @Test
    fun aHeadingWithASpaceIsNoHashtag() {
        assertEquals("Naglowek tekst", card("# Naglowek tekst", "Naglowek tekst", "Naglowek tekst").excerptMarkdown)
    }

    @Test
    fun aLoneHashAndADoubleHashAreNoHashtag() {
        assertEquals("tag tekst", card("##tag tekst", "tag tekst", "tag tekst").excerptMarkdown)
        assertEquals("tekst", card("# tekst", "tekst", "tekst").excerptMarkdown)
        assertEquals("1 miejsce", card("#1 miejsce", "1 miejsce", "1 miejsce").excerptMarkdown)
    }

    @Test
    fun theContentMustReallyStartWithTheWordOfTheExcerpt() {
        assertEquals("kawa jest dobra", card("#herbata kawa jest dobra", "kawa jest dobra", "kawa jest dobra").excerptMarkdown)
    }

    @Test
    fun theSnippetAndThePostScreenAgree() {
        val p = post("#autaelektryczne #przemyslenia $rest", "autaelektryczne #przemyslenia $rest", "autaelektryczne #przemyslenia Skoro benzyniaki dostają mandaty za włączony…")
        val detail = p.toPostDetailUi(TestNow, warsaw, TestFeedStrings)
        assertEquals("#autaelektryczne #przemyslenia Skoro benzyniaki dostają mandaty za włączony…", detail.title, "a title the post screen shows keeps the hash too")
        assertEquals("#autaelektryczne #przemyslenia $rest", detail.contentMarkdown)
    }
}
