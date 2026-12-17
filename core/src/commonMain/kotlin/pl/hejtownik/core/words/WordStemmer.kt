package pl.hejtownik.core.words

fun interface WordStemmer {
    fun stem(folded: String): String
}

object LightStemmer : WordStemmer {
    private const val VOWELS = "aeiyuo"
    private const val MAX = 6

    override fun stem(folded: String): String {
        val trimmed = if (folded.length in 5..MAX && folded.last() in VOWELS) folded.dropLast(1) else folded
        return trimmed.take(MAX)
    }
}
