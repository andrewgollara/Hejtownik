package pl.hejtownik.core.watch

import java.io.File
import kotlin.system.measureNanoTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WatchCorpusJvmTest {

    private fun lore(): String {
        val file = listOf("../docs/lore/lore-guide.pl.md", "docs/lore/lore-guide.pl.md").map { File(it) }.first { it.exists() }
        return file.readText()
    }

    @Test
    fun theLoreGuideHasNoStarterHitAtStandard() {
        val text = lore()
        assertTrue(text.split(Regex("\\s+")).size > 3000)
        val matcher = WatchMatcher.compile(WatchStarterSet.entries())
        val failures = ArrayList<String>()
        for (chunk in text.split("\n\n")) {
            matcher.scan(comment(chunk), NOW).hits.forEach { failures += "${it.entryId}: ${it.matched}" }
        }
        assertEquals(emptyList(), failures)
    }

    @Test
    fun aTypicalPostAgainstTwoHundredWordsStaysWithinTheStepBudget() {
        val words = (1..200).map { i -> wordOf(i) }.distinct()
        val entries = words.mapIndexed { i, w ->
            entry(
                w,
                match = when (i % 10) {
                    0 -> MatchMode.Exact
                    1 -> MatchMode.Prefix
                    2 -> MatchMode.Contains
                    else -> MatchMode.Inflected
                },
                obfuscation = when (i % 7) {
                    0 -> Obfuscation.Off
                    1 -> Obfuscation.Strict
                    else -> Obfuscation.Standard
                },
                id = "id-$i",
            )
        } + entry("zly pies", kind = EntryKind.Phrase, id = "phrase") + entry("spam.pl", kind = EntryKind.Domain, id = "domain")
        val matcher = WatchMatcher.compile(entries)
        val post = typicalPost()
        assertTrue(post.length in 900..1200, "${post.length}")
        val content = post(null, post)
        val ops = Ops()
        matcher.scanCounted(content, NOW, ops)
        repeat(500) { matcher.scan(content, NOW) }
        val nanos = LongArray(100) { measureNanoTime { matcher.scan(content, NOW) } }.sorted()[50]
        println("watch scan: ${ops.n} steps, median ${nanos / 1_000_000.0} ms for ${post.length} chars at ${entries.size} entries (informational)")
        assertTrue(ops.n <= STEP_BOUND, "${ops.n} steps for ${post.length} characters (bound $STEP_BOUND)")
    }

    private fun wordOf(i: Int): String {
        var seed = i * 2654435761L + 12345
        val length = 5 + (i % 5)
        return buildString {
            repeat(length) {
                seed = (seed * 6364136223846793005L + 1442695040888963407L)
                append('a' + ((seed ushr 33) % 26).toInt())
            }
        }
    }

    private fun typicalPost(): String {
        val base = "Wczoraj wracałem z pracy i zobaczyłem na przystanku dziwną sytuację: kierowca autobusu czekał dwie minuty, bo starsza pani " +
            "szukała biletu w torebce. Nikt się nie denerwował, a ktoś nawet pomógł jej znaleźć portfel. Takich historii chciałbym czytać więcej, " +
            "zwłaszcza że w komentarzach pod innymi wpisami bywa różnie. Zobaczcie https://example.com/artykul oraz co napisał @marek o tym zdarzeniu. "
        return (base.repeat(3)).take(1000)
    }

    private companion object {
        const val STEP_BOUND = 25_000L
    }
}
