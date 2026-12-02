package pl.hejtownik.android.messages

import pl.hejtownik.designsystem.markdown.HejtoLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MessageTextTest {

    @Test
    fun aShortTextIsKeptAsItIs() {
        val prepared = MessageText.prepare("Cześć, **jak** się masz?\n\nDo zobaczenia")
        assertEquals("Cześć, **jak** się masz?\n\nDo zobaczenia", prepared.text)
        assertFalse(prepared.truncated)
        assertNull(prepared.full)
    }

    @Test
    fun aTextOverTheCapIsCutAtTenThousandCharactersWithTheRestOnOffer() {
        val prepared = MessageText.prepare("a".repeat(MessageText.RENDER_CAP + 5))
        assertEquals(MessageText.RENDER_CAP, prepared.text.length)
        assertTrue(prepared.truncated)
        assertEquals(MessageText.RENDER_CAP + 5, prepared.full?.length, "'Pokaż całe' has the whole text")
    }

    @Test
    fun theCapNeverSplitsAnEmoji() {

        val prepared = MessageText.prepare("a".repeat(MessageText.RENDER_CAP - 1) + "\uD83D\uDE00 tail")
        assertFalse(prepared.text.last().isHighSurrogate(), "no lone half of a pair at the cut")
        assertEquals(MessageText.RENDER_CAP - 1, prepared.text.length)
    }

    @Test
    fun aOneMebibyteMessageIsBoundedAndPreparedQuickly() {
        val raw = "x".repeat(1_048_576)
        val started = System.nanoTime()
        val prepared = MessageText.prepare(raw)
        val tookMillis = (System.nanoTime() - started) / 1_000_000
        assertEquals(MessageText.RENDER_CAP, prepared.text.length)
        assertTrue(checkNotNull(prepared.full).length <= MessageText.FULL_CAP, "even 'Pokaż całe' is bounded")
        assertTrue(tookMillis < 2_000, "took $tookMillis ms")
    }

    @Test
    fun bidiOverridesAndOtherInvisibleControlsAreRemoved() {
        val raw = "pay\u202E" + "gpj.exe" + "\u202C \u2066x\u2069 \u200F\u061C\u0000\u0007\u0085ok\r\nline"
        val text = MessageText.prepare(raw).text
        for (char in listOf('\u202A', '\u202B', '\u202C', '\u202D', '\u202E', '\u2066', '\u2067', '\u2068', '\u2069', '\u200E', '\u200F', '\u061C', '\u0000', '\u0007', '\u0085')) {
            assertFalse(char in text, "U+%04X must be gone".format(char.code))
        }
        assertEquals("paygpj.exe x ok\nline", text, "line breaks are kept and normalised, visible text is untouched")
    }

    @Test
    fun invisibleFormatCharactersAreRemovedButTheJoinersOfEmojiAndVariationSelectorsStay() {

        val raw = "a\u00ADb\uFFF9c\uDB40\uDC41d" + "\uD83D\uDC68\u200D\uD83D\uDC69" + "x\uFE0F"
        assertEquals("abcd" + "\uD83D\uDC68\u200D\uD83D\uDC69" + "x\uFE0F", MessageText.prepare(raw).text)
    }

    @Test
    fun theWholeTextOfAVeryLongMessageIsBoundedToThirtyThousandCharacters() {
        assertEquals(30_000, MessageText.FULL_CAP)
        val prepared = MessageText.prepare("y".repeat(90_000))
        assertEquals(MessageText.FULL_CAP, prepared.full?.length)
    }

    @Test
    fun anImageInATextBecomesAPlainLinkSoNothingIsFetchedByItself() {
        val text = MessageText.prepare("Zobacz ![kot](https://evil.example/pixel.png?id=1) i ![](https://evil.example/b.png) oraz https://evil.example/c").text
        assertFalse("![" in text, "no image syntax reaches the renderer: $text")
        assertTrue("[kot](https://evil.example/pixel.png?id=1)" in text, "it is a link the person may tap, after the confirmation")
    }

    @Test
    fun theTextsOfAMessageArePrivateSoToStringPrintsOnlyLengths() {
        val prepared = MessageText.prepare("tajne słowo")
        assertFalse("tajne" in prepared.toString())
    }
}

class MessageLinksTest {

    private fun decide(url: String) = decideMessageLink(HejtoLink.External(url))

    @Test
    fun hejtoOwnLinksOpenWithoutAQuestion() {
        assertEquals(MessageLinkDecision.Open(HejtoLink.External("https://www.hejto.pl/wpis/x")), decide("https://www.hejto.pl/wpis/x"))
        assertEquals(MessageLinkDecision.Open(HejtoLink.Mention("kasia")), decideMessageLink(HejtoLink.Mention("kasia")))
        assertEquals(MessageLinkDecision.Open(HejtoLink.Tag("kot")), decideMessageLink(HejtoLink.Tag("kot")))
        assertEquals(MessageLinkDecision.Open(HejtoLink.Post("slug")), decideMessageLink(HejtoLink.Post("slug")))
    }

    @Test
    fun aLinkToAnotherSiteAsksFirstAndNamesTheRealHost() {
        assertEquals(MessageLinkDecision.Confirm(host = "evil.example", url = "https://evil.example/a?b=c"), decide("https://evil.example/a?b=c"))
        assertEquals("evil.example", (decide("HTTPS://EVIL.example:8443/x") as MessageLinkDecision.Confirm).host, "case and port are not part of the name")
    }

    @Test
    fun aLookAlikeHostIsNotHejto() {
        assertEquals("www.hejto.pl.evil.example", (decide("https://www.hejto.pl.evil.example/") as MessageLinkDecision.Confirm).host)
        assertEquals("hejto.pl-login.example", (decide("https://hejto.pl-login.example/") as MessageLinkDecision.Confirm).host)
        assertEquals("evil.example", (decide("https://evil.example/?next=https://www.hejto.pl/") as MessageLinkDecision.Confirm).host, "a hejto address in the query does not make the link hejto's")
    }

    @Test
    fun anAddressThatHidesItsRealHostIsNeverOpened() {
        assertEquals(MessageLinkDecision.Refuse, decide("https://www.hejto.pl@evil.example/"))
        assertEquals(MessageLinkDecision.Refuse, decide("https://www.hejto.pl\\@evil.example/"))
        assertEquals(MessageLinkDecision.Refuse, decide("javascript:alert(1)"))
        assertEquals(MessageLinkDecision.Refuse, decide("intent://scan/#Intent;scheme=zxing;end"))
        assertEquals(MessageLinkDecision.Refuse, decide("file:///sdcard/x"))
        assertEquals(MessageLinkDecision.Refuse, decide("https://www.hejto.pl/\u202Eevil"))
    }

    @Test
    fun aHomographHostIsShownInItsPunycodeFormWithAWarning() {
        val decision = decide("https://h\u0435jto.pl/login") as MessageLinkDecision.Confirm
        assertTrue(decision.host.startsWith("xn--"), decision.host)
        assertEquals(java.net.IDN.toASCII("h\u0435jto.pl"), decision.host)
        assertTrue(decision.internationalised)
    }

    @Test
    fun anAddressThatIsAlreadyPunycodeIsFlaggedToo() {
        val decision = decide("https://xn--hjto-9sd.example/") as MessageLinkDecision.Confirm
        assertEquals("xn--hjto-9sd.example", decision.host)
        assertTrue(decision.internationalised)
    }

    @Test
    fun anIdeographicFullStopInHejtoIsNeverOpenedWithoutAQuestion() {
        val decision = decide("https://hejto\u3002pl/") as MessageLinkDecision.Confirm
        assertEquals("hejto.pl", decision.host, "what a browser would really visit")
        assertTrue(decision.internationalised, "but the address was not written in plain ASCII")
    }

    @Test
    fun aPlainAsciiHostCarriesNoWarning() {
        assertFalse((decide("https://evil.example/") as MessageLinkDecision.Confirm).internationalised)
    }

    @Test
    fun anEmailLinkAsksToo() {
        assertEquals("evil.example", (decide("mailto:ktos@evil.example") as MessageLinkDecision.Confirm).host)
    }
}
