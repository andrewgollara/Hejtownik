package pl.hejtownik.core.bridge

import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Obfuscation
import pl.hejtownik.core.watch.WatchEntryProblem
import pl.hejtownik.core.watch.WatchImportError
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchListError
import pl.hejtownik.core.watch.WatchScope
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.core.watch.WatchStarterSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BridgeWatchTest {

    private val now = 1_800_000_000_000L

    private fun entry(
        id: String,
        text: String,
        match: MatchMode = MatchMode.Exact,
        severity: WatchSeverity = WatchSeverity.Alert,
        intent: WatchIntent = WatchIntent.Act,
        snoozeUntilMillis: Long = BridgeTime.NONE,
        exceptions: List<String> = emptyList(),
        note: String? = null,
        enabled: Boolean = true,
    ) = BridgeWatchEntry(
        id, text, EntryKind.Word, match, severity, intent, WatchScope.Both, Obfuscation.Standard, exceptions, note, enabled, snoozeUntilMillis,
    )

    @Test
    fun aScanAnswersWithPlainHitsAndUtf16Highlights() {
        val matcher = BridgeWatch.compile(listOf(entry("a", "banan")))
        assertFalse(matcher.isEmpty)
        val scan = matcher.scan(ContentKind.Comment, null, "Ala 😀 ma banan i banan", now)

        assertTrue(scan.matched)
        assertEquals(listOf("a"), scan.hits.map { it.entryId })
        assertEquals(WatchSeverity.Alert, scan.severity)
        assertEquals(WatchIntent.Act, scan.intent)
        assertFalse(scan.snippetInTitle)
        assertFalse(scan.clipped)
        val snippet = assertNotNull(scan.snippet)
        assertEquals(2, snippet.highlights.size)
        for (h in snippet.highlights) assertEquals("banan", snippet.text.substring(h.start, h.end))
    }

    @Test
    fun aMissIsAnEmptyScanWithNoSeverityOrSnippet() {
        val scan = BridgeWatch.compile(listOf(entry("a", "banan"))).scan(ContentKind.Comment, null, "nic tu nie ma", now)
        assertFalse(scan.matched)
        assertNull(scan.severity)
        assertNull(scan.intent)
        assertNull(scan.snippet)
    }

    @Test
    fun aTitleHitSaysSoAndASnoozedEntryDoesNotFire() {
        val entries = listOf(entry("a", "banan"), entry("b", "gruszka", snoozeUntilMillis = now + 60_000))
        val matcher = BridgeWatch.compile(entries)
        val inTitle = matcher.scan(ContentKind.Post, "Banan na obiad", "treść bez trafień", now)
        assertEquals(listOf("a"), inTitle.hits.map { it.entryId })
        assertTrue(inTitle.snippetInTitle)

        assertFalse(matcher.scan(ContentKind.Comment, null, "gruszka", now).matched)
        assertTrue(matcher.scan(ContentKind.Comment, null, "gruszka", now + 120_000).matched)
    }

    @Test
    fun entriesThatBreakTheLimitsAreSkippedAndListedByTheMatcher() {
        val matcher = BridgeWatch.compile(listOf(entry("ok", "banan"), entry("bad", "x")))
        assertEquals(listOf("bad"), matcher.skipped)
        assertEquals(WatchEntryProblem.BadTextLength, BridgeWatch.problem(entry("bad", "x")))
        assertNull(BridgeWatch.problem(entry("ok", "banan")))
        assertTrue(BridgeWatch.compile(emptyList()).isEmpty)
    }

    @Test
    fun theEntryCodecRoundTripsWithoutTheSnoozeAndRejectsBadFiles() {
        val original = entry("a", "banan", MatchMode.Prefix, WatchSeverity.Warn, WatchIntent.Watch, exceptions = listOf("bananowy"), note = "uwaga")
        val back = BridgeWatch.decodeEntries(BridgeWatch.encodeEntries(listOf(original)))
        assertTrue(back.ok)
        assertEquals(0, back.skipped)
        val e = back.entries.single()
        assertEquals("a", e.id)
        assertEquals("banan", e.text)
        assertEquals(MatchMode.Prefix, e.match)
        assertEquals(WatchSeverity.Warn, e.severity)
        assertEquals(listOf("bananowy"), e.exceptions)
        assertEquals("uwaga", e.note)

        val bad = BridgeWatch.decodeEntries("to nie jest json")
        assertFalse(bad.ok)
        assertEquals(WatchImportError.NotJson, bad.rejected)
        assertTrue(bad.entries.isEmpty())
    }

    @Test
    fun theWholeListCodecKeepsSnoozeAndIgnoresAsMillis() {
        val list = BridgeWatchList(
            entries = listOf(entry("a", "banan", snoozeUntilMillis = now), entry("b", "gruszka")),
            ignoredAuthors = listOf(BridgeIgnoredAuthor("kasia", BridgeTime.NONE), BridgeIgnoredAuthor("jan", now + 1_000)),
            ignoredPosts = listOf(BridgeIgnoredPost("post-1", now + 2_000)),
        )
        val loaded = BridgeWatch.decodeList(BridgeWatch.encodeList(list))
        assertTrue(loaded.ok)
        val back = assertNotNull(loaded.list)
        assertEquals(listOf(now, BridgeTime.NONE), back.entries.map { it.snoozeUntilMillis })
        assertEquals(listOf("kasia" to BridgeTime.NONE, "jan" to now + 1_000), back.ignoredAuthors.map { it.username to it.untilMillis })
        assertEquals(listOf("post-1" to now + 2_000), back.ignoredPosts.map { it.slug to it.untilMillis })
    }

    @Test
    fun anUnreadableListNamesWhy() {
        val result = BridgeWatch.decodeList("[1, 2")
        assertFalse(result.ok)
        assertNull(result.list)
        assertEquals(WatchListError.NotJson, result.error)
    }

    @Test
    fun theStarterSetIsTheCoreOneAndCompilesCleanly() {
        val starter = BridgeWatch.starterSet()
        assertEquals(WatchStarterSet.entries().map { it.id }, starter.map { it.id })
        assertTrue(starter.isNotEmpty())
        assertTrue(BridgeWatch.compile(starter).skipped.isEmpty())
        assertTrue(BridgeWatch.compile(starter).scan(ContentKind.Comment, null, "ty kretynie", now).matched)
    }
}
