package pl.hejtownik.android.feed

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostTextPreviewTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val bs = "\\"

    private fun card(
        content: String,
        excerpt: String,
        title: String,
    ) = testPost(title = title, excerpt = excerpt, content = content).toFeedItem(TestNow, warsaw, TestFeedStrings, false).card

    private val linkPostContent =
        "https://www.example.pl/informacje/wiadomosci/szefowa-wywiadu-ostrzega-przed-nowa-strategia/f6z6lee,79cfc278\n\n\n" +
            "#wiadomosci #wiadomoscipolska (?) \n\n\"Yyy no ten, wiecej info po 16 ten AI, sztuczna inteligencja ROZUMIESZ??!?!?\" - prof. Kowalski #sztucznainteligencja"
    private val linkPostExcerpt =
        "https://www.example.pl/informacje/wiadomosci/szefowa-wywiadu-ostrzega-przed-nowa-strategia/f6z6lee,79cfc278 wiadomosci #wiadomoscipolska (?) " +
            "\"Yyy no ten, wiecej info po 16 ten AI, sztuczna inteligencja ROZUMIESZ??!?!?\" - prof. Kowalski #sztucznainteligencja"

    @Test
    fun theLinkPostPreviewKeepsTheHashAndTheParagraphs() {
        val shown = card(linkPostContent, linkPostExcerpt, "https://www.example.pl/informacje/wiadomosci/szefowa-wywiadu-ostrz…").excerptMarkdown
        assertTrue("#wiadomosci" in shown, shown)
        assertTrue("\n\n" in shown, shown)
    }

    @Test
    fun aCutNeverLeavesAHalfHashtagOrALoneHash() {
        val text = "słowo ".repeat(44) + "#wiadomoscipolska i dalej"
        for (max in 255..275) {
            val clipped = clipPreview(text, max)
            assertFalse(Regex("""#[\p{L}\p{N}_]*…$""").containsMatchIn(clipped) && !clipped.endsWith(" …"), "$max: $clipped")
            assertFalse("#wiadomoscipolsk…" in clipped || clipped.endsWith("#…"), "$max: $clipped")
        }
    }

    @Test
    fun aCutNeverEntersALinkAnEscapeOrAMention() {
        val text = "a ".repeat(20) + "[#kot](/tag/kot) i @ala_ma oraz C:$bs$bs koniec"
        for (max in 38..70) {
            val clipped = clipPreview(text, max).removeSuffix("…")
            assertFalse(Regex("""\[[^\]]*$""").containsMatchIn(clipped) || Regex("""\]\([^)]*$""").containsMatchIn(clipped), "$max: $clipped")
            assertFalse(clipped.endsWith("@ala_") || clipped.endsWith("@ala") || clipped.endsWith("@"), "$max: $clipped")
            assertFalse((clipped.length - clipped.trimEnd(bs[0]).length) % 2 == 1, "$max: $clipped")
        }
    }

    @Test
    fun aLongLinkAtTheStartIsKeptWhole() {
        val link = "https://example.pl/" + "x".repeat(300)
        assertEquals("$link…", clipPreview("$link i reszta tekstu", 280))
    }

    private val jobPostContent =
        "Powiem wam, że jest kicha z szukaniem roboty. I powiem tak, mam mocne CV.\n\n\n\nOfert pracy jest dużo.$bs\n\nOtóż nie koniecznie... Prawda?$bs\n\n" +
            "Ostatni akapit.\n\n[#it](/tag/it) [#praca](/tag/praca)"

    @Test
    fun theJobPostPreviewKeepsParagraphBreaksAndHasNoTagLine() {
        val shown = card(jobPostContent, "Powiem wam, że jest kicha z szukaniem roboty. I powiem tak, mam mocne CV. Ofert pracy jest dużo.", "Powiem wam, że jest kicha z szukaniem roboty.").excerptMarkdown
        assertTrue(shown.startsWith("I powiem tak") || shown.startsWith("Powiem wam"), shown)
        assertTrue("\n\n" in shown, shown)
        assertFalse("[#it]" in shown, "the card has its own tag line: $shown")
        assertFalse("\n\n\n" in shown, shown)
    }

    @Test
    fun aPreviewKeepsAtMostEightLines() {
        val shown = clipPreview((1..30).joinToString("\n") { "linia $it" }, 280)
        assertEquals(8, shown.lines().size)
        assertTrue(shown.endsWith("…"))
    }

    @Test
    fun theTitleOfTheShortcodePostShowsItsEmoji() {
        val item = card(":zap: Ostatnie 7 dni w AI$bs\n:fr: MISTRAL", ":zap: Ostatnie 7 dni w AI :fr: MISTRAL", ":zap: Ostatnie 7 dni w AI Często mówi się, że Europa…")
        assertTrue(item.title.startsWith("⚡ ") || item.title.isEmpty(), item.title)
        assertFalse(":zap:" in item.title)
    }
}
