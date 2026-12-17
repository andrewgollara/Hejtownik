package pl.hejtownik.core.words

data class StemCount(val count: Int, val surface: String)

class WordProfile(val stems: Map<String, StemCount>, val tokenTotal: Int, val docCount: Int) {

    override fun toString(): String = "WordProfile(stems=${stems.size}, tokens=$tokenTotal, docs=$docCount)"

    companion object {
        val Empty = WordProfile(emptyMap(), 0, 0)
    }
}
