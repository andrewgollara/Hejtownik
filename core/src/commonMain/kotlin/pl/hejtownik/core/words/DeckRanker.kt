package pl.hejtownik.core.words

object DeckRanker {
    private const val OVERLAP_PENALTY = 0.15
    private const val EXPLORE_EVERY = 6
    private const val RECENT = 3

    fun next(candidates: List<WordMatch>, lastServed: List<WordMatch>, position: Int): WordMatch? {
        if (candidates.isEmpty()) return null
        if ((position + 1) % EXPLORE_EVERY == 0 && candidates.size > 1) {
            val lowThird = candidates.sortedWith(compareBy<WordMatch> { it.score }.thenBy { it.id }).take(maxOf(1, candidates.size / 3))
            return lowThird.maxWithOrNull(compareBy<WordMatch> { it.score }.thenByDescending { it.id })
        }
        val recent = lastServed.takeLast(RECENT).flatMapTo(HashSet()) { it.topStems }
        return candidates.maxWithOrNull(
            compareBy<WordMatch> { it.score - OVERLAP_PENALTY * overlap(it, recent) }.thenByDescending { it.id },
        )
    }

    fun order(candidates: List<WordMatch>, served: List<WordMatch>, pinned: String? = null): List<WordMatch> {
        val left = candidates.toMutableList()
        val out = ArrayList<WordMatch>(left.size)
        val history = served.toMutableList()
        val first = pinned?.let { id -> left.firstOrNull { it.id == id } }
        if (first != null) {
            left.remove(first)
            out += first
            history += first
        }
        while (left.isNotEmpty()) {
            val pick = next(left, history, history.size) ?: break
            left.remove(pick)
            out += pick
            history += pick
        }
        return out
    }

    private fun overlap(match: WordMatch, recent: Set<String>): Double =
        if (match.topStems.isEmpty()) 0.0 else match.topStems.count { it in recent }.toDouble() / match.topStems.size
}
