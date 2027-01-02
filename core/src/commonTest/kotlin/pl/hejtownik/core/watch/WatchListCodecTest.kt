package pl.hejtownik.core.watch

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class WatchListCodecTest {

    private fun loaded(text: String) = assertIs<WatchListLoad.Loaded>(WatchListCodec.decode(text))

    private fun unreadable(text: String) = assertIs<WatchListLoad.Unreadable>(WatchListCodec.decode(text)).reason

    private fun file(entries: String = "", authors: String = "", posts: String = "", version: Int = 1, extra: String = "") =
        """{"format":"hejtownik-watch-list","version":$version,"entries":[$entries],"ignoredAuthors":[$authors],"ignoredPosts":[$posts]$extra}"""

    private val full = WatchList(
        entries = listOf(
            entry("banan", id = "a", snoozeUntil = NOW + 2.hours, severity = WatchSeverity.Alert, intent = WatchIntent.Act, exceptions = listOf("zielony banan")),
            entry("zly pies", MatchMode.Exact, Obfuscation.Strict, EntryKind.Phrase, id = "b", scope = WatchScope.Comments, enabled = false),
            entry("spam.pl", kind = EntryKind.Domain, id = "c"),
        ),
        ignoredAuthors = listOf(IgnoredAuthor("jan", NOW + 7.days), IgnoredAuthor("ewa", null)),
        ignoredPosts = listOf(IgnoredPost("post-1", NOW + 1.hours)),
    )

    @Test
    fun theWholeListRoundTripsWithSnoozesAndIgnores() {
        val back = loaded(WatchListCodec.encode(full))
        assertEquals(full, back.list)
        assertEquals(0, back.skipped)
    }

    @Test
    fun timesAreStoredAsEpochMillis() {
        val text = WatchListCodec.encode(full)
        assertTrue("\"snoozeUntil\":${(NOW + 2.hours).toEpochMilliseconds()}" in text, text)
        assertTrue("\"until\":${(NOW + 1.hours).toEpochMilliseconds()}" in text, text)
        assertTrue(text.startsWith("{\"format\":\"hejtownik-watch-list\",\"version\":1"))
    }

    @Test
    fun anEmptyListRoundTrips() {
        assertEquals(WatchList(), loaded(WatchListCodec.encode(WatchList())).list)
    }

    @Test
    fun aMissingSectionIsEmptyAndUnknownFieldsAreIgnored() {
        val r = loaded("""{"format":"hejtownik-watch-list","version":1,"future":{"a":[1]},"entries":[{"id":"a","text":"banan","future":1}]}""")
        assertEquals(listOf("banan"), r.list.entries.map { it.text })
        assertEquals(emptyList(), r.list.ignoredAuthors)
        assertEquals(0, r.skipped)
    }

    @Test
    fun badItemsAreSkippedAndCountedTheRestStays() {
        val r = loaded(
            file(
                entries = """{"id":"a","text":"banan"},{"id":"b","text":"x"},{"id":"a","text":"kotek"},"junk",{"id":"c","text":"rower","snoozeUntil":"soon"}""",
                authors = """{"username":"jan","until":5},{"username":""},{"username":"ewa","until":null},{"username":"x","until":"never"},3""",
                posts = """{"slug":"p","until":9},{"slug":"q"},{"until":9},{"slug":"r","until":true}""",
            ),
        )
        assertEquals(listOf("a"), r.list.entries.map { it.id })
        assertEquals(listOf("jan", "ewa"), r.list.ignoredAuthors.map { it.username })
        assertNull(r.list.ignoredAuthors[1].until)
        assertEquals(listOf("p"), r.list.ignoredPosts.map { it.slug })
        assertEquals(4 + 3 + 3, r.skipped)
    }

    @Test
    fun theCapsApplyOnLoad() {
        val entries = (1..WatchLimits.MAX_ENTRIES + 5).joinToString(",") { """{"id":"i$it","text":"w$it"}""" }
        val authors = (1..WatchLimits.MAX_IGNORED_AUTHORS + 3).joinToString(",") { """{"username":"u$it"}""" }
        val posts = (1..WatchLimits.MAX_IGNORED_POSTS + 2).joinToString(",") { """{"slug":"s$it","until":$it}""" }
        val r = loaded(file(entries, authors, posts))
        assertEquals(WatchLimits.MAX_ENTRIES, r.list.entries.size)
        assertEquals(WatchLimits.MAX_IGNORED_AUTHORS, r.list.ignoredAuthors.size)
        assertEquals("u4", r.list.ignoredAuthors.first().username)
        assertEquals(WatchLimits.MAX_IGNORED_POSTS, r.list.ignoredPosts.size)
        assertEquals(5 + 3 + 2, r.skipped)
    }

    @Test
    fun hostileFilesAreRefusedNotCrashed() {
        assertEquals(WatchListError.NotJson, unreadable("not json at all"))
        assertEquals(WatchListError.NotJson, unreadable("["  .repeat(40_000)))
        assertEquals(WatchListError.WrongFormat, unreadable("[]"))
        assertEquals(WatchListError.WrongFormat, unreadable("""{"format":"hejtownik-watch","version":1,"entries":[]}"""))
        assertEquals(WatchListError.WrongFormat, unreadable("""{"format":"hejtownik-watch-list","version":"1"}"""))
        assertEquals(WatchListError.WrongFormat, unreadable(file(version = 0)))
        assertEquals(WatchListError.UnsupportedVersion, unreadable(file(version = 2)))
        val big = file(entries = """{"id":"a","text":"banan","note":"${"n".repeat(WatchLimits.MAX_LIST_BYTES)}"}""")
        assertEquals(WatchListError.TooLarge, unreadable(big))
    }

    @Test
    fun anOlderVersionGoesThroughTheMigrationHookOneStepAtATime() {
        val old = """{"format":"hejtownik-watch-list","version":1,"words":[{"id":"a","text":"banan"}]}"""
        val steps = ArrayList<Int>()
        val r = WatchListCodec.decode(old, 3) { version, root ->
            steps += version
            if (version == 1) {
                JsonObject(root.filterKeys { it != "words" } + ("entries" to (root["words"] as JsonArray)))
            } else {
                root
            }
        }
        assertEquals(listOf(1, 2), steps)
        assertEquals(listOf("banan"), assertIs<WatchListLoad.Loaded>(r).list.entries.map { it.text })
    }

    @Test
    fun anOlderVersionWithoutAMigrationIsUnreadableAndANewerOneToo() {
        val one = file()
        assertEquals(WatchListError.UnsupportedVersion, assertIs<WatchListLoad.Unreadable>(WatchListCodec.decode(one, 2) { _, _ -> null }).reason)
        val three = file(version = 3)
        assertEquals(WatchListError.UnsupportedVersion, assertIs<WatchListLoad.Unreadable>(WatchListCodec.decode(three, 2) { _, r -> r }).reason)
    }

    @Test
    fun theExportCodecIsUnchangedAndKeepsNoSnoozeNoIgnores() {
        val text = WatchCodec.encode(full.entries)
        assertTrue("snooze" !in text && "ignored" !in text)
        assertTrue(text.startsWith("""{"format":"hejtownik-watch","version":1,"entries":[{"id":"a","text":"banan""""))
    }
}
