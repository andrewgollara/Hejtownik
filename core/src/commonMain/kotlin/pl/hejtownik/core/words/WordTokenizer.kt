package pl.hejtownik.core.words

data class WordToken(val folded: String, val surface: String)

class WordTokenizer(knownNames: Collection<String> = emptyList()) {

    private val names: Set<String> = knownNames.mapTo(HashSet()) { WordFolding.fold(it) }

    fun tokens(text: String): List<WordToken> {
        val out = ArrayList<WordToken>()
        for (rawLine in text.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith(">")) continue
            val line = clean(trimmed)
            var sentenceStart = true
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (isWordChar(c)) {
                    var j = i
                    while (j < line.length && isWordChar(line[j])) j++
                    accept(line.substring(i, j), sentenceStart, out)
                    sentenceStart = false
                    i = j
                } else {
                    if (c in SENTENCE_ENDS) sentenceStart = true
                    i++
                }
            }
        }
        return out
    }

    private fun accept(word: String, sentenceStart: Boolean, out: MutableList<WordToken>) {
        if (word.all { it.isDigit() }) return
        val folded = WordFolding.fold(word)
        if (folded.length < MIN_LENGTH || folded.length > MAX_LENGTH) return
        if (LAUGHTER.any { it.matches(folded) }) return
        if (!sentenceStart && word[0].isUpperCase()) return
        if (folded in names) return
        out += WordToken(folded, word.lowercase())
    }

    private fun clean(line: String): String = line
        .replace(URL, " ")
        .replace(MENTION, " ")
        .replace(EMOJI_CODE, " ")

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c in '\u0300'..'\u036f'

    private companion object {
        const val MIN_LENGTH = 3
        const val MAX_LENGTH = 30
        const val SENTENCE_ENDS = ".!?:"
        val URL = Regex("(https?://|www\\.)\\S+", RegexOption.IGNORE_CASE)
        val MENTION = Regex("@[\\p{L}\\p{N}_.\\-]+")
        val EMOJI_CODE = Regex(":[a-zA-Z0-9_+\\-]{2,}:")
        val LAUGHTER = listOf(Regex("^(ha|he|hi)+$"), Regex("^x+d+$"))
    }
}
