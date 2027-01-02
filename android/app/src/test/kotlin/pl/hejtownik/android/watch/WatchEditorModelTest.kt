package pl.hejtownik.android.watch

import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Obfuscation
import pl.hejtownik.core.watch.WatchCodec
import pl.hejtownik.core.watch.WatchEntryProblem
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchLimits
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class WatchEditorModelTest {

    private val empty = WatchList()

    @Test
    fun typingGuessesTheKindUntilThePersonChoosesOne() {
        assertEquals(EntryKind.Word, EntryDraft().withText("alfa").kind)
        assertEquals(EntryKind.Phrase, EntryDraft().withText("alfa beta").kind)
        assertEquals(EntryKind.Domain, EntryDraft().withText("przyklad.pl").kind)
        assertEquals(EntryKind.Word, EntryDraft().withText("kropka.").kind)
        val chosen = EntryDraft().withKind(EntryKind.Word).withText("alfa beta")
        assertEquals(EntryKind.Word, chosen.kind, "a chosen kind is not overridden by typing")
        assertEquals(WatchEntryProblem.NotOneWord, checkDraft(chosen, empty).problem)
    }

    @Test
    fun theMatchModeFollowsTheKindUntilChosen() {
        assertEquals(MatchMode.Inflected, EntryDraft().withText("alfa").match)
        assertEquals(MatchMode.Exact, EntryDraft().withText("alfa beta").match)
        assertEquals(MatchMode.Prefix, EntryDraft().withMatch(MatchMode.Prefix).withText("alfa beta").match)
    }

    @Test
    fun theCheckUsesTheCoresOwnLimits() {
        assertEquals(WatchEntryProblem.BadTextLength, checkDraft(EntryDraft(), empty).problem)
        assertEquals(WatchEntryProblem.BadTextLength, checkDraft(EntryDraft().withText("a"), empty).problem)
        assertEquals(WatchEntryProblem.BadTextLength, checkDraft(EntryDraft().withText("x".repeat(WatchLimits.MAX_TEXT + 1)), empty).problem)
        assertEquals(WatchEntryProblem.PhraseWordCount, checkDraft(EntryDraft().withKind(EntryKind.Phrase).withText("jedno"), empty).problem)
        assertEquals(WatchEntryProblem.ContainsTooShort, checkDraft(EntryDraft().withText("abcd").withMatch(MatchMode.Contains), empty).problem)
        assertEquals(WatchEntryProblem.BadDomain, checkDraft(EntryDraft().withKind(EntryKind.Domain).withText("nie domena"), empty).problem)
        assertEquals(WatchEntryProblem.TooManyExceptions, checkDraft(EntryDraft(text = "alfa", exceptions = (1..21).joinToString("\n") { "w$it" }), empty).problem)
        assertEquals(WatchEntryProblem.NoteTooLong, checkDraft(EntryDraft(text = "alfa", note = "n".repeat(WatchLimits.MAX_NOTE + 1)), empty).problem)
        assertNull(checkDraft(EntryDraft().withText("alfa"), empty).problem)
        assertTrue(checkDraft(EntryDraft().withText("alfa"), empty).ok)
    }

    @Test
    fun anEntryThatIsAlreadyThereIsADuplicateExceptWhenItIsTheOneBeingEdited() {
        val list = WatchList(entries = listOf(entry("a", "alfa", match = MatchMode.Inflected)))
        assertTrue(checkDraft(EntryDraft().withText("ALFA"), list).duplicate)
        assertFalse(checkDraft(EntryDraft.of(list.entries.single()), list).duplicate, "editing an entry is not a duplicate of itself")
        assertFalse(checkDraft(EntryDraft().withText("alfa").withMatch(MatchMode.Exact), list).duplicate, "another mode is another entry")
    }

    @Test
    fun aFullListRefusesANewEntryButNotAnEdit() {
        val full = WatchList(entries = (1..WatchLimits.MAX_ENTRIES).map { entry("e$it", "slowo$it") })
        assertTrue(checkDraft(EntryDraft().withText("nowe"), full).full)
        assertFalse(checkDraft(EntryDraft.of(full.entries.first()), full).full)
        assertFalse(checkDraft(EntryDraft().withText("nowe"), full).ok)
    }

    @Test
    fun theRiskyChoicesAreWarnedAbout() {
        val risky = EntryDraft().withText("abcdef").withMatch(MatchMode.Contains).copy(obfuscation = Obfuscation.Strict)
        assertEquals(setOf(DraftWarning.ContainsMode, DraftWarning.StrictObfuscation), checkDraft(risky, empty).warnings)
        assertEquals(setOf(DraftWarning.PrefixMode), checkDraft(EntryDraft().withText("abcdef").withMatch(MatchMode.Prefix), empty).warnings)
        assertEquals(emptySet(), checkDraft(EntryDraft().withKind(EntryKind.Domain).withText("przyklad.pl").withMatch(MatchMode.Contains), empty).warnings, "a domain has no mode to warn about")
    }

    @Test
    fun theDraftBecomesATrimmedEntry() {
        val entry = EntryDraft(text = "  alfa  ", exceptions = "x1, x2\nx1\n  ", note = "   ", intent = WatchIntent.Act, severity = WatchSeverity.Alert).toEntry("id1")
        assertEquals("alfa", entry.text)
        assertEquals(listOf("x1", "x2"), entry.exceptions)
        assertNull(entry.note)
        assertEquals(WatchIntent.Act, entry.intent)
        val domain = EntryDraft(text = "przyklad.pl", kind = EntryKind.Domain, match = MatchMode.Prefix, obfuscation = Obfuscation.Strict).toEntry("d")
        assertEquals(MatchMode.Exact, domain.match)
        assertEquals(Obfuscation.Off, domain.obfuscation)
    }

    @Test
    fun aDraftOfAnEntryGivesTheSameEntryBack() {
        val original = entry("a", "alfa", WatchIntent.Act, WatchSeverity.Alert, MatchMode.Prefix).copy(exceptions = listOf("alfabet"), note = "n", snoozeUntil = WatchNow)
        assertEquals(original, EntryDraft.of(original).toEntry("a"))
    }

    @Test
    fun theDraftAndTheRowsPrintNoWord() {
        assertFalse("sekret" in EntryDraft(text = "sekret").toString())
        val rows = watchRows(WatchList(entries = listOf(entry("a", "sekret"))), WatchFilter.All, WatchNow)
        assertFalse("sekret" in rows.single().toString())
    }

    @Test
    fun rowsAreFilteredByIntentAndSortedByWeightKeepingTheListOrder() {
        val list = WatchList(
            entries = listOf(
                entry("1", "a1", WatchIntent.Watch, WatchSeverity.Info),
                entry("2", "a2", WatchIntent.Act, WatchSeverity.Alert),
                entry("3", "a3", WatchIntent.Watch, WatchSeverity.Alert),
                entry("4", "a4", WatchIntent.Act, WatchSeverity.Warn),
                entry("5", "a5", WatchIntent.Act, WatchSeverity.Alert),
            ),
        )
        assertEquals(listOf("2", "3", "5", "4", "1"), watchRows(list, WatchFilter.All, WatchNow).map { it.id })
        assertEquals(listOf("2", "5", "4"), watchRows(list, WatchFilter.Act, WatchNow).map { it.id })
        assertEquals(listOf("3", "1"), watchRows(list, WatchFilter.Watch, WatchNow).map { it.id })
    }

    @Test
    fun aSnoozeShowsOnlyWhileItLasts() {
        val list = WatchList(entries = listOf(entry("a", "alfa").copy(snoozeUntil = WatchNow + 1.hours), entry("b", "beta").copy(snoozeUntil = WatchNow - 1.hours)))
        val rows = watchRows(list, WatchFilter.All, WatchNow)
        assertNotNull(rows.first { it.id == "a" }.snoozedUntil)
        assertNull(rows.first { it.id == "b" }.snoozedUntil)
    }

    @Test
    fun theTesterFindsTheEntriesAndNamesThem() {
        val list = WatchList(entries = listOf(entry("a", "alfa", WatchIntent.Act, WatchSeverity.Alert), entry("b", "beta")))
        val matcher = pl.hejtownik.core.watch.WatchMatcher.compile(list.entries)
        val result = runTester(matcher, list.entries, "Ale ALFA tu jest", ContentKind.Comment, WatchNow)
        assertEquals(listOf("alfa"), result.hits.map { it.entryText })
        assertEquals(WatchSeverity.Alert, result.hits.single().severity)
        val snippet = assertNotNull(result.snippet)
        assertEquals("ALFA", snippet.text.substring(snippet.highlights.single().first, snippet.highlights.single().last + 1))
        assertTrue(runTester(matcher, list.entries, "nic", ContentKind.Comment, WatchNow).hits.isEmpty())
        assertTrue(runTester(matcher, list.entries, "   ", ContentKind.Comment, WatchNow).hits.isEmpty())
        assertFalse("alfa" in result.toString())
    }

    @Test
    fun theTesterCutsAHugeSampleAndStillAnswers() {
        val list = WatchList(entries = listOf(entry("a", "alfa")))
        val matcher = pl.hejtownik.core.watch.WatchMatcher.compile(list.entries)
        val huge = "alfa " + "x".repeat(200_000)
        assertEquals(1, runTester(matcher, list.entries, huge, ContentKind.Post, WatchNow).hits.size)
    }

    @Test
    fun theDraftTesterTriesTheEntryAloneAndIgnoresItsOwnSwitchAndSnooze() {
        val draft = EntryDraft().withText("alfa").copy(enabled = false, snoozeUntil = WatchNow + 5.hours)
        val hit = assertNotNull(testDraft(draft, "to alfa", ContentKind.Comment, WatchNow))
        assertEquals(1, hit.hits.size)
        assertTrue(assertNotNull(testDraft(draft, "to beta", ContentKind.Comment, WatchNow)).hits.isEmpty())
        assertNull(testDraft(EntryDraft().withText("a"), "a", ContentKind.Comment, WatchNow), "an entry the rules refuse cannot be tried")
        val postsOnly = draft.copy(scope = pl.hejtownik.core.watch.WatchScope.Posts)
        assertTrue(assertNotNull(testDraft(postsOnly, "to alfa", ContentKind.Comment, WatchNow)).hits.isEmpty())
        assertEquals(1, assertNotNull(testDraft(postsOnly, "to alfa", ContentKind.Post, WatchNow)).hits.size)
    }

    @Test
    fun anImportIsPreviewedAgainstTheList() {
        val list = WatchList(entries = listOf(entry("a", "alfa", match = MatchMode.Exact)))
        val text = WatchCodec.encode(listOf(entry("x", "alfa"), entry("y", "beta"), entry("z", "gamma")))
        val ready = assertIs<ImportOutcome.Ready>(previewImport(text, list)).preview
        assertEquals(3, ready.entries.size)
        assertEquals(2, ready.added)
        assertEquals(1, ready.duplicates)
        assertEquals(0, ready.overLimit)
        assertFalse("beta" in ready.toString())
    }

    @Test
    fun aListThatDoesNotFitIsCountedNotHalfAdded() {
        val full = WatchList(entries = (1..WatchLimits.MAX_ENTRIES - 1).map { entry("e$it", "slowo$it") })
        val text = WatchCodec.encode(listOf(entry("x", "nowea"), entry("y", "noweb"), entry("z", "nowec")))
        val ready = assertIs<ImportOutcome.Ready>(previewImport(text, full)).preview
        assertEquals(1, ready.added)
        assertEquals(2, ready.overLimit)
    }

    @Test
    fun hostileInputIsRefusedWithAReasonAndNeverThrows() {
        fun refusal(text: String) = assertIs<ImportOutcome.Refused>(previewImport(text, empty)).reason
        assertEquals(ImportRefusal.Empty, refusal("   "))
        assertEquals(ImportRefusal.NotJson, refusal("{ not json"))
        assertEquals(ImportRefusal.NotJson, refusal("[".repeat(5000)))
        assertEquals(ImportRefusal.WrongFormat, refusal("[1,2,3]"))
        assertEquals(ImportRefusal.WrongFormat, refusal("{\"format\":\"zip\",\"version\":1}"))
        assertEquals(ImportRefusal.UnsupportedVersion, refusal("{\"format\":\"hejtownik-watch\",\"version\":2,\"entries\":[]}"))
        assertEquals(ImportRefusal.TooLarge, refusal("x".repeat(WatchLimits.MAX_IMPORT_BYTES + 1)))
        val tooMany = "{\"format\":\"hejtownik-watch\",\"version\":1,\"entries\":[" + (1..301).joinToString(",") { "{\"text\":\"slowo$it\"}" } + "]}"
        assertEquals(ImportRefusal.TooManyEntries, refusal(tooMany))
        val badEntries = "{\"format\":\"hejtownik-watch\",\"version\":1,\"entries\":[{\"text\":\"dobre\"},{\"text\":5},{\"kind\":\"regex\",\"text\":\"zle\"},\"tekst\",null,{\"text\":\"a\"}]}"
        val ready = assertIs<ImportOutcome.Ready>(previewImport(badEntries, empty)).preview
        assertEquals(1, ready.added)
        assertTrue(ready.skipped >= 3)
    }

    @Test
    fun theStarterPreviewIsHonestAboutWhatItAdds() {
        val first = previewStarter(empty)
        assertTrue(first.entries.isNotEmpty())
        assertEquals(first.entries.size, first.added)
        assertEquals(0, first.duplicates)
        assertEquals(first.entries.size, first.act + first.watch)
        assertTrue(first.act > 0)
        val again = previewStarter(WatchList(entries = first.entries))
        assertEquals(0, again.added)
        assertEquals(first.entries.size, again.duplicates)
    }

    @Test
    fun exportHasEntriesOnlyAndReadsBackThroughTheImport() {
        val list = sampleList().let { it.copy(entries = it.entries.map { e -> e.copy(snoozeUntil = WatchNow + 1.hours) }) }
        val text = exportWatchText(list)
        assertFalse("jan_k" in text || "wątek-1" in text, "no ignore lists")
        assertFalse("snoozeUntil" in text, "no snooze")
        val back = assertIs<ImportOutcome.Ready>(previewImport(text, empty)).preview
        assertEquals(list.entries.map { it.text }, back.entries.map { it.text })
    }

    private fun bigEntries(count: Int) = (1..count).map { n ->
        entry("id-$n", "slowo$n").copy(
            exceptions = (1..WatchLimits.MAX_EXCEPTIONS).map { "wyjatek${n}x$it".padEnd(40, 'z') },
            note = "n".repeat(WatchLimits.MAX_NOTE),
        )
    }

    @Test
    fun anExportOverTheImportLimitIsRefusedWithItsSizeAndASmallOneIsText() {
        val big = WatchList(entries = bigEntries(WatchLimits.MAX_ENTRIES))
        val refused = assertIs<WatchExport.TooLarge>(exportOf(big))
        assertTrue(refused.bytes > WatchLimits.MAX_IMPORT_BYTES)
        assertIs<WatchExport.Text>(exportOf(sampleList()))
        assertIs<WatchExport.Empty>(exportOf(WatchList()))
        assertFalse("alfa" in exportOf(sampleList()).toString(), "prints no word")
    }

    @Test
    fun theDraftDropsInvisibleCharactersFromTextExceptionsAndNote() {
        val entry = EntryDraft(text = "ba\u200Bnan\u202E", exceptions = "zie\u200Dlony, \u200B", note = "\u2066 uwaga").toEntry("a")
        assertEquals("banan", entry.text)
        assertEquals(listOf("zielony"), entry.exceptions)
        assertEquals("uwaga", entry.note)
    }
}
