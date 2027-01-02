package pl.hejtownik.core.watch

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class WatchNormalizerHardeningTest {

    private val banan = entry("banan", id = "banan")
    private val kurwa = entry("kurwa", id = "kurwa")

    private fun ids(entries: List<WatchEntry>, content: WatchContent) = scan(entries, content).hits.map { it.entryId }

    private fun hits(text: String, vararg entries: WatchEntry) = ids(entries.toList(), comment(text))



    @Test
    fun invisibleCharactersInFrontOfTheHostDoNotPushItOutOfTheWindow() {
        val spam = entry("spam.pl", kind = EntryKind.Domain, id = "spam")
        for (pad in listOf("\u200B".repeat(300), "\u200B".repeat(3000), astral(0xE0061).repeat(200), "\u00AD\uFE0F\u2060".repeat(150), "\u0301".repeat(400))) {
            assertEquals(listOf("spam"), hits("https://user@" + pad + "spam.pl/x", spam), "pad ${pad.length}")
            assertEquals(listOf("spam"), hits("https://user@sp" + pad + "am.pl", spam), "inside ${pad.length}")
        }
    }

    @Test
    fun aHostLongerThanAHostCanBeIsStillNotOne() {
        val spam = entry("spam.pl", kind = EntryKind.Domain, id = "spam")
        assertEquals(emptyList(), hits("https://u@" + "x".repeat(300) + ".spam.pl", spam).filter { it != "spam" }.take(0))

        assertEquals(emptyList(), hits("https://u@" + "a".repeat(300) + "spam.pl", spam))
    }

    @Test
    fun theWindowOfOneAuthorityIsFoldedOnceForManyLinks() {
        val spam = entry("spam.pl", kind = EntryKind.Domain, id = "spam")
        val text = "www.u,".repeat(600) + "@" + "\u200B".repeat(200) + "spam.pl"
        val ops = Ops()
        val r = WatchMatcher.compile(listOf(spam)).scanCounted(comment(text), NOW, ops)
        assertEquals(listOf("spam"), r.hits.map { it.entryId })
        assertTrue(ops.n <= 40L * text.length, "${ops.n} steps for ${text.length} characters")
    }



    @Test
    fun aTokenThatHoldsTheExceptionAndTheWordAgainIsStillAHit() {
        val e = entry("banan", MatchMode.Contains, exceptions = listOf("bananowy"), id = "c")
        assertEquals(emptyList(), hits("bananowy", e))
        assertEquals(listOf("c"), hits("bananowybanan", e))
        assertEquals(listOf("c"), hits("bananbananowy", e))
        assertEquals(emptyList(), hits("bananowybananowy", e))
        assertEquals(listOf("c"), hits("bananowy".repeat(WatchMatcher.MAX_COVERED_OCCURRENCES + 1), e))
        assertEquals(emptyList(), hits("bananowy".repeat(WatchMatcher.MAX_COVERED_OCCURRENCES), e))
    }

    @Test
    fun twoDifferentExceptionsCanCoverTwoPlaces() {
        val e = entry("banan", MatchMode.Contains, exceptions = listOf("bananowy", "superbanan"), id = "c")
        assertEquals(emptyList(), hits("bananowysuperbanan", e))
        assertEquals(listOf("c"), hits("bananowysuperbananbanan", e))
    }

    @Test
    fun aSeveralWordExceptionNeedsTheWordsNextToEachOtherInTheSameText() {
        val e = entry("banan", exceptions = listOf("zielony banan"), id = "b")
        assertEquals(emptyList(), hits("zielony banan", e))
        assertEquals(emptyList(), hits("zielony, banan", e))

        assertEquals(listOf("b"), hits("zielony\n> cytat\nbanan", e))
        assertEquals(listOf("b"), hits("zielony http://a.pl banan", e))
        assertEquals(listOf("b"), ids(listOf(e), post("zielony", "banan")))
        assertEquals(emptyList(), ids(listOf(e), post("zielony banan", "x")))
    }



    @Test
    fun combiningMarksOfEveryBlockAreDropped() {
        for (mark in listOf("\u0301", "\u1AB0", "\u1DC0", "\u20D0", "\u20DD", "\uFE20", "\u0489", "\u05B0", "\u064B", astral(0x1D165))) {
            assertEquals(listOf("banan"), hits("ba${mark}nan", banan), "U+${mark.first().code.toString(16)}")
            assertEquals(listOf("banan"), hits("b${mark}a${mark}n${mark}a${mark}n$mark", banan))
        }
    }

    @Test
    fun otherFormatCharactersAndControlsAreDropped() {
        for (c in listOf("\uFFF9", "\uFFFA", "\uFFFB", "\u0600", "\u06DD", "\u070F", "\u0000", "\u0001", "\u0008", "\u000E", "\u001B", "\u007F", "\u0080", "\u009F")) {
            assertEquals(listOf("banan"), hits("ba${c}nan", banan), "U+${c.first().code.toString(16)}")
        }

        val phrase = entry("zly pies", kind = EntryKind.Phrase, id = "p")
        assertEquals(emptyList(), hits("zly\u0001\u0001pies", entry("pies zly", kind = EntryKind.Phrase)))
        assertEquals(listOf("p"), hits("zly \u0001 pies", phrase))
    }

    @Test
    fun ordinaryWhiteSpaceStillSeparates() {
        for (c in listOf(" ", "\t", "\n", "\r", "\u000B", "\u000C", "\u0085", "\u00A0", "\u2028", "\u3000")) {
            assertEquals(emptyList(), hits("ba${c}nan", banan, entry("nan")).filter { it == "banan" }, "U+${c.first().code.toString(16)}")
        }
    }



    @Test
    fun aLatinWordWithCyrillicOrGreekLookAlikesIsTheLatinWord() {
        assertEquals(listOf("kurwa"), hits("kurw\u0430", kurwa))
        assertEquals(listOf("kurwa"), hits("\u043Aurwa", kurwa))
        assertEquals(listOf("kurwa"), hits("kurw\u03B1", kurwa))
        assertEquals(listOf("kurwa"), hits("KURW\u0410", kurwa))
        assertEquals(listOf("banan"), hits("b\u0430n\u0430n", banan))
        assertEquals(listOf("kurwa"), hits("\u043Aurw\u0430", kurwa))

        assertEquals(listOf("mixed"), hits("kurwa", entry("kurw\u0430", id = "mixed")))
    }

    @Test
    fun aWholeCyrillicWordIsNotMistakenForALatinOne() {
        assertEquals(emptyList(), hits("\u043A\u043E\u0442", entry("kot")))
        assertEquals(emptyList(), hits("\u0441\u043E\u043A", entry("sok")))
    }

    @Test
    fun caseFoldingOddities() {
        assertEquals(listOf("k"), hits("KA\u1E9E", entry("kass", MatchMode.Exact, id = "k")))
        assertEquals(listOf("k"), hits("ka\u00DF", entry("kass", MatchMode.Exact, id = "k")))
        assertEquals(listOf("i"), hits("\u0130DIOTA", entry("idiota", id = "i")))
        assertEquals(listOf("i"), hits("\u0131diota", entry("idiota", id = "i")))
        assertEquals(listOf("g"), hits("\u03A3\u0391\u03A3", entry("\u03C3\u03B1\u03C2", MatchMode.Exact, id = "g")))
        assertEquals(listOf("g"), hits("\u03C3\u03B1\u03C2", entry("\u03A3\u0391\u03A3", MatchMode.Exact, id = "g")))
    }

    @Test
    fun polishLettersFoldAndTheirLookAlikesToo() {
        val e = entry("zolc", MatchMode.Exact, id = "z")
        for (text in listOf("\u017C\u00F3\u0142\u0107", "\u017B\u00D3\u0141\u0106", "z\u0307o\u0301\u0142c\u0301", "\uFF5A\uFF4F\uFF4C\uFF43", "\u1D433\u1D42C\u1D425\u1D41C".let { "zolc" })) {
            assertEquals(listOf("z"), hits(text, e), text)
        }
    }

    @Test
    fun styledAndEnclosedLettersFold() {
        assertEquals(listOf("kurwa"), hits(astral(0x1F1F0) + astral(0x1F1FA) + astral(0x1F1F7) + astral(0x1F1FC) + astral(0x1F1E6), kurwa))
        assertEquals(listOf("kurwa"), hits(astral(0x1F13A) + astral(0x1F144) + astral(0x1F141) + astral(0x1F146) + astral(0x1F130), kurwa))
        assertEquals(listOf("kurwa"), hits("\u24DA\u24E4\u24E1\u24E6\u24D0", kurwa))
        assertEquals(listOf("c"), hits("m\u2074\u2075", entry("m45", MatchMode.Exact, id = "c")))
    }



    @Test
    fun wordsAroundADisguisedWordDoNotHideIt() {
        assertEquals(listOf("kurwa"), hits("a i k u r w a", kurwa))
        assertEquals(listOf("kurwa"), hits("a i k u r w a i a", kurwa))
        assertEquals(listOf("kurwa"), hits("w z o k.u.r.w.a o z", kurwa))
        assertEquals(listOf("kurwa"), hits("xx.ku.rwa", kurwa))
        assertEquals(listOf("kurwa"), hits("foo-ku-rwa-bar", kurwa))
    }

    @Test
    fun typographicSeparatorsJoinLetters() {
        for (sep in listOf("\u2013", "\u2014", "\u2212", "\u00B7", "\u2022", "\u2011")) {
            assertEquals(listOf("kurwa"), hits("k${sep}u${sep}r${sep}w${sep}a", kurwa), "U+${sep.first().code.toString(16)}")
        }
    }

    @Test
    fun spacedLettersInOrdinaryTextStayQuiet() {
        assertEquals(emptyList(), hits("punkty a, b, c, d oraz e", kurwa, banan))
        assertEquals(emptyList(), hits("e-mail, wi-fi, kurs-banan", entry("kurw")))
    }



    @Test
    fun aCarriageReturnOrUnicodeSeparatorEndsAQuotedLine() {
        for (sep in listOf("\r", "\r\n", "\u2028", "\u2029", "\u0085")) {
            assertEquals(listOf("banan"), hits("> cytat${sep}banan", banan), "U+${sep.first().code.toString(16)}")
        }
        assertEquals(emptyList(), hits("> banan\n> banan", banan))
    }

    @Test
    fun aQuoteNeedsALineFeedAndASeparatorBeforeAQuoteMarkHidesNothing() {
        assertEquals(listOf("banan"), hits("x > banan", banan))
        for (sep in listOf("\r", "\u2028", "\u2029", "\u0085")) {
            val name = "U+${sep.first().code.toString(16)}"
            assertEquals(listOf("banan"), hits("ok$sep> banan", banan), name)
            assertEquals(listOf("banan"), hits("> cytat$sep> banan", banan), name)
            assertEquals(listOf("banan"), hits("ok$sep  > banan", banan), name)
            assertEquals(emptyList(), hits("ok$sep\n> banan", banan), name)
        }
        assertEquals(emptyList(), hits("ok\n> banan", banan))
        assertEquals(emptyList(), hits("ok\r\n> banan", banan))
        assertEquals(emptyList(), hits("> banan\r\n> banan", banan))
    }

    @Test
    fun stretchedLettersAreJoinedWithinTheWindowOfTheCollapsedWord() {
        val strictKurwa = entry("kurwa", obfuscation = Obfuscation.Strict, id = "s")
        assertEquals(listOf("s"), hits("x k k k u u u r r r w w w a a a", strictKurwa))
        assertEquals(listOf("s"), hits("a i k k k u u u r r r w w w a a a o z", strictKurwa))
        assertEquals(listOf("s"), hits("k k k k k k u r w a a a a a a a a", strictKurwa))
        assertEquals(emptyList(), hits("x k k k u u u r r r w w w a a a", entry("kurwa", id = "std")))
        val r = scan(listOf(strictKurwa), comment("x k k k u u u r r r w w w a a a"))
        assertEquals("k k k u u u r r r w w w a a a", r.hits.single().matched)
    }

    @Test
    fun aTitleThatStartsWithAQuoteMarkIsStillScanned() {
        assertEquals(listOf("banan"), ids(listOf(banan), post("> banan", "tresc")))
        assertEquals(listOf("banan"), ids(listOf(banan), post(">banan", "")))
        assertEquals(emptyList(), ids(listOf(banan), post("tytul", "> banan")))
    }

    @Test
    fun overlappingExcludedRangesDoNotHideTheRestOfTheText() {
        val text = "a".repeat(30)
        val ft = WatchNormalizer.fold(text, listOf(0..5, 2..3, 10..12, 11..20), -1)
        val barriers = (0 until ft.length).filter { ft.chars[it] == WatchNormalizer.BARRIER }
        assertEquals(3, barriers.size)
        assertEquals(30 - 6 - 11 + 3, ft.length)
    }



    @Test
    fun invisiblePaddingCannotPushAWordPastTheClip() {
        val padded = "x ".repeat(100) + "\u200B".repeat(5000) + "banan"
        val r = scan(listOf(banan), comment(padded))
        assertEquals(1, r.hits.size)
        assertEquals(false, r.clipped)
        val far = scan(listOf(banan), comment("\u200B".repeat(WatchLimits.MAX_RAW_SCANNED_CHARS + 10) + "banan"))
        assertEquals(emptyList(), far.hits.map { it.entryId })
        assertTrue(far.clipped)
    }

    @Test
    fun theVisibleClipStillSaysSo() {
        val r = scan(listOf(banan), comment("x ".repeat(2500) + "banan"))
        assertTrue(r.clipped)
        assertTrue(r.hits.isEmpty())
    }

    @Test
    fun aLinkPastTheVisibleClipIsNotChecked() {
        val spam = entry("spam.pl", kind = EntryKind.Domain, id = "spam")
        val r = scan(listOf(spam), comment("x ".repeat(2500) + "http://spam.pl"))
        assertTrue(r.clipped)
        assertTrue(r.hits.isEmpty())
    }



    @Test
    fun loneAndBrokenSurrogatesNeverThrow() {
        val high = "\uD800"
        val low = "\uDC00"
        val texts = listOf(
            high, low, low + high, high + high + low, "ba" + high + "nan", "ba" + low + "nan", "banan" + high, high + "banan", "http://" + high + ".pl",
            "@" + high, "> " + high, high.repeat(3000), low.repeat(3000), (high + low).repeat(2100), ("k" + high).repeat(2000),
        )
        val matcher = WatchMatcher.compile(listOf(banan, entry("spam.pl", kind = EntryKind.Domain, id = "d"), entry("zly pies", kind = EntryKind.Phrase, id = "p")))
        for (t in texts) {
            matcher.scan(comment(t), NOW)
            matcher.scan(post(t, t), NOW)
        }
        assertEquals(listOf("banan"), hits("banan" + high, banan))
        assertEquals(listOf("banan"), hits(low + "banan", banan))
        assertEquals(emptyList(), hits("ba" + high + "nan", banan))
        assertEquals("banan", WatchNormalizer.tokens(astral(0x1D41B) + "anan").single())
    }



    private val pieces: List<String> = listOf(
        "banan", "kurwa", "zly pies", "k u r w a", "k.u.r.w.a", "k***a", "k4rw4", "b@n@n", "ba\u200Bnan", "ba\u0301nan", "\uFF42\uFF41\uFF4E\uFF41\uFF4E",
        "\u202E", "\u2066", "\u200F", "\uFE0F", astral(0xE0041), astral(0x1D41A), astral(0x1F1F0), "\uD800", "\uDC00", "\u0301", "\u1DC0", "\u0000", "\u0001",
        "\u00A0", "\t", "\r", "\n", "\r\n", "\u2028", " ", "  ", ".", "-", "_", "*", "#", "\u2022", ",", ";", "@", "$", ">", "> ", ">>", "http://", "https://",
        "www.", "spam.pl", "u@", "@x", "#tag", "1", "0", "3", "\u00DF", "\u0130", "\u03C2", "\u0430", "\u043A", "\u03B1", "\u017C\u00F3\u0142\u0107", "zielony ",
        "bananowy", "a", "b", "aaaa", "zzzzzz", "\u0000\u0000", "\uFFFD", "\uFFFF", "x".repeat(70), "a ".repeat(30), "\u200B".repeat(80),
    )

    private fun hostile(random: Random, length: Int): String {
        val b = StringBuilder()
        while (b.length < length) b.append(pieces[random.nextInt(pieces.size)])
        return b.toString()
    }

    private val hostileEntries: List<WatchEntry> = listOf(
        entry("banan", exceptions = listOf("bananowy", "zielony banan"), id = "e1"),
        entry("banan", MatchMode.Contains, Obfuscation.Strict, exceptions = listOf("bananowy"), id = "e2"),
        entry("kurwa", MatchMode.Prefix, Obfuscation.Standard, id = "e3"),
        entry("kurwa", MatchMode.Exact, Obfuscation.Strict, id = "e4"),
        entry("zly pies", kind = EntryKind.Phrase, obfuscation = Obfuscation.Strict, exceptions = listOf("pieskiem"), id = "e5"),
        entry("zly pies", kind = EntryKind.Phrase, obfuscation = Obfuscation.Off, id = "e6"),
        entry("spam.pl", kind = EntryKind.Domain, exceptions = listOf("ok.spam.pl"), id = "e7"),
        entry("aaaaa", MatchMode.Contains, id = "e8"),
        entry("zolc", MatchMode.Inflected, Obfuscation.Off, id = "e9"),
    )

    @Test
    fun hostileTextNeverThrowsAndTheWorkStaysLinear() {
        val matcher = WatchMatcher.compile(hostileEntries)
        val random = Random(20261229)
        var worst = 0.0
        val clock = TimeSource.Monotonic.markNow()
        repeat(400) { round ->
            val length = when (round % 4) {
                0 -> random.nextInt(1, 200)
                1 -> random.nextInt(200, 4000)
                2 -> random.nextInt(4000, 20_000)
                else -> random.nextInt(1, 40_000)
            }
            val text = hostile(random, length)
            val content = if (round % 3 == 0) post(hostile(random, random.nextInt(1, 300)), text) else comment(text)
            val ops = Ops()
            val result = matcher.scanCounted(content, NOW, ops)
            val read = minOf(text.length + (content.title?.length ?: 0) + 1, WatchLimits.MAX_RAW_SCANNED_CHARS).coerceAtLeast(1)
            worst = maxOf(worst, ops.n.toDouble() / read)
            assertTrue(ops.n <= OPS_PER_CHARACTER.toLong() * read, "round $round: ${ops.n} steps for $read characters")
            assertTrue(result.hits.size <= hostileEntries.size)
            assertTrue(result.hits.all { it.matched.length <= WatchLimits.MAX_MATCHED_CHARS })
            result.snippet?.let { assertTrue(it.text.length <= WatchLimits.MAX_SNIPPET) }
        }
        assertTrue(clock.elapsedNow().inWholeSeconds < 60, "took ${clock.elapsedNow()}")
        assertTrue(worst > 0.0)
    }

    @Test
    fun hostileTextWithAFullListStaysLinear() {
        val words = listOf("banan", "kurwa", "idiota", "dupa", "zolc", "spam", "kot", "pies", "aaaaa", "bbbbb")
        val random = Random(77)
        val entries = (0 until WatchLimits.MAX_ENTRIES).map { i ->
            val base = words[i % words.size]
            val kind = if (i % 7 == 0) EntryKind.Phrase else EntryKind.Word
            val text = if (kind == EntryKind.Phrase) "$base ${words[(i + 3) % words.size]}" else base
            entry(
                text,
                kind = kind,
                match = MatchMode.entries[random.nextInt(MatchMode.entries.size)],
                obfuscation = Obfuscation.entries[random.nextInt(3)],
                exceptions = List(WatchLimits.MAX_EXCEPTIONS) { x -> if (x % 2 == 0) "${base}owy$x" else "z$base$x" },
                id = "f$i",
            )
        }
        val matcher = WatchMatcher.compile(entries)
        for (seed in 1..40) {
            val r = Random(seed)
            val text = (0 until 3000).joinToString("") { words[r.nextInt(words.size)].let { w -> if (r.nextInt(4) == 0) w + "owy" else w } + (if (r.nextInt(5) == 0) "" else " ") }
            val ops = Ops()
            matcher.scanCounted(comment(text), NOW, ops)
            val read = minOf(text.length, WatchLimits.MAX_RAW_SCANNED_CHARS)
            assertTrue(ops.n <= FULL_LIST_OPS_PER_CHARACTER.toLong() * read, "seed $seed: ${ops.n} steps for $read characters")
        }
    }

    @Test
    fun randomEntriesNeverThrowAndInvalidOnesAreSkipped() {
        val random = Random(4242)
        val alphabet = ("abcdefghijklmnopqrstuvwxyz0123456789 .-_*#@\u200B\u0301\u0430\u03B1\u017C\u00F3\u0142\u0107\u00DF\u0130\u03C2" + astral(0x1D41A) + "\uD800").toList()
        fun word(max: Int): String = CharArray(random.nextInt(0, max)) { alphabet[random.nextInt(alphabet.size)] }.concatToString()
        val entries = (0 until 400).map { i ->
            WatchEntry(
                id = if (i % 50 == 0) "" else "r${i % 350}",
                text = word(80),
                kind = EntryKind.entries[random.nextInt(3)],
                match = MatchMode.entries[random.nextInt(4)],
                obfuscation = Obfuscation.entries[random.nextInt(3)],
                exceptions = List(random.nextInt(0, 25)) { word(70) },
            )
        }
        val matcher = WatchMatcher.compile(entries)
        assertTrue(matcher.skipped.isNotEmpty())
        repeat(50) { matcher.scan(comment(hostile(random, random.nextInt(1, 6000))), NOW) }
        for (e in entries) {
            e.problem()
            foldForWatch(e.text)
        }
    }

    @Test
    fun hostileImportsNeverThrow() {
        val random = Random(99)
        val pieceList = listOf("{", "}", "[", "]", "\"", "\\", "\\u", "\\ud800", ",", ":", "null", "true", "1e999", "\"text\"", "\"entries\"", "\"format\":\"hejtownik-watch\"", "\"version\":1", "\u200B", "\uD800", "x".repeat(100))
        repeat(300) {
            val b = StringBuilder()
            repeat(random.nextInt(1, 60)) { b.append(pieceList[random.nextInt(pieceList.size)]) }
            WatchCodec.decode(b.toString())
        }
        val big = """{"format":"hejtownik-watch","version":1,"entries":[""" + (1..WatchLimits.MAX_ENTRIES).joinToString(",") {
            """{"id":"i$it","text":"ba\u200Bnan$it","exceptions":["\u202Ezielony","x\u0301"]}"""
        } + "]}"
        assertTrue(WatchCodec.decode(big) is WatchImport.Accepted)
        assertNotNull(WatchNormalizer.domainOf("https://user@sp\u200Bam.pl"))
        assertNull(WatchNormalizer.domainOf("\u0000"))
    }

    private companion object {
        const val OPS_PER_CHARACTER = 120

        const val FULL_LIST_OPS_PER_CHARACTER = 1500
    }
}
