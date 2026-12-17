package pl.hejtownik.core.words

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WordsPropertyTest {

    private val dirty = SensitiveWords.Category.entries.flatMap { SensitiveWords.words(it) }

    private fun noisyProfile(random: Random, topic: List<String>): WordProfile {
        val builder = WordProfileBuilder(WordTokenizer())
        repeat(6) {
            val words = (1..60).map { if (random.nextInt(100) < 25) dirty.random(random) else topic.random(random) }
            builder.addDocument(words.joinToString(" ") + ".", tags = if (random.nextInt(10) == 0) listOf("polityka") else listOf(topic.random(random)))
        }
        return builder.build(64, 2)
    }

    @Test
    fun overGeneratedCorporaStoredStemsAreRepeatedAndNotDeniedAndNoChipIsDeniedOrBelowTheFloor() {
        val topics = listOf(Corpus.sport, Corpus.kuchnia, Corpus.technika, Corpus.ogrod)
        for (seed in 1..8) {
            val random = Random(seed)
            val size = if (seed % 2 == 0) 12 else 40
            val viewer = noisyProfile(random, Corpus.sport + Corpus.common)
            val others = List(size) { noisyProfile(random, topics[random.nextInt(topics.size)] + Corpus.common) }
            val pool = WordPool(viewer, others)
            for (profile in others + viewer) {
                for (stem in profile.stems.keys) assertFalse(SensitiveWords.isDenied(stem), "denied stem $stem kept")
                val stored = pool.forStorage(profile.stems)
                for (stem in stored.keys) assertFalse(SensitiveWords.isDenied(stem))
                assertTrue(stored.size <= WordPool.STORED_STEMS)
                assertTrue(stored.values.all { it.count >= 2 }, "a stored stem is a repeated word")
            }
            for (other in others) {
                val match = WordSimilarity.compare("x", viewer, other, pool) ?: continue
                if (pool.size < WordPool.CHIPS_MIN_POOL) assertTrue(match.chips.isEmpty(), "chips with a pool of ${pool.size}")
                for (chip in match.chips) {
                    val stem = LightStemmer.stem(WordFolding.fold(chip))
                    assertFalse(SensitiveWords.isDenied(stem) || SensitiveWords.isDenied(WordFolding.fold(chip)), "denied chip $chip")
                    assertTrue(pool.passesFloor(stem), "chip $chip below the floor")
                }
            }
        }
    }
}
