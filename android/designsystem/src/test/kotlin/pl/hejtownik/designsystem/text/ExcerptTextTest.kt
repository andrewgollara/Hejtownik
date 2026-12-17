package pl.hejtownik.designsystem.text

import kotlin.test.Test
import kotlin.test.assertEquals

class ExcerptTextTest {



    @Test
    fun byteOrderMarkAndZeroWidthSpacesAreRemovedAnywhere() {
        assertEquals("Cześć świecie!", stripInvisibleChars("﻿Cześć​ świecie⁠!"))
    }

    @Test
    fun zeroWidthJoinerInsideAnEmojiSequenceIsKept() {
        val family = "👨‍👩‍👧"
        assertEquals("rodzina $family", stripInvisibleChars("rodzina $family"))
    }

    @Test
    fun visibleTextWhitespaceAndDiacriticsAreUntouched() {
        val text = "zażółć gęślą jaźń\n\n  - punkt jeden"
        assertEquals(text, stripInvisibleChars(text))
    }



    @Test
    fun namedEntitiesAreDecoded() {
        assertEquals("Tom & Jerry <b> \"cytat\" 'x'", decodeBasicHtmlEntities("Tom &amp; Jerry &lt;b&gt; &quot;cytat&quot; &apos;x&apos;"))
        assertEquals("a b", decodeBasicHtmlEntities("a&nbsp;b"))
        assertEquals("„cytat” … – —", decodeBasicHtmlEntities("&bdquo;cytat&rdquo; &hellip; &ndash; &mdash;"))
    }

    @Test
    fun numericEntitiesAreDecoded() {
        assertEquals("it's", decodeBasicHtmlEntities("it&#39;s"))
        assertEquals("–", decodeBasicHtmlEntities("&#8211;"))
        assertEquals("—", decodeBasicHtmlEntities("&#x2014;"))
        assertEquals("😀", decodeBasicHtmlEntities("&#x1F600;"))
    }

    @Test
    fun anEntityIsDecodedOnlyOnce() {
        assertEquals("&lt;", decodeBasicHtmlEntities("&amp;lt;"))
    }

    @Test
    fun unknownOrInvalidEntitiesAndBareAmpersandsStayAsWritten() {
        assertEquals("&nosuchthing; &#0; &#xD800; &#x110000; Tom & Jerry &amp", decodeBasicHtmlEntities("&nosuchthing; &#0; &#xD800; &#x110000; Tom & Jerry &amp"))
    }

    @Test
    fun textWithoutAmpersandsIsReturnedAsIs() {
        assertEquals("zwykły tekst", decodeBasicHtmlEntities("zwykły tekst"))
    }



    @Test
    fun excerptCombinesBothCleanups() {
        assertEquals("Tom & Jerry — wpis", cleanExcerpt("﻿Tom &amp; Jerry &mdash; wpis​"))
    }

    @Test
    fun anInvisibleCharacterSmuggledInAsAnEntityIsRemovedToo() {
        assertEquals("ab", cleanExcerpt("a&#xFEFF;b"))
    }

    @Test
    fun aMarkdownHeadingSurvivesALeadingByteOrderMark() {
        assertEquals("# Tytuł", cleanExcerpt("﻿# Tytuł"))
    }



    private val screenshotTitle = "Przyjemnie dziś 12.12.2026 - flag #diffle #difflepl 27 liter w 3 słowach"

    @Test
    fun aTitleCutInsideAShortcodeShowsTheEmoji() {
        assertEquals("$screenshotTitle \uD83D\uDFE2...", cleanExcerpt("$screenshotTitle :large_green_circle..."))
        assertEquals("$screenshotTitle \uD83D\uDFE2…", cleanExcerpt("$screenshotTitle :large_green_circle…"))
    }

    @Test
    fun aTitleCutInsideTheNameOfAShortcodeDoesNotShowHalfOfIt() {
        assertEquals("$screenshotTitle...", cleanExcerpt("$screenshotTitle :large_gre..."))
        assertEquals("$screenshotTitle…", cleanExcerpt("$screenshotTitle :large_green_circ…"))
    }

    @Test
    fun aTitleCutAfterTheFirstOfSeveralShortcodesKeepsTheEmojiBefore() {
        assertEquals("$screenshotTitle \uD83D\uDFE2\uD83D\uDFE1...", cleanExcerpt("$screenshotTitle :large_green_circle::large_yellow_circle..."))
        assertEquals("$screenshotTitle \uD83D\uDFE2...", cleanExcerpt("$screenshotTitle :large_green_circle::large_yellow_ci..."))
    }

    @Test
    fun completeShortcodesOfTheScreenshotBecomeEmoji() {
        assertEquals(
            "\uD83D\uDFE2\uD83D\uDFE1\u26AA\uD83D\uDD34",
            cleanExcerpt(":large_green_circle::large_yellow_circle::white_circle::red_circle:"),
        )
        assertEquals("\uD83D\uDFE2 \uD83D\uDFE1 x", cleanExcerpt(":large_green_circle: :large_yellow_circle: x"))
        assertEquals("\uD83C\uDDF5\uD83C\uDDF1 i \uD83C\uDDF5\uD83C\uDDF1", cleanExcerpt(":flag_pl: i :flag-pl:"))
    }

    @Test
    fun anUnknownShortcodeStaysAsWrittenAlsoWhenCut() {
        assertEquals("Hej :nie_ma_takiego: tu", cleanExcerpt("Hej :nie_ma_takiego: tu"))
        assertEquals("Hej :nie_ma_takiego...", cleanExcerpt("Hej :nie_ma_takiego..."))
        assertEquals("Hej :zzzzzz…", cleanExcerpt("Hej :zzzzzz…"))
    }

    @Test
    fun colonsThatAreNoShortcodeAreLeftAlone() {
        for (text in listOf(
            "Uwaga: coś...",
            "Temat : coś…",
            "o 12:30:45 wyszło",
            "o 12:30:45...",
            "o godzinie 12:30...",
            "dwukropek : sam",
            "na końcu:",
            "na końcu :",
            "https://example.com/a:large_green_circle...",
            "[link](https://example.com/:large_green_circle:)",
            "https://example.com:8080/path...",
            "`:large_green_circle:` w kodzie",
            "```\n:large_green_circle:\n```",
            "a:large_green_circle...",
            ":)...",
            "tak :large_green_circle bez końca",
            ":pl...",
            ":pa...",
            "Spotkanie :12...",
            "o godzinie :10…",
            "Spotkanie :tam...",
            "Spotkanie :par...",
            "https://x.pl/:smile...",
            "https://x.pl/:large_green_circle…",
            ":large_gre...",
            ":large_green_ci…",
        )) {
            assertEquals(text, cleanExcerpt(text), text)
        }
    }

    @Test
    fun aClipThatLeftAColonAfterACompleteShortcodeLeavesNoStrayColon() {
        assertEquals("$screenshotTitle \uD83D\uDFE2...", cleanExcerpt("$screenshotTitle :large_green_circle::..."))
        assertEquals("$screenshotTitle \uD83D\uDFE2…", cleanExcerpt("$screenshotTitle :large_green_circle::…"))
        assertEquals("Uwaga:...", cleanExcerpt("Uwaga:..."))
    }

    @Test
    fun blanksAfterTheEllipsisDoNotHideACutShortcode() {
        assertEquals("$screenshotTitle \uD83D\uDFE2...", cleanExcerpt("$screenshotTitle :large_green_circle...  \n"))
        assertEquals("$screenshotTitle...", cleanExcerpt("$screenshotTitle :large_gre... "))
    }

    @Test
    fun aLongTextEndingInACutShortcodeIsRepairedAtItsEndOnly() {
        val body = "słowo ".repeat(800)
        assertEquals(body + "\uD83D\uDFE2...", cleanExcerpt(body + ":large_green_circle..."))
        assertEquals(body.trimEnd() + "...", cleanExcerpt(body + ":large_green_ci..."))
        val earlier = ":large_gre... " + body + "dalej..."
        assertEquals(earlier, cleanExcerpt(earlier))
    }

    @Test
    fun linksMentionsAndTagsAroundAShortcodeAreUntouched() {
        assertEquals(
            "@kasia #diffle [post](https://hejto.pl/p/1) \uD83D\uDFE2 #difflepl...",
            cleanExcerpt("@kasia #diffle [post](https://hejto.pl/p/1) :large_green_circle: #difflepl..."),
        )
    }
}
