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
}
