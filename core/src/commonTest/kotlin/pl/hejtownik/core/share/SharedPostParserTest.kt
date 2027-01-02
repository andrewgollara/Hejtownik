package pl.hejtownik.core.share

import pl.hejtownik.core.markup.MarkupLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedPostParserTest {

    private val bidiOverride = 0x202E.toChar()
    private val bidiIsolate = 0x2066.toChar()
    private val zeroWidthSpace = 0x200B.toChar()
    private val nul = 0.toChar()
    private val escape = 0x1B.toChar()
    private val c1Control = 0x85.toChar()

    @Test
    fun aMissingTextIsNothingToShare() {
        assertNull(SharedPostParser.parse(null, null))
        assertNull(SharedPostParser.parse(null, "Tytuł"))
    }

    @Test
    fun aBlankTextIsNothingToShare() {
        assertNull(SharedPostParser.parse("", "Tytuł"))
        assertNull(SharedPostParser.parse("  \n\t ", null))
        assertNull(SharedPostParser.parse("$zeroWidthSpace$bidiOverride$nul", null))
    }

    @Test
    fun aPlainSentenceIsTheTextOfANewPost() {
        val post = SharedPostParser.parse("Ala ma kota", "Temat")
        assertIs<SharedPost.Text>(post)
        assertEquals("Ala ma kota", post.text)
    }

    @Test
    fun exactlyOneHttpsAddressIsALinkPostWithTheSubjectAsTitle() {
        val post = SharedPostParser.parse("https://example.org/artykul?id=7#czesc", "Ciekawy artykuł")
        assertIs<SharedPost.Link>(post)
        assertEquals("https://example.org/artykul?id=7#czesc", post.link)
        assertEquals("Ciekawy artykuł", post.title)
    }

    @Test
    fun anAddressWithoutASubjectIsALinkPostWithAnEmptyTitle() {
        val post = SharedPostParser.parse("  https://example.org/a \n", null)
        assertIs<SharedPost.Link>(post)
        assertEquals("https://example.org/a", post.link)
        assertEquals("", post.title)
    }

    @Test
    fun aSubjectThatIsTheAddressItselfIsNoTitle() {
        val post = SharedPostParser.parse("https://example.org/a", "https://example.org/a")
        assertIs<SharedPost.Link>(post)
        assertEquals("", post.title)
    }

    @Test
    fun aSubjectIsOneLineAndAsLongAsATitleMayBe() {
        val post = SharedPostParser.parse("https://example.org/a", "Pierwsza\nDruga${"x".repeat(500)}")
        assertIs<SharedPost.Link>(post)
        assertFalse('\n' in post.title)
        assertEquals(SharedPostParser.MAX_TITLE, post.title.length)
        assertTrue(post.title.startsWith("Pierwsza Druga"))
    }

    @Test
    fun anAddressWithTextAroundItIsTheTextOfAPost() {
        val shared = "Zobacz to: https://example.org/a"
        val post = SharedPostParser.parse(shared, "Temat")
        assertIs<SharedPost.Text>(post)
        assertEquals(shared, post.text)
    }

    @Test
    fun twoAddressesAreTheTextOfAPost() {
        val post = SharedPostParser.parse("https://example.org/a https://example.org/b", null)
        assertIs<SharedPost.Text>(post)
    }

    @Test
    fun anAddressOnTwoLinesIsText() {
        assertIs<SharedPost.Text>(SharedPostParser.parse("https://example.org/a\nhttps://example.org/b", null))
    }

    @Test
    fun onlyHttpsBecomesALinkPost() {
        for (text in listOf("http://example.org/a", "ftp://example.org/a", "javascript:alert(1)", "intent://x#Intent;end", "content://media/1", "file:///sdcard/a", "mailto:a@b.pl", "example.org/a")) {
            assertIs<SharedPost.Text>(SharedPostParser.parse(text, "Temat"), text)
        }
    }

    @Test
    fun anAddressThatCouldBeDisguisedStaysText() {
        for (text in listOf("https://youtube.com@evil.example/", "https://localhost/", "https://exa\\mple.org/", "https://127.0.0.1:99999/", "https://аpple.com/")) {
            assertIs<SharedPost.Text>(SharedPostParser.parse(text, null), text)
        }
    }

    @Test
    fun anAddressLongerThanTheFieldKeepsIsText() {
        val long = "https://example.org/" + "a".repeat(SharedPostParser.MAX_LINK)
        assertIs<SharedPost.Text>(SharedPostParser.parse(long, null))
    }

    @Test
    fun aLongTextIsCutToThePostLimit() {
        val post = SharedPostParser.parse("a".repeat(MarkupLimits.POST * 3), null)
        assertIs<SharedPost.Text>(post)
        assertEquals(MarkupLimits.POST, post.text.length)
    }

    @Test
    fun aCutNeverSplitsASurrogatePair() {
        val text = "a".repeat(MarkupLimits.POST - 1) + "😀" + "tail"
        val post = SharedPostParser.parse(text, null)
        assertIs<SharedPost.Text>(post)
        assertEquals(MarkupLimits.POST - 1, post.text.length)
        assertFalse(post.text.last().isHighSurrogate())
    }

    @Test
    fun hostileCharactersAreRemovedFromTheTextAndKeepNewlines() {
        val post = SharedPostParser.parse("a${nul}b${escape}c${bidiOverride}d${bidiIsolate}e${zeroWidthSpace}f${c1Control}g\r\nh\ti", null)
        assertIs<SharedPost.Text>(post)
        assertEquals("abcdefg\nh\ti", post.text)
    }

    @Test
    fun aJoinerInsideAnEmojiSequenceSurvives() {
        val family = "👨‍👩"
        val post = SharedPostParser.parse("Rodzina $family", null)
        assertIs<SharedPost.Text>(post)
        assertEquals("Rodzina $family", post.text)
    }

    @Test
    fun hostileCharactersAreRemovedFromTheSubjectAndTheAddress() {
        val post = SharedPostParser.parse("https://example.org/a$zeroWidthSpace", "Tyt${bidiOverride}uł${nul}\n${escape}cd")
        assertIs<SharedPost.Link>(post)
        assertEquals("https://example.org/a", post.link)
        assertEquals("Tytuł cd", post.title)
    }

    @Test
    fun anAddressWithABidiOverrideInsideIsNotDisguisedAsAnotherOne() {
        val post = SharedPostParser.parse("https://example.org/${bidiOverride}a", null)
        assertIs<SharedPost.Link>(post)
        assertEquals("https://example.org/a", post.link)
    }

    @Test
    fun aHugeInputIsBoundedBeforeItIsCleaned() {
        val post = SharedPostParser.parse("x".repeat(5_000_000), "y".repeat(5_000_000))
        assertIs<SharedPost.Text>(post)
        assertEquals(MarkupLimits.POST, post.text.length)
    }

    @Test
    fun whatIsPrintedNeverHoldsTheSharedText() {
        assertEquals("SharedPost.Text", SharedPost.Text("sekret").toString())
        assertEquals("SharedPost.Link", SharedPost.Link("https://sekret.example/", "sekret").toString())
    }

    @Test
    fun twoPostsWithTheSameContentAreEqual() {
        assertEquals(SharedPost.Text("a"), SharedPost.Text("a"))
        assertEquals(SharedPost.Link("https://example.org/", "t"), SharedPost.Link("https://example.org/", "t"))
    }
}
