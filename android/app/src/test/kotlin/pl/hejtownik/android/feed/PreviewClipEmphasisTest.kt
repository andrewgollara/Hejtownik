package pl.hejtownik.android.feed

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PreviewClipEmphasisTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")


    private val boldPost =
        "**Owca nigdy nie zrozumie algebry, a mimo tego nikt nie wyciąga z tego wniosku, że algebra nie istnieje. " +
            "Brak zrozumienia po stronie owcy nic nie mówi o świecie, mówi tylko o owcy. Dlaczego więc człowiek tak często zakłada, " +
            "że jeżeli nauka nie potwierdza jakiejś rzeczy, to tej rzeczy nie ma, zamiast przyznać, że to jego narzędzia i jego umysł " +
            "mogą być zbyt skromne na całość rzeczywistości?**"

    private fun count(text: String, part: String) = text.windowed(part.length).count { it == part }

    @Test
    fun theFixtureIsTheLengthOfThePost() {
        assertEquals(394, boldPost.length)
    }

    @Test
    fun aBoldParagraphCutInsideTheBoldTextIsClosedBeforeTheEllipsis() {
        val clipped = clipExcerpt(boldPost)
        assertTrue(clipped.startsWith("**Owca nigdy"), clipped)
        assertTrue(clipped.endsWith("**…"), clipped)
        assertEquals(2, count(clipped, "**"), clipped)
        assertTrue(clipped.length <= EXCERPT_MAX_CHARS + 1, "was ${clipped.length}")
    }

    @Test
    fun theCardOfTheBoldPostHasNoStrayMarks() {
        val card = testPost(title = "Owca", excerpt = boldPost.replace("**", ""), content = "$boldPost\n\n[#nauka](/tag/nauka)")
            .toFeedItem(TestNow, warsaw, TestFeedStrings, false).card
        assertEquals(2, count(card.excerptMarkdown, "**"), card.excerptMarkdown)
        assertTrue(card.excerptMarkdown.endsWith("**…"), card.excerptMarkdown)
    }

    @Test
    fun everyCutOfTheBoldPostIsBalanced() {
        for (max in 60..390) {
            val clipped = clipPreview(boldPost, max)
            assertTrue(count(clipped, "**") % 2 == 0, "$max: $clipped")
            assertFalse(clipped.contains("***"), "$max: $clipped")
            assertTrue(clipped.length <= max + 1, "$max: was ${clipped.length}")
        }
    }

    @Test
    fun italicsAreClosed() {
        val star = clipPreview("Ala *" + "kot pies ".repeat(30) + "koniec* i dalej", 60)
        assertTrue(star.endsWith("*…") && !star.endsWith("**…"), star)
        assertEquals(2, count(star, "*"), star)
        val underscore = clipPreview("Ala _" + "kot pies ".repeat(30) + "koniec_ i dalej", 60)
        assertTrue(underscore.endsWith("_…"), underscore)
        assertEquals(2, count(underscore, "_"), underscore)
    }

    @Test
    fun strikeThroughIsClosedInBothSpellings() {
        val double = clipPreview("Ala ~~" + "kot pies ".repeat(30) + "koniec~~ i dalej", 60)
        assertTrue(double.endsWith("~~…"), double)
        assertEquals(2, count(double, "~~"), double)
        val single = clipPreview("Ala ~" + "kot pies ".repeat(30) + "koniec~ i dalej", 60)
        assertTrue(single.endsWith("~…") && !single.endsWith("~~…"), single)
    }

    @Test
    fun aSpoilerIsClosed() {
        val clipped = clipPreview("Ala ||" + "kot pies ".repeat(30) + "koniec|| i dalej", 60)
        assertTrue(clipped.endsWith("||…"), clipped)
        assertEquals(2, count(clipped, "||"), clipped)
    }

    @Test
    fun nestedMarksAreClosedInnerFirst() {
        val clipped = clipPreview("**gruby *pochyły " + "kot pies ".repeat(30) + "koniec* i dalej**", 70)
        assertTrue(clipped.endsWith("***…"), clipped)
        assertTrue(clipped.indexOf("*pochyły") > 0, clipped)
        val both = clipPreview("***" + "kot pies ".repeat(30) + "koniec*** i dalej", 60)
        assertTrue(both.endsWith("***…"), both)
        assertTrue(both.startsWith("***kot"), both)
    }

    @Test
    fun aMarkCutRightAfterItsOpeningIsDropped() {
        val text = "Pierwsze zdanie jest takie. **" + "x".repeat(10) + " " + "kot pies ".repeat(20) + "**"
        val clipped = clipPreview(text, "Pierwsze zdanie jest takie. **".length)
        assertEquals("Pierwsze zdanie jest takie.…", clipped)
    }

    @Test
    fun aCutBetweenTheTwoStarsOfTheClosingMarkNeverSplitsIt() {
        val text = "**" + "a".repeat(20) + "** i reszta tekstu jest dluzsza"
        val between = 2 + 20 + 1
        val clipped = clipPreview(text, between)
        assertEquals(0, count(clipped.replace("**", ""), "*"), clipped)
        assertTrue(clipped.endsWith("**…"), clipped)
        val exact = clipPreview(text, 24)
        assertEquals("**" + "a".repeat(20) + "**…", exact)
    }

    @Test
    fun aStarThatNeverClosesStaysAsWritten() {
        val text = "5 * 3 to nie emfaza, *gwiazdka bez konca " + "kot pies ".repeat(30)
        val clipped = clipPreview(text, 80)
        assertEquals(1 + 1, count(clipped, "*"), clipped)
        assertTrue(clipped.endsWith("…") && !clipped.endsWith("*…"), clipped)
    }

    @Test
    fun aSnakeCaseNameIsNotEmphasis() {
        val text = "zmienna_jakas_nazwa_ " + "kot pies ".repeat(30)
        assertEquals(clipPreview(text, 60), clipPreview(text, 60).also { assertFalse(it.endsWith("_…"), it) })
    }

    @Test
    fun emphasisThatIsClosedInsideTheCutIsLeftAlone() {
        val text = "**gruby** i *pochyły* oraz " + "kot pies ".repeat(30)
        val clipped = clipPreview(text, 80)
        assertTrue(clipped.startsWith("**gruby** i *pochyły* oraz kot"), clipped)
        assertEquals(6, count(clipped, "*"), clipped)
        assertFalse(clipped.endsWith("*…"), clipped)
    }

    @Test
    fun marksOfAnEarlierParagraphDoNotLeakIntoALaterOne() {
        val text = "**gruby**\n\nDrugi akapit " + "kot pies ".repeat(30)
        val clipped = clipPreview(text, 60)
        assertEquals(4, count(clipped, "*"), clipped)
        assertFalse(clipped.endsWith("*…"), clipped)
    }

    @Test
    fun aBoldParagraphCutByTheLineLimitIsClosed() {
        val text = "**" + (1..12).joinToString("\n") { "linia $it" } + "**"
        val clipped = clipPreview(text, 280)
        assertEquals(8, clipped.lines().size)
        assertTrue(clipped.endsWith("linia 8**…"), clipped)
    }

    @Test
    fun aBoldLinkAndAHashtagInsideBoldStayWhole() {
        val text = "**" + "kot pies ".repeat(12) + "[#kot](/tag/kot) i #hashtag " + "kot pies ".repeat(30) + "koniec**"
        for (max in 100..140) {
            val clipped = clipPreview(text, max)
            assertTrue(clipped.endsWith("**…"), "$max: $clipped")
            assertEquals(2, count(clipped, "**"), "$max: $clipped")
            assertFalse(Regex("""\[[^\]]*\*\*…$""").containsMatchIn(clipped), "$max: $clipped")
        }
    }

    @Test
    fun plainTextIsNotGivenClosingMarks() {
        val text = "Ala *" + "kot pies ".repeat(30) + "koniec* i dalej"
        val clipped = clipExcerpt(text, max = 60, markdown = false)
        assertEquals(1, count(clipped, "*"), clipped)
        assertTrue(clipped.endsWith("…") && !clipped.endsWith("*…"), clipped)
    }

    @Test
    fun aTextWithoutMarksIsCutAsBefore() {
        assertEquals("Ala ma kota i…", clipExcerpt("Ala ma kota i psa oraz kanarka", max = 15))
        assertEquals("a".repeat(50) + "…", clipExcerpt("a".repeat(200), max = 50))
    }
}
