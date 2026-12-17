package pl.hejtownik.core.words

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WordSimilarityTest {

    private fun profile(vararg entries: Pair<String, Int>, tokens: Int = 200) =
        WordProfile(entries.associate { (stem, count) -> stem to StemCount(count, stem) }, tokens, 5)

    private fun pool(viewer: WordProfile, others: List<WordProfile>) = WordPool(viewer, others)

    @Test
    fun aSmallPoolWeighsEveryWordTheSameAndShowsNoChips() {
        val me = profile("rower" to 4, "gitara" to 2, "kawa" to 1)
        val other = profile("rower" to 3, "gitara" to 2, "ogrod" to 5)
        val p = pool(me, listOf(other))
        val match = assertNotNull(WordSimilarity.compare("ala", me, other, p))
        assertEquals(emptyList(), match.chips)
        assertEquals(1.0, p.idf("rower"))
    }

    @Test
    fun theThreeLevelsComeFromTheScoreThresholdsAndTheScoreIsNeverPrinted() {
        val me = profile("aaa" to 3, "bbb" to 3, "ccc" to 3)
        val same = profile("aaa" to 3, "bbb" to 3, "ccc" to 3)
        val partly = profile("aaa" to 3, "bbb" to 3, *Array(12) { "x$it" to 9 })
        val barely = profile("aaa" to 1, "bbb" to 1, *Array(12) { "y$it" to 30 })
        val p = pool(me, listOf(same, partly, barely))
        assertEquals(MatchLevel.Strong, WordSimilarity.compare("a", me, same, p)?.level)
        assertEquals(MatchLevel.Good, WordSimilarity.compare("b", me, partly, p)?.level)
        assertEquals(MatchLevel.Some, WordSimilarity.compare("c", me, barely, p)?.level)
        val text = WordSimilarity.compare("a", me, same, p).toString()
        assertEquals("WordMatch(level=Strong, chips=0)", text)
    }

    @Test
    fun fewerThanTwoSharedStemsOrATinyScoreIsNotShown() {
        val me = profile("aaa" to 3, "bbb" to 3)
        assertNull(WordSimilarity.compare("a", me, profile("aaa" to 3, "xxx" to 3), pool(me, emptyList())))
        val huge = profile("aaa" to 1, "bbb" to 1, *Array(400) { "w$it" to 50 })
        assertNull(WordSimilarity.compare("b", me, huge, pool(me, emptyList())))
    }

    @Test
    fun chipsNeedTwentyProfilesAndStemsInFiveOfThem() {
        val random = Random(3)
        val me = Corpus.profile(random, Corpus.sport)
        val others = List(25) { Corpus.profile(random, Corpus.sport) }
        val p = pool(me, others)
        val match = assertNotNull(WordSimilarity.compare("x", me, others.first(), p))
        assertTrue(match.chips.size in 2..5, match.chips.toString())
        for (chip in match.chips) assertTrue(p.frequency(LightStemmer.stem(WordFolding.fold(chip))) >= 5)
        val tooSmall = pool(me, others.take(10))
        assertEquals(emptyList(), WordSimilarity.compare("x", me, others.first(), tooSmall)?.chips)
    }

    @Test
    fun aRareWordSharedWithExactlyOneCandidateYieldsNoChipAndIsNotKept() {
        val random = Random(11)
        val rare = "wyjatkowyslad"
        val me = WordProfile(Corpus.profile(random, Corpus.sport).stems + (LightStemmer.stem(rare) to StemCount(3, rare)), 300, 8)
        val bystanders = List(24) { Corpus.profile(random, Corpus.kuchnia) }
        val target = WordProfile(Corpus.profile(random, Corpus.sport).stems + (LightStemmer.stem(rare) to StemCount(4, rare)), 300, 8)
        val p = pool(me, bystanders + target)
        val match = WordSimilarity.compare("target", me, target, p)
        assertFalse(match?.chips.orEmpty().contains(rare))
        assertFalse(p.passesFloor(LightStemmer.stem(rare)))
    }

    @Test
    fun theMinimumTextRules() {
        assertTrue(WordSimilarity.viewerHasEnoughText(profile(*Array(25) { "s$it" to 2 }, tokens = 120)))
        assertFalse(WordSimilarity.viewerHasEnoughText(profile(*Array(25) { "s$it" to 2 }, tokens = 119)))
        assertFalse(WordSimilarity.viewerHasEnoughText(profile(*Array(24) { "s$it" to 2 }, tokens = 500)))
        assertTrue(WordSimilarity.candidateHasEnoughText(profile(*Array(15) { "s$it" to 2 }, tokens = 60)))
        assertFalse(WordSimilarity.candidateHasEnoughText(profile(*Array(14) { "s$it" to 2 }, tokens = 60)))
        assertFalse(WordSimilarity.candidateHasEnoughText(profile(*Array(15) { "s$it" to 2 }, tokens = 59)))
    }

    @Test
    fun rankingGoldenForThreeSyntheticProfiles() {
        val random = Random(21)
        val me = Corpus.profile(random, Corpus.sport + Corpus.technika.take(2))
        val sporty = Corpus.profile(random, Corpus.sport)
        val techie = Corpus.profile(random, Corpus.technika)
        val cook = Corpus.profile(random, Corpus.kuchnia)
        val p = pool(me, listOf(sporty, techie, cook))
        val matches = listOf("sporty" to sporty, "techie" to techie, "cook" to cook).mapNotNull { (id, c) -> WordSimilarity.compare(id, me, c, p) }
        val order = DeckRanker.order(matches, emptyList()).map { it.id }
        assertEquals("sporty", order.first())
        assertFalse("cook" in order.take(1))
        for (m in matches) assertFalse(m.toString().contains('.'), m.toString())
    }

    @Test
    fun anEmptyViewerMatchesNobodyAndNothingIsNaN() {
        val me = WordProfile.Empty
        val other = profile("rower" to 3, "gitara" to 2)
        assertNull(WordSimilarity.compare("x", me, other, pool(me, listOf(other))))
        assertEquals(0.0, WordSimilarity.sampleScore(me, other, pool(me, listOf(other))))
    }

    @Test
    fun theViewerIsNotOneOfTheFiveHoldersTheFloorNeeds() {
        val me = profile("rower" to 3)
        val four = List(4) { profile("rower" to 2) }
        assertFalse(pool(me, four).passesFloor("rower"))
        assertTrue(pool(me, four + profile("rower" to 2)).passesFloor("rower"))
    }

    @Test
    fun polishLettersAndDecomposedLettersMeetInTheSameStemEndToEnd() {
        val tokenizer = WordTokenizer()
        val composed = WordProfileBuilder(tokenizer).also { it.addDocument("Lubię zażółcone rowerów. Rowerów lubię zażółcone.") }.build(10, 1)
        val decomposed = WordProfileBuilder(tokenizer).also { it.addDocument("Lubie\u0328 zaz\u0307o\u0301łcone rowero\u0301w. Rowero\u0301w lubie\u0328 zaz\u0307o\u0301łcone.") }.build(10, 1)
        assertEquals(composed.stems.keys, decomposed.stems.keys)
        assertTrue(LightStemmer.stem("rowerow") in composed.stems)
    }
}
