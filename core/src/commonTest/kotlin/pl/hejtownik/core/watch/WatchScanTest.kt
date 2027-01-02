package pl.hejtownik.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchScanTest {

    @Test
    fun severityIsTheHighestAndIntentActWins() {
        val r = scan(
            listOf(
                entry("banan", severity = WatchSeverity.Info, intent = WatchIntent.Watch, id = "a"),
                entry("kotek", severity = WatchSeverity.Alert, intent = WatchIntent.Act, id = "b"),
                entry("rower", severity = WatchSeverity.Warn, id = "c"),
            ),
            comment("banan kotek rower"),
        )
        assertEquals(listOf("a", "b", "c"), r.hits.map { it.entryId })
        assertEquals(WatchSeverity.Alert, r.severity)
        assertEquals(WatchIntent.Act, r.intent)
    }

    @Test
    fun watchOnlyHitsStayWatch() {
        val r = scan(listOf(entry("banan", intent = WatchIntent.Watch)), comment("banan"))
        assertEquals(WatchIntent.Watch, r.intent)
    }

    @Test
    fun noHitsMeansNoSeverityAndNoSnippet() {
        val r = scan(listOf(entry("banan")), comment("nic tu nie ma"))
        assertTrue(r.hits.isEmpty())
        assertNull(r.severity)
        assertNull(r.intent)
        assertNull(r.snippet)
        assertNull(r.toMatch(ContentKind.Comment, "1", null, null, null))
    }

    @Test
    fun oneEntryHittingTwiceIsOneHitWithTheFirstOccurrence() {
        val r = scan(listOf(entry("banan")), comment("banan i banan"))
        assertEquals(1, r.hits.size)
        assertEquals(listOf(0..4, 8..12), r.snippet!!.highlights)
    }

    @Test
    fun hitsAreOrderedByPositionInTheText() {
        val r = scan(listOf(entry("kotek", id = "k"), entry("banan", id = "b")), comment("najpierw banan potem kotek"))
        assertEquals(listOf("b", "k"), r.hits.map { it.entryId })
    }

    @Test
    fun snippetHighlightsTheHitInOriginalText() {
        val r = scan(listOf(entry("zolc")), comment("ale to ŻÓŁĆ dzis"))
        val s = r.snippet!!
        assertEquals("ale to ŻÓŁĆ dzis", s.text)
        assertEquals(listOf(7..10), s.highlights)
        assertEquals("ŻÓŁĆ", s.text.substring(s.highlights[0].first, s.highlights[0].last + 1))
    }

    @Test
    fun snippetIsAtMost160CharactersAroundTheFirstHit() {
        val text = "a".repeat(300) + " banan " + "b".repeat(300)
        val s = scan(listOf(entry("banan")), comment(text)).snippet!!
        assertTrue(s.text.length <= WatchLimits.MAX_SNIPPET)
        assertEquals(1, s.highlights.size)
        assertEquals("banan", s.text.substring(s.highlights[0].first, s.highlights[0].last + 1))
    }

    @Test
    fun snippetAtTheStartAndTheEnd() {
        val start = scan(listOf(entry("banan")), comment("banan " + "x".repeat(400))).snippet!!
        assertEquals(WatchLimits.MAX_SNIPPET, start.text.length)
        assertEquals(listOf(0..4), start.highlights)
        val end = scan(listOf(entry("banan")), comment("x".repeat(400) + " banan")).snippet!!
        assertEquals(WatchLimits.MAX_SNIPPET, end.text.length)
        assertEquals("banan", end.text.takeLast(5))
    }

    @Test
    fun lineBreaksBecomeSpacesWithoutShiftingTheHighlight() {
        val s = scan(listOf(entry("banan")), comment("a\nb\tbanan\r\nc")).snippet!!
        assertEquals("a b banan  c", s.text)
        assertEquals(listOf(4..8), s.highlights)
    }

    @Test
    fun aLongTextIsClippedAndSaysSo() {
        val body = "x ".repeat(2500) + "banan"
        val r = scan(listOf(entry("banan")), comment(body))
        assertTrue(r.clipped)
        assertTrue(r.hits.isEmpty())
        val near = scan(listOf(entry("banan")), comment("banan " + "x ".repeat(5000)))
        assertTrue(near.clipped)
        assertEquals(1, near.hits.size)
        assertEquals(false, scan(listOf(entry("banan")), comment("banan")).clipped)
    }

    @Test
    fun clippingDoesNotSplitASurrogatePair() {
        val body = "a".repeat(WatchLimits.MAX_SCANNED_CHARS - 1) + astral(0x1D41A) + "banan"
        val r = scan(listOf(entry("banan")), comment(body))
        assertTrue(r.clipped)
        assertTrue(r.hits.isEmpty())
    }

    @Test
    fun aPathologicalCommentIsHandled() {
        val body = "a".repeat(10_000)
        assertTrue(scan(listOf(entry("banan"), entry("a b c d", kind = EntryKind.Phrase)), comment(body)).hits.isEmpty())
        val spaced = "a ".repeat(5_000)
        assertTrue(scan(listOf(entry("banan", obfuscation = Obfuscation.Strict)), comment(spaced)).hits.isEmpty())
        val stars = "*".repeat(10_000)
        assertTrue(scan(listOf(entry("banan", obfuscation = Obfuscation.Strict)), comment(stars)).hits.isEmpty())
    }

    @Test
    fun toMatchCarriesTheIdentityAndTheHits() {
        val r = scan(listOf(entry("banan", id = "a", severity = WatchSeverity.Alert, intent = WatchIntent.Act)), comment("banan"))
        val m = r.toMatch(ContentKind.Comment, "c-1", "post-slug", "jan", NOW)!!
        assertEquals("c-1", m.contentId)
        assertEquals(listOf("a"), m.entryIds)
        assertEquals(WatchSeverity.Alert, m.severity)
        assertEquals(WatchIntent.Act, m.intent)
        assertEquals("banan", m.snippet.text)
    }

    @Test
    fun matcherIsReusableAndStateless() {
        val matcher = WatchMatcher.compile(listOf(entry("banan")))
        val a = matcher.scan(comment("banan"), NOW)
        val b = matcher.scan(comment("kotek"), NOW)
        val c = matcher.scan(comment("banan"), NOW)
        assertEquals(1, a.hits.size)
        assertTrue(b.hits.isEmpty())
        assertEquals(a.hits.map { it.matched }, c.hits.map { it.matched })
        assertTrue(WatchMatcher.EMPTY.scan(comment("banan"), NOW).hits.isEmpty())
    }

    @Test
    fun severityOrderIsInfoWarnAlert() {
        assertTrue(WatchSeverity.Info < WatchSeverity.Warn && WatchSeverity.Warn < WatchSeverity.Alert)
    }

    @Test
    fun matchKeepsWhatTheFalsePositiveLoopNeeds() {
        val entries = (1..25).map { entry("slowo$it", MatchMode.Exact, id = "e$it") }
        val text = (1..25).joinToString(" ") { "slowo$it" }
        val m = scan(entries, comment(text)).toMatch(ContentKind.Comment, "c", null, null, null)!!
        assertEquals(WatchLimits.MAX_MATCHED_HITS, m.matched.size)
        assertEquals("slowo1", m.matched.first())
        assertEquals(WatchLimits.MAX_MATCHED_HITS, m.entryIds.size)
        assertEquals(false, m.snippetInTitle)
    }

    @Test
    fun matchedTextIsCappedAtSixtyFourCharacters() {
        val entry = entry("szczupak", MatchMode.Contains)
        val long = "a".repeat(300) + "szczupak" + "b".repeat(300)
        val result = scan(listOf(entry), comment(long))
        assertEquals(WatchLimits.MAX_MATCHED_CHARS, result.hits.single().matched.length)
        assertEquals(WatchLimits.MAX_MATCHED_CHARS, result.toMatch(ContentKind.Comment, "c", null, null, null)!!.matched.single().length)
    }

    @Test
    fun theFlagSaysWhetherTheSnippetIsInTheTitleOrTheBody() {
        val inTitle = scan(listOf(entry("banan")), post("banan w tytule", "tresc")).toMatch(ContentKind.Post, "p", "s", null, null)!!
        assertEquals(true, inTitle.snippetInTitle)
        val inBody = scan(listOf(entry("banan")), post("tytul", "tresc banan")).toMatch(ContentKind.Post, "p", "s", null, null)!!
        assertEquals(false, inBody.snippetInTitle)
        val both = scan(listOf(entry("banan")), post("tytul", "banan i banan")).toMatch(ContentKind.Post, "p", "s", null, null)!!
        assertEquals(false, both.snippetInTitle)
    }

    @Test
    fun highlightsAreUtf16OffsetsAfterASurrogatePair() {
        val s = scan(listOf(entry("banan")), comment(astral(0x1F600) + " banan")).snippet!!
        assertEquals(3..7, s.highlights.single())
    }
}
