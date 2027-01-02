package pl.hejtownik.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchCodecTest {

    private fun accepted(text: String) = assertIs<WatchImport.Accepted>(WatchCodec.decode(text))

    private fun rejected(text: String) = assertIs<WatchImport.Rejected>(WatchCodec.decode(text)).reason

    private fun file(vararg entries: String) = """{"format":"hejtownik-watch","version":1,"entries":[${entries.joinToString(",")}]}"""

    @Test
    fun roundTripKeepsEveryField() {
        val list = listOf(
            entry("banan", exceptions = listOf("bananowy", "zielony banan"), severity = WatchSeverity.Alert, intent = WatchIntent.Act, id = "a")
                .copy(note = "uwaga \"cytat\" \u017c\u00f3\u0142\u0107"),
            entry("zly pies", MatchMode.Exact, Obfuscation.Strict, EntryKind.Phrase, scope = WatchScope.Comments, id = "b"),
            entry("spam.pl", kind = EntryKind.Domain, enabled = false, id = "c"),
        )
        val back = accepted(WatchCodec.encode(list))
        assertEquals(0, back.skipped)
        assertEquals(list, back.entries)
    }

    @Test
    fun snoozeIsNeverExported() {
        val text = WatchCodec.encode(listOf(entry("banan", snoozeUntil = NOW)))
        assertFalse("snooze" in text)
        assertNull(accepted(text).entries.single().snoozeUntil)
    }

    @Test
    fun exportHasTheDocumentedShape() {
        val text = WatchCodec.encode(listOf(entry("banan", id = "a")))
        assertTrue(text.startsWith("""{"format":"hejtownik-watch","version":1,"entries":[{"id":"a","text":"banan""""), text)
    }

    @Test
    fun aFullListOfTypicalEntriesFitsTheImportLimit() {
        val list = (1..WatchLimits.MAX_ENTRIES).map { entry("slowo$it", id = "id-$it-xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx") }
        val text = WatchCodec.encode(list)
        assertTrue(text.encodeToByteArray().size < WatchLimits.MAX_IMPORT_BYTES, "${text.length} bytes")
        assertEquals(300, accepted(text).entries.size)
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val r = accepted(
            """{"format":"hejtownik-watch","version":1,"extra":{"a":1},"entries":[{"id":"a","text":"banan","color":"red","future":[1,2]}]}""",
        )
        assertEquals(listOf("banan"), r.entries.map { it.text })
        assertEquals(0, r.skipped)
    }

    @Test
    fun missingFieldsTakeTheDefaults() {
        val e = accepted(file("""{"text":"banan"}""")).entries.single()
        assertEquals("import-1", e.id)
        assertEquals(MatchMode.Inflected, e.match)
        assertEquals(WatchSeverity.Warn, e.severity)
        assertEquals(WatchIntent.Watch, e.intent)
        assertEquals(WatchScope.Both, e.scope)
        assertEquals(Obfuscation.Standard, e.obfuscation)
        assertTrue(e.enabled)
        val phrase = accepted(file("""{"text":"zly pies","kind":"phrase"}""")).entries.single()
        assertEquals(MatchMode.Exact, phrase.match)
    }

    @Test
    fun aBadEntryIsSkippedAndCountedTheRestStays() {
        val r = accepted(
            file(
                """{"id":"a","text":"banan"}""",
                """{"id":"b","text":"x"}""",
                """{"id":"c","text":"banan","kind":"nope"}""",
                """{"id":"d","text":5}""",
                """"not an object"""",
                """{"id":"e","text":"kotek","exceptions":"bananowy"}""",
                """{"id":"f","text":"kotek","enabled":"yes"}""",
                """{"id":"g","text":"kotek","exceptions":[1]}""",
                """{"id":7,"text":"kotek"}""",
                """{"id":"h","text":"rower"}""",
            ),
        )
        assertEquals(listOf("a", "h"), r.entries.map { it.id })
        assertEquals(8, r.skipped)
    }

    @Test
    fun duplicateIdsKeepTheFirst() {
        val r = accepted(file("""{"id":"a","text":"banan"}""", """{"id":"a","text":"kotek"}""", """{"id":"b","text":"rower"}"""))
        assertEquals(listOf("banan", "rower"), r.entries.map { it.text })
        assertEquals(1, r.skipped)
    }

    @Test
    fun fieldLimitsSkipTheEntry() {
        val long = "a".repeat(WatchLimits.MAX_TEXT + 1)
        val manyExceptions = (1..WatchLimits.MAX_EXCEPTIONS + 1).joinToString(",") { "\"x$it\"" }
        val r = accepted(
            file(
                """{"id":"a","text":"$long"}""",
                """{"id":"b","text":"banan","exceptions":[$manyExceptions]}""",
                """{"id":"c","text":"banan","note":"${"n".repeat(WatchLimits.MAX_NOTE + 1)}"}""",
                """{"id":"d","text":"banan","kind":"phrase"}""",
                """{"id":"e","text":"kot","match":"contains"}""",
                """{"id":"${"i".repeat(WatchLimits.MAX_ID + 1)}","text":"banan"}""",
                """{"id":"ok","text":"banan"}""",
            ),
        )
        assertEquals(listOf("ok"), r.entries.map { it.id })
        assertEquals(6, r.skipped)
    }

    @Test
    fun theEntryLimitRefusesTheWholeFile() {
        val ok = (1..WatchLimits.MAX_ENTRIES).map { """{"id":"i$it","text":"w$it"}""" }
        assertEquals(300, accepted(file(*ok.toTypedArray())).entries.size)
        val tooMany = ok + """{"id":"x","text":"banan"}"""
        assertEquals(WatchImportError.TooManyEntries, rejected(file(*tooMany.toTypedArray())))
    }

    @Test
    fun theSizeLimitRefusesTheWholeFile() {
        val big = """{"id":"a","text":"banan","note":"${"n".repeat(WatchLimits.MAX_IMPORT_BYTES)}"}"""
        assertEquals(WatchImportError.TooLarge, rejected(file(big)))
        val exact = file() + " ".repeat(WatchLimits.MAX_IMPORT_BYTES - file().length)
        assertEquals(WatchLimits.MAX_IMPORT_BYTES, exact.length)
        accepted(exact)
    }

    @Test
    fun theSizeLimitCountsBytesNotCharacters() {
        val padding = "\u017c".repeat(WatchLimits.MAX_IMPORT_BYTES / 2 + 1)
        assertTrue(padding.length < WatchLimits.MAX_IMPORT_BYTES)
        assertEquals(WatchImportError.TooLarge, rejected("""{"format":"hejtownik-watch","version":1,"entries":[],"x":"$padding"}"""))
    }

    @Test
    fun hostileShapesAreRefusedNotCrashed() {
        assertEquals(WatchImportError.NotJson, rejected("not json at all"))
        assertEquals(WatchImportError.NotJson, rejected(""))
        assertEquals(WatchImportError.NotJson, rejected("""{"format":"hejtownik-watch","version":1,"entries":[}"""))
        assertEquals(WatchImportError.WrongFormat, rejected("[]"))
        assertEquals(WatchImportError.WrongFormat, rejected("42"))
        assertEquals(WatchImportError.WrongFormat, rejected("""{"format":"other","version":1,"entries":[]}"""))
        assertEquals(WatchImportError.WrongFormat, rejected("""{"version":1,"entries":[]}"""))
        assertEquals(WatchImportError.WrongFormat, rejected("""{"format":"hejtownik-watch","entries":[]}"""))
        assertEquals(WatchImportError.WrongFormat, rejected("""{"format":"hejtownik-watch","version":"1","entries":[]}"""))
        assertEquals(WatchImportError.WrongFormat, rejected("""{"format":"hejtownik-watch","version":1,"entries":{}}"""))
        assertEquals(WatchImportError.WrongFormat, rejected("""{"format":"hejtownik-watch","version":1}"""))
        assertEquals(WatchImportError.UnsupportedVersion, rejected("""{"format":"hejtownik-watch","version":2,"entries":[]}"""))
    }

    @Test
    fun deeplyNestedInputIsRefusedWithoutOverflowing() {
        val deep = "[".repeat(30_000)
        assertEquals(WatchImportError.NotJson, rejected(deep))
        val nested = """{"format":"hejtownik-watch","version":1,"entries":[],"x":${"[".repeat(5_000)}${"]".repeat(5_000)}}"""
        assertEquals(WatchImportError.NotJson, rejected(nested))
    }

    @Test
    fun anEmptyListRoundTrips() {
        assertEquals(emptyList(), accepted(WatchCodec.encode(emptyList())).entries)
    }

    @Test
    fun theSameFileTwiceGivesTheSameEntries() {
        val text = WatchCodec.encode(listOf(entry("banan", id = "a"), entry("kotek", id = "b")))
        assertEquals(accepted(text).entries, accepted(text).entries)
    }

    @Test
    fun aRegularExpressionIsJustText() {
        val e = accepted(file("""{"id":"a","text":".*banan.*"}""")).entries.single()
        val hit = scan(listOf(e), comment("xx banan yy")).hits
        assertEquals(1, hit.size)
        assertTrue(scan(listOf(e), comment("a.*b")).hits.isEmpty())
    }

    @Test
    fun importStripsInvisibleAndBidiCharactersFromTextExceptionsAndNote() {
        val text = "ba\u200Bnan\u202E"
        val json = """{"id":"a","text":"$text","exceptions":["zie\u200Dlony\uFEFF banan"],"note":"\u2066uwaga\u00AD"}"""
        val e = accepted(file(json)).entries.single()
        assertEquals("banan", e.text)
        assertEquals(listOf("zielony banan"), e.exceptions)
        assertEquals("uwaga", e.note)
    }

    @Test
    fun anEntryThatIsOnlyInvisibleCharactersIsSkipped() {
        val back = accepted(file("""{"id":"a","text":"\u200B\u200B\u200B"}""", """{"id":"b","text":"banan"}"""))
        assertEquals(listOf("banan"), back.entries.map { it.text })
        assertEquals(1, back.skipped)
    }
}
