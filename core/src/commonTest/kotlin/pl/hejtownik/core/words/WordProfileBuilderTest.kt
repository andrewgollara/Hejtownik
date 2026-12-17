package pl.hejtownik.core.words

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WordProfileBuilderTest {

    private fun builder(names: List<String> = emptyList(), excluded: List<String> = emptyList()) =
        WordProfileBuilder(WordTokenizer(names), excludedStems = excluded)

    @Test
    fun aStemCountsAtMostThreeTimesPerDocument() {
        val b = builder()
        b.addDocument("rower rower rower rower rower rower gitara")
        val profile = b.build(10)
        assertEquals(3, profile.stems.getValue("rower").count)
        assertEquals(1, profile.stems.getValue("gitar").count)
        assertEquals(7, profile.tokenTotal)
    }

    @Test
    fun aTagCountsTwoMorePerDocumentAndMergesWithTheWord() {
        val b = builder()
        b.addDocument("kotlin rower", tags = listOf("#kotlin", "gitara"))
        val profile = b.build(10)
        assertEquals(3, profile.stems.getValue("kotlin").count)
        assertEquals(2, profile.stems.getValue("gitar").count)
    }

    @Test
    fun stopWordsDeniedWordsExcludedWordsAndUsernamesNeverCount() {
        val b = builder(names = listOf("zbyszek"), excluded = listOf("Rower"))
        b.addDocument("jest bardzo dobrze depresja kościół kurwa rower zbyszek herbata herbata")
        val profile = b.build(10)
        assertEquals(setOf("herbat"), profile.stems.keys)
    }

    @Test
    fun flaggedDocumentsAndSensitiveTagsDropTheWholeDocument() {
        val b = builder()
        assertFalse(b.addDocument("rower rower", flagged = true))
        assertFalse(b.addDocument("rower rower", tags = listOf("Polityka")))
        assertFalse(b.addDocument("rower rower", tags = listOf("nsfw", "rower")))
        assertTrue(b.addDocument("herbata", tags = listOf("rower")))
        assertEquals(setOf("herbat", "rower"), b.build(10).stems.keys)
    }

    @Test
    fun theMostFrequentSurfaceFormIsKept() {
        val b = builder()
        b.addDocument("samochodzie samochody samochodzie")
        assertEquals("samochodzie", b.build(10).stems.getValue("samoch").surface)
    }

    @Test
    fun theProfileKeepsTheTopStemsWithAtLeastTheMinimumCount() {
        val b = builder()
        repeat(2) { b.addDocument("alfa alfa beta gamma delta") }
        val profile = b.build(maxStems = 2, minCount = 2)
        assertEquals(listOf("alfa", "beta"), profile.stems.keys.toList())
        assertEquals(2, profile.docCount)
    }

    @Test
    fun oneLongDocumentCannotSupplyMoreThanAboutAQuarterOfTheWords() {
        val random = Random(7)
        val long = (0 until 300).joinToString(" ") { "dlug" + ('a' + it / 26) + ('a' + it % 26) + "q" }
        val capped = builder()
        val uncapped = builder()
        for (b in listOf(capped, uncapped)) {
            b.addDocument(long)
            repeat(5) { b.addDocument(Corpus.text(random, Corpus.sport, 20)) }
        }
        val withCap = capped.build(1000, singleDocShare = 0.25)
        val without = uncapped.build(1000)
        val longTotal = { p: WordProfile -> p.stems.filterKeys { it.startsWith("dlug") }.values.sumOf { it.count } }
        val total = { p: WordProfile -> p.stems.values.sumOf { it.count } }
        assertTrue(longTotal(without).toDouble() / total(without) > 0.6)
        assertTrue(longTotal(withCap).toDouble() / total(withCap) < 0.35, "${longTotal(withCap)} of ${total(withCap)}")
    }

    @Test
    fun aPersonsTextBudgetStopsLongHistories() {
        val b = WordProfileBuilder(WordTokenizer(), maxChars = 1000)
        val text = "rower ".repeat(100)
        var accepted = 0
        repeat(10) { if (b.addDocument(text)) accepted++ }
        assertTrue(accepted in 1..3, "accepted $accepted")
    }

    @Test
    fun theProfilePrintsCountsOnly() {
        val b = builder()
        b.addDocument("herbata gitara")
        val text = b.build(10).toString()
        assertEquals("WordProfile(stems=2, tokens=2, docs=1)", text)
    }
}
