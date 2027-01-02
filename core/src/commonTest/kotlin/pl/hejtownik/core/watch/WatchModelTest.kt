package pl.hejtownik.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class WatchModelTest {

    @Test
    fun noPrintedFormOfTheListHoldsAWordAnExceptionANoteOrAUserName() {
        val secret = entry("tajnyslowo", exceptions = listOf("tajnywyjatek")).copy(note = "tajnanotatka")
        val list = WatchList(entries = listOf(secret), ignoredAuthors = listOf(IgnoredAuthor("tajnyautor")), ignoredPosts = listOf(IgnoredPost("tajny-slug", NOW)))
        val printed = listOf(secret, list, list.ignoredAuthors.single(), list.ignoredPosts.single(), list.copy(entries = listOf(secret))).joinToString("\n") { it.toString() }
        listOf("tajnyslowo", "tajnywyjatek", "tajnanotatka", "tajnyautor", "tajny-slug").forEach { assertFalse(it in printed, "$it printed in: $printed") }
    }

    @Test
    fun aGoodEntryHasNoProblem() {
        assertNull(entry("banan").problem())
        assertNull(entry("zly pies", kind = EntryKind.Phrase).problem())
        assertNull(entry("spam.pl", kind = EntryKind.Domain).problem())
    }

    @Test
    fun textLengthIsTwoToSixtyFour() {
        assertEquals(WatchEntryProblem.BadTextLength, entry("a").problem())
        assertEquals(WatchEntryProblem.BadTextLength, entry(" a ").problem())
        assertNull(entry("ab", MatchMode.Exact).problem())
        assertNull(entry("a".repeat(64), id = "x").problem())
        assertEquals(WatchEntryProblem.BadTextLength, entry("a".repeat(65), id = "x").problem())
        assertEquals(WatchEntryProblem.BadTextLength, entry("").problem())
    }

    @Test
    fun aWordIsOneToken() {
        assertEquals(WatchEntryProblem.NotOneWord, entry("dwa slowa").problem())
        assertEquals(WatchEntryProblem.NotOneWord, entry("!!!").problem())
    }

    @Test
    fun aPhraseIsTwoToSixWords() {
        assertEquals(WatchEntryProblem.PhraseWordCount, entry("jedno", kind = EntryKind.Phrase).problem())
        assertNull(entry("a b c d e f", kind = EntryKind.Phrase).problem())
        assertEquals(WatchEntryProblem.PhraseWordCount, entry("a b c d e f g", kind = EntryKind.Phrase).problem())
    }

    @Test
    fun containsNeedsFiveLetters() {
        assertEquals(WatchEntryProblem.ContainsTooShort, entry("kota", MatchMode.Contains).problem())
        assertNull(entry("kotek", MatchMode.Contains).problem())
        assertEquals(WatchEntryProblem.ContainsTooShort, entry("ab cd", MatchMode.Contains, kind = EntryKind.Phrase).problem())
    }

    @Test
    fun domainMustLookLikeAHost() {
        for (bad in listOf("spam", "http://", "a b.pl", "spam.p1", "-x.pl", "x..pl", "spa m.pl")) {
            assertEquals(WatchEntryProblem.BadDomain, entry(bad, kind = EntryKind.Domain).problem(), bad)
        }
        for (good in listOf("spam.pl", "WWW.Spam.PL", "https://spam.pl/path?q=1", "sub.spam-x.co.uk", "zażółć.pl")) {
            assertNull(entry(good, kind = EntryKind.Domain).problem(), good)
        }
    }

    @Test
    fun exceptionsAndNoteAreBounded() {
        assertEquals(WatchEntryProblem.TooManyExceptions, entry("banan", exceptions = List(21) { "x$it" }).problem())
        assertNull(entry("banan", exceptions = List(20) { "x$it" }).problem())
        assertEquals(WatchEntryProblem.BadException, entry("banan", exceptions = listOf("")).problem())
        assertEquals(WatchEntryProblem.BadException, entry("banan", exceptions = listOf("!!")).problem())
        assertEquals(WatchEntryProblem.BadException, entry("banan", exceptions = listOf("a".repeat(65))).problem())
        assertEquals(WatchEntryProblem.NoteTooLong, entry("banan").copy(note = "n".repeat(201)).problem())
        assertEquals(WatchEntryProblem.BadId, entry("banan", id = "").problem())
        assertEquals(WatchEntryProblem.BadId, entry("banan", id = "i".repeat(65)).problem())
    }

    @Test
    fun compileLeavesOutAndReportsBadEntries() {
        val matcher = WatchMatcher.compile(listOf(entry("banan", id = "ok"), entry("a", id = "bad"), entry("kotek", enabled = false, id = "off")))
        assertEquals(listOf("bad"), matcher.skipped)
        assertEquals(1, matcher.scan(comment("banan"), NOW).hits.size)
    }

    @Test
    fun snoozeAndIgnoreWindows() {
        assertTrue(entry("banan", snoozeUntil = NOW + 1.hours).isSnoozedAt(NOW))
        assertFalse(entry("banan", snoozeUntil = NOW - 1.hours).isSnoozedAt(NOW))
        assertFalse(entry("banan").isSnoozedAt(NOW))
        val list = WatchList(
            ignoredAuthors = listOf(IgnoredAuthor("Jan", NOW + 1.days), IgnoredAuthor("Ewa", null), IgnoredAuthor("Old", NOW - 1.days)),
            ignoredPosts = listOf(IgnoredPost("p-1", NOW + 1.hours), IgnoredPost("p-2", NOW - 1.hours)),
        )
        assertTrue(list.isAuthorIgnored("jan", NOW))
        assertTrue(list.isAuthorIgnored("Ewa", NOW + 400.days))
        assertFalse(list.isAuthorIgnored("Old", NOW))
        assertFalse(list.isAuthorIgnored("nobody", NOW))
        assertTrue(list.isPostIgnored("p-1", NOW))
        assertFalse(list.isPostIgnored("p-2", NOW))
    }

    @Test
    fun mergeDropsDuplicatesRenamesClashingIdsAndStopsAtTheCap() {
        val existing = WatchList(entries = listOf(entry("banan", id = "a"), entry("kotek", id = "b")))
        var next = 0
        val result = mergeImported(
            existing,
            listOf(entry("BANAN", id = "x"), entry("rower", id = "a"), entry("pies", id = "c"), entry("zly pies", kind = EntryKind.Phrase, id = "d")),
        ) { "new-${next++}" }
        assertEquals(3, result.added)
        assertEquals(1, result.duplicates)
        assertEquals(listOf("a", "b", "new-0", "c", "d"), result.list.entries.map { it.id })
        assertEquals(0, result.overLimit)

        val full = WatchList(entries = (1..WatchLimits.MAX_ENTRIES).map { entry("slowo$it", id = "i$it") })
        val capped = mergeImported(full, listOf(entry("nowe", id = "n")), { "z" })
        assertEquals(1, capped.overLimit)
        assertEquals(300, capped.list.entries.size)
    }

    @Test
    fun theSameWordInAnotherModeIsNotADuplicate() {
        val existing = WatchList(entries = listOf(entry("banan", id = "a")))
        val result = mergeImported(existing, listOf(entry("banan", MatchMode.Exact, id = "b")), { "z" })
        assertEquals(1, result.added)
    }

    @Test
    fun compileCapsTheListAndSkipsTheOverflowIds() {
        val entries = (1..WatchLimits.MAX_ENTRIES + 3).map { entry("slowo$it", MatchMode.Exact, id = "i$it") }
        val matcher = WatchMatcher.compile(entries)
        assertEquals(listOf("i301", "i302", "i303"), matcher.skipped)
        assertEquals(1, matcher.scan(comment("slowo300"), NOW).hits.size)
        assertEquals(0, matcher.scan(comment("slowo301"), NOW).hits.size)
    }

    @Test
    fun compileRejectsARepeatedEntryId() {
        val matcher = WatchMatcher.compile(listOf(entry("banan", id = "x"), entry("kotek", id = "x"), entry("rower", id = "y")))
        assertEquals(listOf("x"), matcher.skipped)
        assertEquals(1, matcher.scan(comment("banan"), NOW).hits.size)
        assertEquals(0, matcher.scan(comment("kotek"), NOW).hits.size)
        assertEquals(1, matcher.scan(comment("rower"), NOW).hits.size)
    }

    @Test
    fun prunedDropsEndedIgnoresAndKeepsThePermanentOnes() {
        val list = WatchList(
            ignoredAuthors = listOf(IgnoredAuthor("old", NOW - 1.hours), IgnoredAuthor("new", NOW + 1.hours), IgnoredAuthor("forever", null)),
            ignoredPosts = listOf(IgnoredPost("old", NOW - 1.hours), IgnoredPost("new", NOW + 1.hours)),
        ).pruned(NOW)
        assertEquals(listOf("new", "forever"), list.ignoredAuthors.map { it.username })
        assertEquals(listOf("new"), list.ignoredPosts.map { it.slug })
    }

    @Test
    fun addingAnIgnoreReplacesTheSameOneAndRespectsTheCap() {
        var list = WatchList()
        list = list.withIgnoredAuthor(IgnoredAuthor("Jan", NOW + 1.hours), NOW)
        list = list.withIgnoredAuthor(IgnoredAuthor("jan", null), NOW)
        assertEquals(listOf(IgnoredAuthor("jan", null)), list.ignoredAuthors)
        repeat(WatchLimits.MAX_IGNORED_AUTHORS + 20) { list = list.withIgnoredAuthor(IgnoredAuthor("u$it", NOW + 1.days), NOW) }
        assertEquals(WatchLimits.MAX_IGNORED_AUTHORS, list.ignoredAuthors.size)
        assertEquals("u${WatchLimits.MAX_IGNORED_AUTHORS + 19}", list.ignoredAuthors.last().username)
        assertFalse(list.ignoredAuthors.any { it.username == "jan" })
        repeat(WatchLimits.MAX_IGNORED_POSTS + 5) { list = list.withIgnoredPost(IgnoredPost("p$it", NOW + 1.days), NOW) }
        assertEquals(WatchLimits.MAX_IGNORED_POSTS, list.ignoredPosts.size)
        list = list.withIgnoredPost(IgnoredPost("p504", NOW + 2.days), NOW)
        assertEquals(1, list.ignoredPosts.count { it.slug == "p504" })
        assertEquals(NOW + 2.days, list.ignoredPosts.last().until)
    }

    @Test
    fun addingAnIgnoreDropsTheEndedOnes() {
        val list = WatchList(ignoredAuthors = listOf(IgnoredAuthor("old", NOW - 1.hours))).withIgnoredAuthor(IgnoredAuthor("new", NOW + 1.hours), NOW)
        assertEquals(listOf("new"), list.ignoredAuthors.map { it.username })
    }

    @Test
    fun removingAnIgnore() {
        val list = WatchList(ignoredAuthors = listOf(IgnoredAuthor("Jan", null)), ignoredPosts = listOf(IgnoredPost("p", NOW + 1.hours)))
        assertEquals(emptyList(), list.withoutIgnoredAuthor("jan").ignoredAuthors)
        assertEquals(emptyList(), list.withoutIgnoredPost("p").ignoredPosts)
    }

    @Test
    fun withoutInvisibleStripsFormatCharactersEverywhereAndKeepsOrdinaryText() {
        val dirty = entry("ba\u200Bnan", exceptions = listOf("\u202Dzielony"), id = "a").copy(note = "\u2067 uwaga \u00AD")
        val clean = dirty.withoutInvisible()
        assertEquals("banan", clean.text)
        assertEquals(listOf("zielony"), clean.exceptions)
        assertEquals("uwaga", clean.note)
        assertEquals("zażółć gęślą jaźń", stripInvisible("zażółć gęślą jaźń"))
    }

    @Test
    fun aNoteThatIsOnlyInvisibleBecomesNoNote() {
        assertEquals(null, entry("banan", id = "a").copy(note = "\u200B\u200E").withoutInvisible().note)
    }
}
