package pl.hejtownik.android.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchSnippetTest {

    private fun marked(text: String, query: String): List<String> = highlightRanges(text, query).map { text.substring(it) }

    @Test
    fun aTermIsFoundWhateverItsCase() {
        assertEquals(listOf("Kot"), marked("Kot na dachu", "kot"))
        assertEquals(listOf("kot", "KOT"), marked("kot i KOT", "Kot"))
    }

    @Test
    fun polishLettersMatchInAnyCase() {
        assertEquals(listOf("Żółć"), marked("Żółć w szklance", "żółć"))
        assertEquals(listOf("łódź"), marked("jedzie łódź", "ŁÓDŹ"))
    }

    @Test
    fun everyWordOfTheQueryIsMarked() {
        assertEquals(listOf("stary", "rower"), marked("Mam stary rower", "rower stary"))
    }

    @Test
    fun overlappingAndTouchingHitsBecomeOneRange() {
        assertEquals(listOf("kotek"), marked("kotek", "kot kotek"))
        assertEquals(listOf("kotka"), marked("kotka", "kot tka"))
    }

    @Test
    fun aBlankQueryOrNoHitMarksNothing() {
        assertEquals(emptyList(), highlightRanges("kot", ""))
        assertEquals(emptyList(), highlightRanges("kot", "   "))
        assertEquals(emptyList(), highlightRanges("pies", "kot"))
        assertEquals(emptyList(), highlightRanges("", "kot"))
    }

    @Test
    fun rangesAreSortedAndNeverOverlap() {
        val ranges = highlightRanges("kot pies kot", "pies kot")
        assertEquals(ranges.sortedBy { it.first }, ranges)
        for ((a, b) in ranges.zipWithNext()) assertTrue(a.last < b.first, "$a and $b overlap")
    }

    @Test
    fun aQueryWithRegexCharactersIsPlainText() {
        assertEquals(listOf("c++"), marked("lubię c++ i javę", "c++"))
        assertEquals(listOf("(1)"), marked("punkt (1)", "(1)"))
    }

    @Test
    fun aShortTextIsKeptWhole() {
        assertEquals("Krótki tekst", snippetAround("Krótki tekst", "tekst", maxChars = 40))
    }

    @Test
    fun aLongTextIsCutAroundTheFirstHitWithEllipses() {
        val text = "a".repeat(100) + " szukane słowo " + "b".repeat(100)
        val snippet = snippetAround(text, "szukane", maxChars = 60)
        assertTrue(snippet.startsWith("…") && snippet.endsWith("…"), snippet)
        assertTrue("szukane" in snippet)
        assertTrue(snippet.length <= 62, "at most the budget plus the two ellipses: ${snippet.length}")
    }

    @Test
    fun aLongTextWithoutAHitIsCutAtTheStart() {
        val snippet = snippetAround("x".repeat(200), "kot", maxChars = 50)
        assertTrue(snippet.endsWith("…") && !snippet.startsWith("…"))
        assertTrue(snippet.length <= 51)
    }

    @Test
    fun aHitNearTheStartDoesNotGetALeadingEllipsis() {
        val snippet = snippetAround("kot " + "x".repeat(200), "kot", maxChars = 50)
        assertTrue(!snippet.startsWith("…") && snippet.startsWith("kot"))
    }

    @Test
    fun markdownIsReducedToTheWordsThePersonReads() {
        assertEquals("Zobacz kasia i **nic**".replace("**", ""), plainExcerpt("Zobacz [kasia](/uzytkownik/kasia) i **nic**"))
        assertEquals("Linia jeden Linia dwa", plainExcerpt("Linia jeden\n\nLinia   dwa"))
        assertEquals("tytuł kod", plainExcerpt("# tytuł `kod`"))
    }

    @Test
    fun anImageKeepsItsDescriptionAndLosesItsMarkdown() {
        assertEquals("kot na dachu", plainExcerpt("![kot na dachu](https://example.com/a.png)"))
    }

    @Test
    fun aLinkWhoseAddressHasParenthesesLeavesNoStrayBracket() {
        assertEquals("Wikipedia", plainExcerpt("[Wikipedia](https://pl.wikipedia.org/wiki/Kot_(zwierz\u0119))"))
    }

    @Test
    fun htmlEntitiesAreDecodedLikeOnTheCard() {
        assertEquals("Tom & Jerry", plainExcerpt("Tom &amp; Jerry"))
    }
}
