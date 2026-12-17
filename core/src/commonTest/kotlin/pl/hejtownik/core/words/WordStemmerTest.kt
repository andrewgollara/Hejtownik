package pl.hejtownik.core.words

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WordStemmerTest {

    @Test
    fun theTableOfStems() {
        val table = mapOf(
            "samochodzie" to "samoch", "samochody" to "samoch", "samochod" to "samoch",
            "kota" to "kota", "koty" to "koty", "kot" to "kot",
            "pieska" to "piesk", "rower" to "rower", "rowery" to "rower", "zazolcone" to "zazolc",
        )
        for ((word, stem) in table) assertEquals(stem, LightStemmer.stem(word), word)
    }

    @Test
    fun foldingMapsTheNinePolishLettersAndNothingElse() {
        assertEquals("acelnoszz", WordFolding.fold("ąćęłńóśźż"))
        assertEquals("acelnoszz", WordFolding.fold("ĄĆĘŁŃÓŚŹŻ"))
        assertEquals("abc123", WordFolding.fold("AbC123"))
    }

    @Test
    fun stopWordsAreFoldedAndSizeable() {
        assertTrue(PolishStopWords.size >= 170)
        assertTrue(PolishStopWords.isStopWord("jest"))
        assertTrue(PolishStopWords.isStopWord("hejto"))
        assertTrue(PolishStopWords.isStopWord("xd"))
        assertTrue(PolishStopWords.isStopWord("zeby"))
        assertFalse(PolishStopWords.isStopWord("rower"))
    }
}
