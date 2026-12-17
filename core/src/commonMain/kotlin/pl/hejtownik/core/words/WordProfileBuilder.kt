package pl.hejtownik.core.words

import kotlin.math.roundToInt

class WordProfileBuilder(
    private val tokenizer: WordTokenizer,
    private val stemmer: WordStemmer = LightStemmer,
    excludedStems: Collection<String> = emptyList(),
    private val maxChars: Int = MAX_PERSON_CHARS,
) {
    private val excluded: Set<String> = excludedStems.mapTo(HashSet()) { WordFolding.fold(it) }
    private val docs = ArrayList<Map<String, Int>>()
    private val surfaces = HashMap<String, HashMap<String, Int>>()
    private var tokens = 0
    private var chars = 0

    fun addDocument(text: String, tags: List<String> = emptyList(), flagged: Boolean = false, perStemCap: Int = PER_STEM_CAP): Boolean {
        if (flagged || tags.any { SensitiveTags.isSensitive(it) }) return false
        if (chars >= maxChars) return false
        val body = text.take(MAX_DOC_CHARS)
        chars += body.length
        val counts = HashMap<String, Int>()
        val seen = HashMap<String, Int>()
        for (token in tokenizer.tokens(body)) {
            val stem = usableStem(token.folded) ?: continue
            tokens++
            val n = (seen[stem] ?: 0) + 1
            seen[stem] = n
            if (n <= perStemCap) counts[stem] = n
            remember(stem, token.surface)
        }
        addTagCounts(counts, tags, TAG_WEIGHT)
        if (counts.isEmpty()) return false
        docs += counts
        return true
    }

    fun addTags(tags: List<String>, weight: Int) {
        val counts = HashMap<String, Int>()
        addTagCounts(counts, tags.filterNot { SensitiveTags.isSensitive(it) }, weight)
        if (counts.isNotEmpty()) docs += counts
    }

    private fun addTagCounts(counts: MutableMap<String, Int>, tags: List<String>, weight: Int) {
        for (tag in tags) {
            val name = tag.trim().removePrefix("#")
            val folded = WordFolding.fold(name)
            if (folded.length < MIN_TAG || name.any { !it.isLetterOrDigit() && it != '_' }) continue
            val stem = usableStem(folded, checkStop = false) ?: continue
            counts[stem] = (counts[stem] ?: 0) + weight
            remember(stem, name.lowercase())
        }
    }

    private fun usableStem(folded: String, checkStop: Boolean = true): String? {
        if (checkStop && PolishStopWords.isStopWord(folded)) return null
        if (SensitiveWords.isDenied(folded)) return null
        val stem = stemmer.stem(folded)
        if (stem.length < MIN_TAG || SensitiveWords.isDenied(stem) || stem in excluded || folded in excluded) return null
        return stem
    }

    private fun remember(stem: String, surface: String) {
        val forms = surfaces.getOrPut(stem) { HashMap() }
        forms[surface] = (forms[surface] ?: 0) + 1
    }

    fun build(maxStems: Int, minCount: Int = 1, singleDocShare: Double? = null): WordProfile {
        val merged = HashMap<String, Int>()
        val total = docs.sumOf { it.values.sum() }
        for (doc in docs) {
            val size = doc.values.sum()
            val allowance = if (singleDocShare != null && docs.size >= MIN_DOCS_FOR_SHARE) {
                (singleDocShare / (1.0 - singleDocShare) * (total - size)).roundToInt().coerceAtLeast(1)
            } else {
                Int.MAX_VALUE
            }
            var left = allowance
            val ordered = if (size > allowance) doc.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }) else doc.entries
            for ((stem, count) in ordered) {
                if (left <= 0) break
                val taken = minOf(count, left)
                left -= taken
                merged[stem] = (merged[stem] ?: 0) + taken
            }
        }
        val kept = merged.entries
            .filter { it.value >= minCount }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(maxStems)
        val stems = LinkedHashMap<String, StemCount>()
        for ((stem, count) in kept) stems[stem] = StemCount(count, bestSurface(stem))
        return WordProfile(stems, tokens, docs.size)
    }

    private fun bestSurface(stem: String): String {
        val forms = surfaces[stem] ?: return stem
        return forms.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).first().key
    }

    companion object {
        const val PER_STEM_CAP = 3
        const val TAG_WEIGHT = 2
        const val MAX_DOC_CHARS = 3_000
        const val MAX_PERSON_CHARS = 30_000
        const val VIEWER_STEMS = 128
        const val CANDIDATE_STEMS = 64
        const val CANDIDATE_MIN_COUNT = 2
        const val VIEWER_DOC_SHARE = 0.25
        private const val MIN_TAG = 3
        private const val MIN_DOCS_FOR_SHARE = 4
    }
}
