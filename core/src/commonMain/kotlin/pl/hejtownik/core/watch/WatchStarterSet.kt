package pl.hejtownik.core.watch

import pl.hejtownik.core.words.SensitiveWords
import kotlin.time.Instant

object WatchStarterSet {

    private val inflectedRoots = listOf("kurwa", "chuj", "pierdolic", "jebac", "skurwysyn", "pizda", "cipka")
    private val prefixRoots = listOf("kretyn", "debil", "cwel")

    val AMBIGUOUS: Set<String> = setOf("suka", "suki", "szmata", "szmaty", "cholera", "frajer")

    val DROPPED: Set<String> = setOf("pedal", "pedaly")

    const val ID_PREFIX = "starter-"

    fun entries(): List<WatchEntry> {
        val words = SensitiveWords.words(SensitiveWords.Category.Profanity).filter { it !in DROPPED }
        val roots = inflectedRoots.filter { it in words }.map { make(it, MatchMode.Inflected) } +
            prefixRoots.filter { it in words }.map { make(it, MatchMode.Prefix) }
        val matcher = WatchMatcher.compile(roots)
        val covered = Instant.fromEpochSeconds(0)
        val rest = words.filter { it !in inflectedRoots && it !in prefixRoots }.filter { word ->
            matcher.scan(WatchContent(ContentKind.Comment, null, word), covered).hits.isEmpty()
        }.map { make(it, MatchMode.Exact) }
        return roots + rest
    }

    private fun make(word: String, mode: MatchMode): WatchEntry {
        val ambiguous = word in AMBIGUOUS
        return WatchEntry(
            id = ID_PREFIX + word,
            text = word,
            kind = EntryKind.Word,
            match = mode,
            severity = if (ambiguous) WatchSeverity.Info else WatchSeverity.Warn,
            intent = if (ambiguous) WatchIntent.Watch else WatchIntent.Act,
            scope = WatchScope.Both,
            obfuscation = Obfuscation.Standard,
        )
    }
}
