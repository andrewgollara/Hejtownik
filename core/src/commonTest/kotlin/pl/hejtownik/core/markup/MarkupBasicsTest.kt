package pl.hejtownik.core.markup

import pl.hejtownik.core.repo.EditableText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkTargetTest {
    private fun valid(raw: String) = (LinkTarget.validate(raw) as? LinkTarget.Valid)?.url

    @Test
    fun goodAddressesAreAcceptedAndNormalised() {
        assertEquals("https://example.com", valid("https://example.com"))
        assertEquals("http://example.com/a?b=1#c", valid("http://example.com/a?b=1#c"))
        assertEquals("https://www.hejto.pl/wpis/x", valid("www.hejto.pl/wpis/x"))
        assertEquals("https://example.com", valid("example.com"))
        assertEquals("https://example.com:8080/x", valid("  https://example.com:8080/x  "))
        assertEquals("https://example.com/a%20b", valid("https://example.com/a b"))
        assertEquals("https://example.com/a_%28b%29", valid("https://example.com/a_(b)"))
        assertEquals("https://example.com/%5Bx%5D%22%3C%3E%60", valid("https://example.com/[x]\"<>`"))
        assertEquals("mailto:ala@example.com", valid("mailto:ala@example.com"))
        assertEquals("https://zażółć.pl/ścieżka", valid("https://zażółć.pl/ścieżka"))
        assertEquals("https://x.pl", valid("HTTPS://x.pl"))
        assertEquals("https://example.com/", valid("https://exam\u200Bple.com/"))
    }

    @Test
    fun hostileAddressesAreRefused() {
        val bad = listOf(
            "", "   ", "javascript:alert(1)", "JaVaScRiPt:alert(1)", "java\tscript:alert(1)", "java\nscript:alert(1)", " javascript:alert(1)",
            "\u0001javascript:alert(1)", "data:text/html;base64,AAAA", "file:///etc/passwd", "intent://x#Intent;end", "vbscript:msgbox", "ftp://example.com",
            "tel:123", "sms:123", "blob:https://x.pl/1", "about:blank", "&#106;avascript:alert(1)", "&#x6A;avascript:alert(1)", "%6Aavascript:alert(1)",
            "javascript&colon;alert(1)", "java script:alert(1)", "//evil.com", "\\\\evil.com", "https://user:pass@example.com",
            "https://evil.com@example.com", "https:/example.com", "https:example.com", "http://", "https://", "https://exa mple.com", "https://-bad.com", "https://bad-.com",
            "https://example", "https://example.com:port", "https://example.com:123456x", "https://[::1]/", "https://exa\\mple.com", "mailto:", "mailto:not-an-address",
            "mailto:a@b", "mailto:a b@example.com", "mailto:a@example.com,b@example.com", "mailto:<a>@example.com", "not a url", "a b", "x:y", "localhost:8080",
            "https://" + "a".repeat(2_001), "https://example.com/\u0000", "https://example.com/\u0007", "https://example.com/\r\njavascript:1",
            "javascript:alert(1)//https://example.com", "https://exa\u0001mple.com", "\u00A0javascript:1", "https://ex\u00A0ample.com",
            "<https://example.com>", "(https://example.com)", "https://example.com )", "?x=1", "#top", "/relative/path", "uzytkownik/x",
        )
        for (raw in bad) assertTrue(LinkTarget.validate(raw) is LinkTarget.Invalid, "accepted: $raw")
    }

    @Test
    fun aMailtoAddressHasNoQueryParts() {
        for (bad in listOf("mailto:a?b@example.com", "mailto:a&b@example.com", "mailto:a=b@example.com", "mailto:a@example.com?subject=x", "mailto:a@example.com&cc=b@example.com")) {
            assertTrue(LinkTarget.validate(bad) is LinkTarget.Invalid, bad)
        }
        assertEquals("mailto:a.b+c@example.com", valid("mailto:a.b+c@example.com"))
    }

    @Test
    fun noWhitespaceButAnOrdinarySpaceSurvivesInAPathOrQuery() {
        val spaces = listOf("\u00A0", "\u2003", "\u3000", "\u2009", "\u1680", "\u2028", "\t", "\u0085")
        for (ws in spaces) {
            assertTrue(LinkTarget.validate("https://a.pl/x" + ws + "y") is LinkTarget.Invalid, "path " + ws.length)
            assertTrue(LinkTarget.validate("https://a.pl/?q=x" + ws + "y") is LinkTarget.Invalid, "query")
            assertTrue(LinkTarget.validate("a.pl/x" + ws + "y") is LinkTarget.Invalid, "bare")
        }
        assertEquals("https://a.pl/x%20y?q=a%20b", valid("https://a.pl/x y?q=a b"))
    }

    @Test
    fun theReasonsAreTold() {
        assertEquals(LinkTarget.Invalid(LinkTarget.Reason.Empty), LinkTarget.validate(" "))
        assertEquals(LinkTarget.Invalid(LinkTarget.Reason.Scheme), LinkTarget.validate("javascript:1"))
        assertEquals(LinkTarget.Invalid(LinkTarget.Reason.UserInfo), LinkTarget.validate("https://a@b.pl"))
        assertEquals(LinkTarget.Invalid(LinkTarget.Reason.TooLong), LinkTarget.validate("https://a.pl/" + "x".repeat(2_000)))
        assertEquals(LinkTarget.Invalid(LinkTarget.Reason.Characters), LinkTarget.validate("https://a.pl/\u0007"))
    }
}

class MarkupSanitizerTest {
    @Test
    fun lineEndingsAndInvisibleCharactersAreNormalised() {
        assertEquals("a\nb\nc", MarkupSanitizer.normalise("a\r\nb\rc"))
        assertEquals("ab", MarkupSanitizer.normalise("a\uFEFF\u200B\u2060b"))
        assertEquals("a\tb\n", MarkupSanitizer.normalise("a\u0000\tb\u0007\n"))
        assertEquals("zażółć 😀 👨‍👩", MarkupSanitizer.normalise("zażółć 😀 👨‍👩"))
    }

    @Test
    fun clampNeverCutsASurrogatePair() {
        assertEquals("ab", MarkupSanitizer.clamp("abc", 2))
        assertEquals("a", MarkupSanitizer.clamp("a😀", 2))
        assertEquals("a😀", MarkupSanitizer.clamp("a😀b", 3))
        assertEquals(MarkupLimits.HARD_CAP, MarkupSanitizer.clamp("x".repeat(MarkupLimits.HARD_CAP * 3)).length)
        assertTrue(MarkupSanitizer.needsCleaning("a\rb"))
        assertFalse(MarkupSanitizer.needsCleaning("a\nb"))
    }

    @Test
    fun limitsAreTheAppsOwn() {
        assertEquals(4_000, MarkupLimits.COMMENT)
        assertEquals(10_000, MarkupLimits.POST)
    }
}

class EditHistoryTest {
    private fun e(t: String) = MarkupEdit(t, t.length, t.length)

    @Test
    fun undoAndRedoWalkTheSnapshots() {
        val h = EditHistory(e(""))
        assertFalse(h.canUndo)
        h.commit(e("a"))
        h.commit(e("ab"))
        assertEquals("a", h.undo()!!.text)
        assertEquals("", h.undo()!!.text)
        assertNull(h.undo())
        assertEquals("a", h.redo()!!.text)
        h.commit(e("x"))
        assertFalse(h.canRedo)
        assertEquals("x", h.current.text)
    }

    @Test
    fun typingWithinASecondIsOneStep() {
        val h = EditHistory(e(""))
        h.commit(e("a"), typing = true, nowMillis = 0)
        h.commit(e("ab"), typing = true, nowMillis = 500)
        h.commit(e("abc"), typing = true, nowMillis = 900)
        h.commit(e("abcd"), typing = true, nowMillis = 5_000)
        assertEquals("abc", h.undo()!!.text)
        assertEquals("", h.undo()!!.text)
    }

    @Test
    fun aFormatActionBreaksTheTypingRun() {
        val h = EditHistory(e(""))
        h.commit(e("a"), typing = true, nowMillis = 0)
        h.commit(e("**a**"))
        h.commit(e("**a**b"), typing = true, nowMillis = 100)
        assertEquals("**a**", h.undo()!!.text)
        assertEquals("a", h.undo()!!.text)
    }

    @Test
    fun theHistoryIsBounded() {
        val h = EditHistory(e(""), maxEntries = 5)
        for (i in 1..50) h.commit(e("x".repeat(i)))
        var steps = 0
        while (h.undo() != null) steps++
        assertEquals(4, steps)
        val big = EditHistory(e(""), maxChars = 100)
        for (i in 1..10) big.commit(e("y".repeat(i * 20)))
        var n = 0
        while (big.undo() != null) n++
        assertTrue(n <= 5)
    }
}

class MarkupEditableTextTest {
    private val stored = "Cześć [@ala](/uzytkownik/ala) i [\\#kot](https://www.hejto.pl/tag/kot) tutaj"

    private fun roundTrip(edit: (String) -> MarkupEdit): String {
        val source = EditableText.of(stored)
        val formatted = edit(source.text).text
        return source.toStored(formatted)
    }

    @Test
    fun everyActionAroundAMentionKeepsTheWrapperOnSave() {
        val source = EditableText.of(stored)
        val at = source.text.indexOf("@ala")
        val tag = source.text.indexOf("#kot")
        val actions = listOf<(String, Int, Int) -> MarkupEdit>(
            MarkupFormat::toggleBold, MarkupFormat::toggleItalic, MarkupFormat::toggleStrike, MarkupFormat::toggleSpoiler,
            MarkupFormat::toggleQuote, MarkupFormat::toggleBullets, MarkupFormat::toggleNumbers,
        )
        for (action in actions) {
            for ((from, to) in listOf(at to at + 4, tag to tag + 4)) {
                val saved = source.toStored(action(source.text, from, to).text)
                assertTrue("[@ala](/uzytkownik/ala)" in saved, "mention lost: $saved")
                assertTrue("[\\#kot](https://www.hejto.pl/tag/kot)" in saved, "tag lost: $saved")
            }
        }
    }

    @Test
    fun hostileCodeTextsAreScannedInLinearTime() {
        val hostile = listOf(
            "`".repeat(20_000), "`a".repeat(10_000), "`a`b".repeat(5_000), "``a`".repeat(4_000), "```\n".repeat(5_000), "~~~\n".repeat(5_000),
            "````\n`a\n".repeat(3_000), (1..200).joinToString("") { "`".repeat(it) + "a" }, "```x`\n".repeat(4_000),
        )
        for (text in hostile) {
            val source = EditableText.of(text + " [@ala](/uzytkownik/ala) #kot")
            val start = kotlin.time.TimeSource.Monotonic.markNow()
            source.toStored(source.text)
            val took = start.elapsedNow().inWholeMilliseconds
            assertTrue(took < 1_500, "took " + took + " ms for " + text.length + " chars starting " + text.take(6).length)
        }
    }

    @Test
    fun codeSpansAndFencesKeepTheirMentionsLiteralAndTheRestGetsWrappers() {
        val source = EditableText.of("[@ala](/uzytkownik/ala) i [@ala](/uzytkownik/ala)")
        assertEquals("[@ala](/uzytkownik/ala) `@ala` ``@ala`` [@ala](/uzytkownik/ala)", source.toStored("@ala `@ala` ``@ala`` @ala"))
        assertEquals("```\n@ala\n```\n[@ala](/uzytkownik/ala)", source.toStored("```\n@ala\n```\n@ala"))
        assertEquals("~~~\n@ala\n~~~", source.toStored("~~~\n@ala\n~~~"))
        assertEquals("```\n@ala", source.toStored("```\n@ala"), "an open fence runs to the end")
    }

    @Test
    fun aMentionInsideCodeStaysLiteralOnSave() {
        val source = EditableText.of(stored)
        val at = source.text.indexOf("@ala")
        assertEquals("`@ala`", MarkupFormat.toggleInlineCode(source.text, at, at + 4).text.substring(at, at + 6))
        assertTrue("[@ala](" !in source.toStored(MarkupFormat.toggleInlineCode(source.text, at, at + 4).text))
        assertTrue("[@ala](" !in source.toStored(MarkupFormat.toggleCodeBlock(source.text, at, at + 4).text))

        assertTrue("[\\#kot](https://www.hejto.pl/tag/kot)" in source.toStored(MarkupFormat.toggleInlineCode(source.text, at, at + 4).text))
    }

    @Test
    fun aTextSavedUnchangedIsTheStoredTextAndFormattingTwiceIsToo() {
        assertEquals(stored, roundTrip { MarkupEdit(it, 0, 0) })
        assertEquals(stored, roundTrip { t -> MarkupFormat.toggleBold(t, 0, 5).let { MarkupFormat.toggleBold(it.text, it.start, it.end) } })
        assertEquals(stored, roundTrip { t -> MarkupFormat.toggleQuote(t, 0, 0).let { MarkupFormat.toggleQuote(it.text, it.start, it.end) } })
    }
}
