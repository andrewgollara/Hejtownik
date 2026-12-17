package pl.hejtownik.core.words

object WordProfileCodec {
    private const val MAX_COUNT = 10_000
    private const val MAX_WORD = 30
    private const val MIN_STEM = 3

    fun encode(stems: Map<String, StemCount>): String = stems.entries.joinToString("\n") { (stem, entry) ->
        "$stem|${DisplayText.sanitize(entry.surface, MAX_WORD).replace('|', ' ')}|${entry.count}"
    }

    fun decode(text: String?, maxLines: Int): Map<String, StemCount> {
        val out = LinkedHashMap<String, StemCount>()
        for (line in text.orEmpty().lineSequence()) {
            if (out.size >= maxLines) break
            val parts = line.split('|')
            if (parts.size != 3) continue
            val stem = parts[0]
            val surface = parts[1]
            val count = parts[2].toIntOrNull() ?: continue
            if (stem.length !in MIN_STEM..MAX_WORD || !stem.all { it.isLetterOrDigit() } || stem != WordFolding.fold(stem)) continue
            if (surface.isEmpty() || surface.length > MAX_WORD || !surface.all { it.isLetterOrDigit() || it in '\u0300'..'\u036f' || it == '_' }) continue
            if (count !in 1..MAX_COUNT || SensitiveWords.isDenied(stem) || SensitiveWords.isDenied(WordFolding.fold(surface))) continue
            out[stem] = StemCount(count, surface)
        }
        return out
    }
}
