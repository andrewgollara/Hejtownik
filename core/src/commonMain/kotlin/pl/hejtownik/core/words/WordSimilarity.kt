package pl.hejtownik.core.words

import kotlin.math.ln
import kotlin.math.sqrt

enum class MatchLevel { Strong, Good, Some }

class WordMatch internal constructor(
    val id: String,
    internal val score: Double,
    val level: MatchLevel?,
    val chips: List<String>,
    internal val topStems: List<String>,
) {
    override fun toString(): String = "WordMatch(level=$level, chips=${chips.size})"
}

class WordPool(viewer: WordProfile, candidates: Collection<WordProfile>) {
    val size: Int = 1 + candidates.size
    private val df = HashMap<String, Int>()
    private val holders = HashMap<String, Int>()

    init {
        for (profile in candidates) for (stem in profile.stems.keys) holders[stem] = (holders[stem] ?: 0) + 1
        df.putAll(holders)
        for (stem in viewer.stems.keys) df[stem] = (df[stem] ?: 0) + 1
    }

    fun frequency(stem: String): Int = df[stem] ?: 0

    fun idf(stem: String): Double = if (size < IDF_MIN_POOL) 1.0 else ln((size + 1.0) / (frequency(stem) + 1.0)) + 1.0

    fun passesFloor(stem: String): Boolean = (holders[stem] ?: 0) >= K_FLOOR

    fun showable(stem: String): Boolean = size >= CHIPS_MIN_POOL && passesFloor(stem)

    fun forStorage(stems: Map<String, StemCount>): Map<String, StemCount> =
        stems.entries.filter { !SensitiveWords.isDenied(it.key) }.sortedWith(compareByDescending<Map.Entry<String, StemCount>> { it.value.count }.thenBy { it.key })
            .take(STORED_STEMS).associate { it.key to it.value }

    companion object {
        const val IDF_MIN_POOL = 20
        const val CHIPS_MIN_POOL = 20
        const val K_FLOOR = 5
        const val STORED_STEMS = 64
    }
}

object WordSimilarity {
    const val MIN_SHARED = 2
    const val MIN_SCORE = 0.02
    const val STRONG = 0.25
    const val GOOD = 0.12
    const val MAX_CHIPS = 5
    private const val TOP_STEMS = 3

    const val VIEWER_MIN_TOKENS = 120
    const val VIEWER_MIN_STEMS = 25
    const val CANDIDATE_MIN_TOKENS = 60
    const val CANDIDATE_MIN_STEMS = 15

    fun viewerHasEnoughText(profile: WordProfile): Boolean = profile.tokenTotal >= VIEWER_MIN_TOKENS && profile.stems.size >= VIEWER_MIN_STEMS

    fun candidateHasEnoughText(profile: WordProfile): Boolean =
        profile.tokenTotal >= CANDIDATE_MIN_TOKENS && profile.stems.size >= CANDIDATE_MIN_STEMS

    fun compare(id: String, viewer: WordProfile, candidate: WordProfile, pool: WordPool): WordMatch? {
        val shared = candidate.stems.keys.filter { it in viewer.stems }
        if (shared.size < MIN_SHARED) return null
        val dot = HashMap<String, Double>()
        var dotSum = 0.0
        for (stem in shared) {
            val product = weight(viewer.stems.getValue(stem).count, pool.idf(stem)) * weight(candidate.stems.getValue(stem).count, pool.idf(stem))
            dot[stem] = product
            dotSum += product
        }
        val score = dotSum / (norm(viewer, pool) * norm(candidate, pool))
        if (score.isNaN() || score < MIN_SCORE) return null
        val ranked = shared.sortedWith(compareByDescending<String> { dot.getValue(it) }.thenBy { it })
        val eligible = ranked.filter { pool.showable(it) }
        val chips = if (eligible.size >= MIN_SHARED) {
            eligible.take(MAX_CHIPS).map { DisplayText.sanitize(viewer.stems.getValue(it).surface, DisplayText.CHIP_MAX) }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }
        val level = when {
            score >= STRONG -> MatchLevel.Strong
            score >= GOOD -> MatchLevel.Good
            else -> MatchLevel.Some
        }
        return WordMatch(id, score, level, chips, ranked.take(TOP_STEMS))
    }

    internal fun sampleScore(viewer: WordProfile, sample: WordProfile, pool: WordPool): Double {
        var dotSum = 0.0
        for ((stem, mine) in sample.stems) {
            val theirs = viewer.stems[stem] ?: continue
            dotSum += weight(mine.count, pool.idf(stem)) * weight(theirs.count, pool.idf(stem))
        }
        val score = dotSum / (norm(viewer, pool) * norm(sample, pool))
        return if (score.isNaN()) 0.0 else score
    }

    private fun weight(count: Int, idf: Double): Double = (1.0 + ln(count.toDouble())) * idf

    private fun norm(profile: WordProfile, pool: WordPool): Double {
        var sum = 0.0
        for ((stem, entry) in profile.stems) {
            val w = weight(entry.count, pool.idf(stem))
            sum += w * w
        }
        return sqrt(sum)
    }
}
