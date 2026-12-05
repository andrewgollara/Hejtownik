package pl.hejtownik.core.markup

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun parse(spec: String): Triple<String, Int, Int> {
    val a = spec.indexOf('‹')
    if (a >= 0) {
        val b = spec.indexOf('›')
        val text = spec.replace("‹", "").replace("›", "")
        return Triple(text, a, b - 1)
    }
    val c = spec.indexOf('¦')
    return Triple(spec.replace("¦", ""), c, c)
}

private fun show(e: MarkupEdit): String =
    if (e.start == e.end) e.text.substring(0, e.start) + "¦" + e.text.substring(e.end)
    else e.text.substring(0, e.start) + "‹" + e.text.substring(e.start, e.end) + "›" + e.text.substring(e.end)

private fun run(spec: String, action: (String, Int, Int) -> MarkupEdit): String {
    val (t, s, e) = parse(spec)
    return show(action(t, s, e))
}

class MarkupFormatTest {
    @Test
    fun boldWrapsAndUnwrapsASelection() {
        assertEquals("a **‹b›** c", run("a ‹b› c", MarkupFormat::toggleBold))
        assertEquals("a ‹b› c", run("a **‹b›** c", MarkupFormat::toggleBold))
        assertEquals("a ‹b› c", run("a ‹**b**› c", MarkupFormat::toggleBold))
    }

    @Test
    fun italicStrikeSpoilerAndCodeUseTheSitesMarks() {
        assertEquals("*‹x›*", run("‹x›", MarkupFormat::toggleItalic))
        assertEquals("~~‹x›~~", run("‹x›", MarkupFormat::toggleStrike))
        assertEquals("||‹x›||", run("‹x›", MarkupFormat::toggleSpoiler))
        assertEquals("`‹x›`", run("‹x›", MarkupFormat::toggleInlineCode))
    }

    @Test
    fun boldAndItalicCombineAndComeApartAgain() {
        val both = run("‹x›", MarkupFormat::toggleBold).let { show(MarkupFormat.toggleItalic(parse(it).first, parse(it).second, parse(it).third)) }
        assertEquals("***‹x›***", both)
        assertEquals("**‹x›**", run("***‹x›***", MarkupFormat::toggleItalic))
        assertEquals("*‹x›*", run("***‹x›***", MarkupFormat::toggleBold))
        assertEquals("***‹x›***", run("**‹x›**", MarkupFormat::toggleItalic))
    }

    @Test
    fun selectionEdgesLoseTheirSpacesSoTheMarksTouchTheText() {
        assertEquals(" **‹ab›** ", run(" ‹ab› ", MarkupFormat::toggleBold))
        assertEquals("x **‹a b›** y", run("x‹ a b ›y", MarkupFormat::toggleBold))
    }

    @Test
    fun aCaretOnAWordFormatsTheWord() {
        assertEquals("ala **‹ma›** kota", run("ala m¦a kota", MarkupFormat::toggleBold))
        assertEquals("ala m¦a kota", run("ala **m¦a** kota", MarkupFormat::toggleBold))
    }

    @Test
    fun aCaretBetweenWordsInsertsAnEmptyPairWithTheCaretInside() {
        assertEquals("a **¦** b", run("a ¦ b", MarkupFormat::toggleBold))
        assertEquals("**¦**", run("¦", MarkupFormat::toggleBold))
        assertEquals("¦", run("**¦**", MarkupFormat::toggleBold))
        assertEquals("~~¦~~", run("¦", MarkupFormat::toggleStrike))
    }

    @Test
    fun aCaretInsideASpanOfSeveralWordsTakesTheWholeSpanOff() {
        assertEquals("ala m¦a", run("**ala m¦a**", MarkupFormat::toggleBold))
        assertEquals("ala ¦ma", run("**ala ¦ma**", MarkupFormat::toggleBold))
        assertEquals("ala ¦ma kota", run("*ala ¦ma* kota", MarkupFormat::toggleItalic))
        assertEquals("a b¦ c", run("||a b¦|| c", MarkupFormat::toggleSpoiler))
    }

    @Test
    fun theTogglesRoundTripAcrossAllMarks() {
        for (mark in InlineMark.entries) {
            for (spec in listOf("‹x›", "a ‹bc› d", "‹zażółć gęślą›", "‹😀›", "pre ‹x y› post")) {
                val (t, s, e) = parse(spec)
                val on = MarkupFormat.toggle(t, s, e, mark)
                assertTrue(on.changed, "$mark $spec")
                val off = MarkupFormat.toggle(on.text, on.start, on.end, mark)
                assertEquals(t, off.text, "$mark $spec")
                assertEquals(s, off.start, "$mark $spec start")
                assertEquals(e, off.end, "$mark $spec end")
            }
        }
    }

    @Test
    fun inlineCodePicksAFenceLongerThanAnyBacktickRun() {
        assertEquals("``‹a`b›``", run("‹a`b›", MarkupFormat::toggleInlineCode))
        assertEquals("`` ‹`a› ``", run("‹`a›", MarkupFormat::toggleInlineCode))
    }

    @Test
    fun aMultiLineSelectionIsFormattedLineByLineAndLeavesBlockMarkersAlone() {
        assertEquals("‹**a**\n**b**›", run("‹a\nb›", MarkupFormat::toggleBold))
        val edit = MarkupFormat.toggleBold("- a\n> b\n\nc", 0, 10)
        assertEquals("- **a**\n> **b**\n\n**c**", edit.text)
        assertEquals("- a\n> b\n\nc", MarkupFormat.toggleBold(edit.text, edit.start, edit.end).text)
    }

    @Test
    fun aSpoilerOverLinesBecomesOnePerLineWithANotice() {
        val e = MarkupFormat.toggleSpoiler("a\nb", 0, 3)
        assertEquals("||a||\n||b||", e.text)
        assertEquals(MarkupNotice.SpoilerPerLine, e.notice)
        assertNull(MarkupFormat.toggleSpoiler("a b", 0, 3).notice)
    }

    @Test
    fun aSpoilerTooLongOrContainingMarkersIsNotWritten() {
        val long = "a".repeat(501)
        val e = MarkupFormat.toggleSpoiler(long, 0, long.length)
        assertFalse(e.changed)
        assertEquals(MarkupNotice.SpoilerTooLong, e.notice)
        assertEquals(long, e.text)
        assertEquals("a".repeat(500).length + 4, MarkupFormat.toggleSpoiler("a".repeat(500), 0, 500).text.length)
        val h = MarkupFormat.toggleSpoiler("a||b", 0, 4)
        assertFalse(h.changed)
        assertEquals(MarkupNotice.SpoilerHasMarker, h.notice)
    }

    @Test
    fun quoteTogglesPerLineAndKeepsParagraphsInOneQuote() {
        assertEquals("‹> a›", run("‹a›", MarkupFormat::toggleQuote))
        assertEquals("‹a›", run("‹> a›", MarkupFormat::toggleQuote))
        assertEquals("‹> a\n>\n> b›", run("‹a\n\nb›", MarkupFormat::toggleQuote))
        assertEquals("‹a\n\nb›", run("‹> a\n>\n> b›", MarkupFormat::toggleQuote))

    }

    @Test
    fun bulletsAndNumbersConvertBetweenEachOtherAndRenumber() {
        assertEquals("‹- a\n- b›", run("‹a\nb›", MarkupFormat::toggleBullets))
        assertEquals("‹a\nb›", run("‹- a\n- b›", MarkupFormat::toggleBullets))
        assertEquals("‹1. a\n2. b\n3. c›", run("‹a\nb\nc›", MarkupFormat::toggleNumbers))
        assertEquals("‹- a\n- b›", run("‹1. a\n2. b›", MarkupFormat::toggleBullets))
        assertEquals("‹1. a\n2. b›", run("‹- a\n- b›", MarkupFormat::toggleNumbers))
        assertEquals("‹a\nb›", run("‹1. a\n2. b›", MarkupFormat::toggleNumbers))
        assertEquals("‹> - a›", run("‹> a›", MarkupFormat::toggleBullets))
    }

    @Test
    fun aListOnlyTouchesTheLinesTheSelectionReaches() {
        assertEquals("a\n‹- b›\nc", run("a\n‹b›\nc", MarkupFormat::toggleBullets))
        assertEquals("a\n‹- b›\nc", run("a\nb¦\nc", MarkupFormat::toggleBullets))

        assertEquals("‹- a›\nb", MarkupFormat.toggleBullets("a\nb", 0, 2).let { show(it) })
    }

    @Test
    fun codeBlockFencesTheLinesAndTogglesOff() {
        assertEquals("```\n‹a\nb›\n```", run("‹a\nb›", MarkupFormat::toggleCodeBlock))
        assertEquals("‹a\nb›", run("```\n‹a\nb›\n```", MarkupFormat::toggleCodeBlock))
        assertEquals("```\n¦\n```", run("¦", MarkupFormat::toggleCodeBlock))
        assertEquals("````\n‹a ``` b›\n````", run("‹a ``` b›", MarkupFormat::toggleCodeBlock))
        assertEquals("x\n```\n‹y›\n```\nz", run("x\n‹y›\nz", MarkupFormat::toggleCodeBlock))
    }

    @Test
    fun aLinkWrapsTheSelectionAndEscapesTheLabel() {
        val e = MarkupFormat.insertLink("see here now", 4, 8, "example.com")
        assertNotNull(e)
        assertEquals("see [here](https://example.com) now", e.text)
        assertEquals(e.text.indexOf(" now"), e.end)
        val b = MarkupFormat.insertLink("x", 0, 1, "https://a.pl/", "a [b] c\\d")
        assertEquals("[a \\[b\\] c\\\\d](https://a.pl/)", b!!.text)
        assertEquals("[a.pl/](https://a.pl/)", MarkupFormat.insertLink("", 0, 0, "https://a.pl/")!!.text)
        assertEquals("[b](https://x.pl/q)", MarkupFormat.insertLink("[a](https://a.pl)", 1, 1, "https://x.pl/q", "b")!!.text)
    }

    @Test
    fun aHostileAddressWritesNothing() {
        assertNull(MarkupFormat.insertLink("a", 0, 1, "javascript:alert(1)"))
        assertNull(MarkupFormat.insertLink("a", 0, 1, ""))
    }

    @Test
    fun unlinkKeepsTheLabel() {
        assertEquals("a b c", MarkupFormat.unlink("a [b](https://x.pl) c", 4, 4).text)
        assertEquals("a b c", MarkupFormat.unlink("a b c", 2, 2).text)
        assertEquals(null, MarkupFormat.linkAt("![img](https://x.pl/a.png)", 3, 3))
    }

    @Test
    fun stateReportsTheMarksAtTheSelection() {
        val t = "**b** *i* ~~s~~ ||p|| `c`\n> q\n- l\n1. n"
        fun at(word: String) = t.indexOf(word) + 1
        assertTrue(MarkupFormat.stateAt(t, at("b"), at("b")).bold)
        assertFalse(MarkupFormat.stateAt(t, at("b"), at("b")).italic)
        assertTrue(MarkupFormat.stateAt(t, at("i"), at("i")).italic)
        assertTrue(MarkupFormat.stateAt(t, at("s"), at("s")).strike)
        assertTrue(MarkupFormat.stateAt(t, at("p"), at("p")).spoiler)
        assertTrue(MarkupFormat.stateAt(t, at("c"), at("c")).code)
        assertTrue(MarkupFormat.stateAt(t, at("q"), at("q")).quote)
        assertTrue(MarkupFormat.stateAt(t, at("l"), at("l")).bullets)
        assertTrue(MarkupFormat.stateAt(t, at("n"), at("n")).numbers)
        assertEquals(MarkupState(), MarkupFormat.stateAt("plain", 2, 2))
        assertTrue(MarkupFormat.stateAt("```\ncode\n```", 5, 5).codeBlock)
        assertFalse(MarkupFormat.stateAt("```\ncode\n```\nafter", 15, 15).codeBlock)
        assertTrue(MarkupFormat.stateAt("[a](https://x.pl)", 1, 1).link)
        assertTrue(MarkupFormat.stateAt("**ab**", 0, 6).bold)
    }

    @Test
    fun selectionsAreClampedOrderedAndNeverSplitASurrogatePair() {
        val smile = "a😀b"
        val e = MarkupFormat.toggleBold(smile, 2, 2)
        assertEquals("a**😀**b", e.text)
        assertEquals("**a**", MarkupFormat.toggleBold("a", -5, 99).text)
        assertEquals("**a**", MarkupFormat.toggleBold("a", 1, 0).text)
        val half = MarkupFormat.toggleBold(smile, 2, 3)
        assertTrue(half.text.contains("**😀**"))
    }

    @Test
    fun carriageReturnsAreFoldedToNewlines() {
        assertEquals("- a\n- b", MarkupFormat.toggleBullets("a\r\nb", 0, 4).text)
    }

    @Test
    fun mixedLinesGetTheMarkAndMarkedOnesAreLeft() {
        assertEquals("**a**\n**b**", MarkupFormat.toggleBold("**a**\nb", 0, 7).text)
    }

    @Test
    fun noActionEverThrowsAndTheResultStaysInsideTheText() {
        val random = Random(20261205)
        val alphabet = listOf("a", "b", " ", "\n", "*", "**", "~~", "||", "`", "```", "> ", "- ", "1. ", "[x](https://y.pl)", "😀", "\\", "@ala", "#kot", "\r\n", "́")
        repeat(10_000) {
            val text = buildString { repeat(random.nextInt(0, 14)) { append(alphabet[random.nextInt(alphabet.size)]) } }
            val a = random.nextInt(-2, text.length + 3)
            val b = random.nextInt(-2, text.length + 3)
            val results = listOf(
                MarkupFormat.toggleBold(text, a, b),
                MarkupFormat.toggleItalic(text, a, b),
                MarkupFormat.toggleStrike(text, a, b),
                MarkupFormat.toggleSpoiler(text, a, b),
                MarkupFormat.toggleInlineCode(text, a, b),
                MarkupFormat.toggleQuote(text, a, b),
                MarkupFormat.toggleBullets(text, a, b),
                MarkupFormat.toggleNumbers(text, a, b),
                MarkupFormat.toggleCodeBlock(text, a, b),
                MarkupFormat.unlink(text, a, b),
                MarkupFormat.insertLink(text, a, b, "https://z.pl/a b") ?: MarkupEdit(text, 0, 0),
            )
            for (r in results) {
                assertTrue(r.start in 0..r.end && r.end <= r.text.length, "selection out of range for '$text' ($a,$b): $r")
                assertTrue(r.text.length <= text.length * 3 + 2200, "output grew too much")
                if (r.start in 1 until r.text.length) assertFalse(r.text[r.start - 1].isHighSurrogate() && r.text[r.start].isLowSurrogate(), "split pair at start")
            }
            MarkupFormat.stateAt(text, a, b)
        }
    }

    @Test
    fun aMentionOrHashtagNextToAMarkIsLeftIntact() {
        assertEquals("**@ala** pisze", MarkupFormat.toggleBold("@ala pisze", 0, 4).text)
        assertEquals("@ala pisze", MarkupFormat.toggleBold("**@ala** pisze", 2, 6).text)
        assertEquals("||#kot||", MarkupFormat.toggleSpoiler("#kot", 0, 4).text)
        assertEquals("> @ala", MarkupFormat.toggleQuote("@ala", 0, 4).text)
    }

    private fun hasLoneSurrogate(t: String): Boolean {
        var i = 0
        while (i < t.length) {
            val c = t[i]
            if (c.isHighSurrogate()) {
                if (i + 1 >= t.length || !t[i + 1].isLowSurrogate()) return true
                i++
            } else if (c.isLowSurrogate()) return true
            i++
        }
        return false
    }

    @Test
    fun noActionLeavesHalfASurrogatePairInTextOrSelection() {
        val random = Random(77)
        val alphabet = listOf("a", " ", "\n", "😀", "👨‍👩", "*", "||", "`", "> ", "- ", "́")
        repeat(10_000) {
            val text = buildString { repeat(random.nextInt(0, 12)) { append(alphabet[random.nextInt(alphabet.size)]) } }
            val a = random.nextInt(-1, text.length + 2)
            val b = random.nextInt(-1, text.length + 2)
            val results = listOf(
                MarkupFormat.toggleBold(text, a, b), MarkupFormat.toggleStrike(text, a, b), MarkupFormat.toggleSpoiler(text, a, b), MarkupFormat.toggleInlineCode(text, a, b),
                MarkupFormat.toggleQuote(text, a, b), MarkupFormat.toggleBullets(text, a, b), MarkupFormat.toggleNumbers(text, a, b), MarkupFormat.toggleCodeBlock(text, a, b),
                MarkupFormat.insertLink(text, a, b, "https://z.pl") ?: MarkupEdit(text, 0, 0),
            )
            for (r in results) {
                assertFalse(hasLoneSurrogate(r.text), "lone surrogate in text for '$text' ($a,$b)")
                if (r.start in 1 until r.text.length) assertFalse(r.text[r.start - 1].isHighSurrogate() && r.text[r.start].isLowSurrogate(), "selection start inside a pair")
                if (r.end in 1 until r.text.length) assertFalse(r.text[r.end - 1].isHighSurrogate() && r.text[r.end].isLowSurrogate(), "selection end inside a pair")
            }
        }
    }

    @Test
    fun togglingTwiceIsTheIdentityOnBalancedInput() {

        val random = Random(4242)
        val alphabet = listOf("a", "b", "zażółć", " ", "\n", "😀", "x")
        repeat(10_000) {
            val text = buildString { repeat(random.nextInt(1, 10)) { append(alphabet[random.nextInt(alphabet.size)]) } }
            if (text.isBlank()) return@repeat
            val a = random.nextInt(0, text.length + 1)
            val b = random.nextInt(0, text.length + 1)
            for (mark in InlineMark.entries) {
                val once = MarkupFormat.toggle(text, a, b, mark)
                if (!once.changed) continue
                val twice = MarkupFormat.toggle(once.text, once.start, once.end, mark)
                assertEquals(text, twice.text, "$mark twice on '$text' ($a,$b) -> '${once.text}' (${once.start},${once.end})")
            }
            val blockActions = listOf<(String, Int, Int) -> MarkupEdit>(MarkupFormat::toggleQuote, MarkupFormat::toggleBullets, MarkupFormat::toggleNumbers, MarkupFormat::toggleCodeBlock)
            for (action in blockActions) {
                val once = action(text, a, b)
                if (!once.changed) continue
                val twice = action(once.text, once.start, once.end)
                assertEquals(text, twice.text, "block action twice on '$text' ($a,$b) -> '${once.text}'")
            }
        }
    }
}
