package pl.hejtownik.core.words

import kotlin.test.Test
import kotlin.test.assertEquals

class WordTokenizerTest {

    private fun folded(text: String, names: List<String> = emptyList()) = WordTokenizer(names).tokens(text).map { it.folded }

    @Test
    fun splitsOnAnythingThatIsNotALetterOrDigitAndKeepsTheSurfaceForm() {
        val tokens = WordTokenizer().tokens("Lubię zażółcone gęślą-jaźń, rowery!")
        assertEquals(listOf("lubie", "zazolcone", "gesla", "jazn", "rowery"), tokens.map { it.folded })
        assertEquals(listOf("lubię", "zażółcone", "gęślą", "jaźń", "rowery"), tokens.map { it.surface })
    }

    @Test
    fun linksMentionsEmojiCodesAndQuotedLinesAreRemoved() {
        val text = "zobacz https://example.com/strona?x=1 oraz www.przyklad.pl i @ktos_tam oraz :smile: rower\n> cytat wielki rower\nmuzyka \uD83D\uDE00 gitara"
        assertEquals(listOf("zobacz", "oraz", "oraz", "rower", "muzyka", "gitara"), folded(text))
    }

    @Test
    fun digitsShortLongAndLaughterWordsAreDropped() {
        assertEquals(emptyList(), folded("2024 xd haha hehehe xddd " + "a".repeat(31) + " ab to 12"))
        assertEquals(listOf("kot", "12abc3"), folded("kot 12abc3"))
    }

    @Test
    fun aCapitalisedWordInsideASentenceIsAProperNounAndDropped() {
        assertEquals(listOf("wczoraj", "pojechalem", "bylo", "fajnie", "wiosna"), folded("Wczoraj pojechałem Mazury. Było fajnie. Wiosna!"))
    }

    @Test
    fun sentenceInitialCapitalsAreKeptAfterTerminatorsNewLinesAndColons() {
        assertEquals(List(4) { "rower" }, folded("Rower\nRower. Rower: Rower"))
        assertEquals(listOf("lubie"), folded("Lubię Rowery"))
    }

    @Test
    fun aWordEqualToAKnownUsernameIsDropped() {
        assertEquals(listOf("lubie", "rowery"), folded("lubię żółw rowery", listOf("Zolw")))
        assertEquals(emptyList(), folded("żółw", listOf("ZOLW")))
    }

    @Test
    fun aDecomposedDiacriticStaysInsideItsWord() {
        assertEquals(listOf("slonce"), folded("s\u0301lonce"))
    }
}
