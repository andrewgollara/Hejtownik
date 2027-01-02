package pl.hejtownik.core.watch

import pl.hejtownik.core.words.SensitiveWords
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WatchStarterSetTest {

    @Test
    fun everyEntryIsValidAndToActExceptTheAmbiguousOnes() {
        val entries = WatchStarterSet.entries()
        assertTrue(entries.isNotEmpty())
        assertTrue(entries.size <= WatchLimits.MAX_ENTRIES)
        for (e in entries) {
            assertEquals(null, e.problem(), e.text)
            assertTrue(e.id.startsWith(WatchStarterSet.ID_PREFIX))
            assertEquals(WatchScope.Both, e.scope)
            if (e.text in WatchStarterSet.AMBIGUOUS) {
                assertEquals(WatchIntent.Watch, e.intent, e.text)
                assertEquals(WatchSeverity.Info, e.severity, e.text)
            } else {
                assertEquals(WatchIntent.Act, e.intent, e.text)
                assertEquals(WatchSeverity.Warn, e.severity, e.text)
            }
        }
        assertEquals(entries.size, entries.map { it.id }.toSet().size)
    }

    @Test
    fun theAmbiguousWordsNeverFireAtActAndWarnAndTheDroppedOnesAreNotShipped() {
        assertEquals(setOf("suka", "suki", "szmata", "szmaty", "cholera", "frajer"), WatchStarterSet.AMBIGUOUS)
        assertEquals(setOf("pedal", "pedaly"), WatchStarterSet.DROPPED)
        val byText = WatchStarterSet.entries().associateBy { it.text }
        for (word in listOf("suka", "suki", "szmata", "cholera", "frajer")) {
            val e = byText.getValue(word)
            assertEquals(WatchIntent.Watch, e.intent, word)
            assertEquals(WatchSeverity.Info, e.severity, word)
        }
        for (word in WatchStarterSet.DROPPED) assertFalse(word in byText, word)
        val matcher = WatchMatcher.compile(WatchStarterSet.entries())
        for (text in listOf("rower ma pedal", "pedaly", "to szmata do kurzu", "cholera jasna", "ale z niego frajer")) {
            val scan = matcher.scan(comment(text), NOW)
            assertTrue(scan.hits.none { it.severity >= WatchSeverity.Warn || it.intent == WatchIntent.Act }, text)
        }
    }

    @Test
    fun kretynDebilAndCwelAreMatchedByTheFullWordWithTheirInflectedForms() {
        val byText = WatchStarterSet.entries().associateBy { it.text }
        for (word in listOf("kretyn", "debil", "cwel")) assertEquals(MatchMode.Prefix, byText.getValue(word).match, word)
        val matcher = WatchMatcher.compile(WatchStarterSet.entries())
        for (text in listOf("kretyna", "kretynem", "debilu", "debile", "cwelu", "cwela", "ty cwelu jeden")) {
            assertTrue(matcher.scan(comment(text), NOW).hits.isNotEmpty(), text)
        }
        for (text in listOf("kret", "kretowisko", "debiut", "debiutant", "cwal", "cwiek")) {
            assertTrue(matcher.scan(comment(text), NOW).hits.isEmpty(), text)
        }
    }

    @Test
    fun everyWordOfTheProfanityCategoryExceptTheDroppedOnesIsCoveredByTheSet() {
        val matcher = WatchMatcher.compile(WatchStarterSet.entries())
        assertEquals(emptyList(), matcher.skipped)
        for (word in SensitiveWords.words(SensitiveWords.Category.Profanity)) {
            val hits = matcher.scan(comment(word), NOW).hits.isNotEmpty()
            assertEquals(word !in WatchStarterSet.DROPPED, hits, word)
        }
    }

    @Test
    fun noWordIsListedTwice() {
        val texts = WatchStarterSet.entries().map { it.text }
        assertEquals(texts.size, texts.toSet().size)
    }

    @Test
    fun theSetRoundTripsThroughTheCodec() {
        val entries = WatchStarterSet.entries()
        val back = WatchCodec.decode(WatchCodec.encode(entries)) as WatchImport.Accepted
        assertEquals(entries, back.entries)
    }
}
