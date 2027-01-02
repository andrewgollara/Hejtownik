package pl.hejtownik.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WatchLinkTest {

    private val spam = entry("spam.pl", kind = EntryKind.Domain, id = "spam")
    private val ok = entry("ok.spam.pl", kind = EntryKind.Domain, id = "ok")
    private val banan = entry("banan", id = "banan")

    private fun hitIds(text: String, vararg entries: WatchEntry) = scan(entries.toList(), comment(text)).hits.map { it.entryId }

    @Test
    fun userInfoWithAColonResolvesToTheRealHost() {
        assertEquals(listOf("spam"), hitIds("https://a:b@spam.pl", spam, ok))
        assertEquals(listOf("spam"), hitIds("https://user:pass@spam.pl/path", spam, ok))
    }

    @Test
    fun aFakePortBeforeTheAtSignDoesNotChangeTheHost() {
        assertEquals(listOf("spam"), hitIds("https://ok.spam.pl:x@spam.pl", spam, ok))
        assertEquals(emptyList(), hitIds("https://ok.spam.pl:x@fine.pl", spam, ok))
    }

    @Test
    fun theAuthorityEndsAtASlashBackslashQuestionMarkOrHash() {
        assertEquals(listOf("spam"), hitIds("https://spam.pl\\@evil.com", spam))
        assertEquals(emptyList(), hitIds("https://evil.com/@spam.pl", spam))
        assertEquals(emptyList(), hitIds("https://evil.com?u=a@spam.pl", spam))
        assertEquals(emptyList(), hitIds("https://evil.com#@spam.pl", spam))
        assertEquals(listOf("spam"), hitIds("https://spam.pl:8080/x", spam))
    }

    @Test
    fun wordsGluedAfterALinkAreStillMatched() {
        for (glue in listOf(",", ")", "]", ">", "\"", "|")) {
            assertEquals(listOf("banan"), hitIds("https://a.pl/x${glue}banan", banan), "glue $glue")
        }
    }

    @Test
    fun theLinkItselfStillHidesItsOwnWords() {
        assertEquals(emptyList(), hitIds("https://banan.pl/banan", banan))
        assertEquals(emptyList(), hitIds("(https://banan.pl/banan)", banan))
    }

    @Test
    fun aSecondLinkInTheSameChunkIsFound() {
        assertEquals(listOf("spam"), hitIds("https://a.pl/x,https://spam.pl/z", spam))
        assertEquals(listOf("spam"), hitIds("https://a.pl/xhttps://spam.pl", spam))
        assertEquals(listOf("spam"), hitIds("https://a.pl/x|http://spam.pl", spam))
    }

    @Test
    fun aWordBetweenTwoLinksIsMatchedAndBothLinksAreChecked() {
        val result = scan(listOf(spam, banan), comment("http://a.pl/p,banan,https://spam.pl/z"))
        assertEquals(setOf("spam", "banan"), result.hits.map { it.entryId }.toSet())
    }

    @Test
    fun aMentionAfterALinkInTheSameChunkIsStillAMention() {
        assertEquals(emptyList(), hitIds("https://a.pl/x, @banan", banan))
        assertTrue(hitIds("https://a.pl/x,banan", banan).isNotEmpty())
    }

    @Test
    fun glueCharactersInsideTheAuthorityDoNotHideTheRealHost() {
        for (text in listOf("https://a,b@spam.pl", "https://a)b@spam.pl", "https://ok.spam.pl,x@spam.pl", "https://a]b@spam.pl/p", "https://a|b@spam.pl", "https://a\"b@spam.pl")) {
            assertTrue("spam" in hitIds(text, spam, ok), text)
        }
        assertEquals(setOf("spam", "ok"), hitIds("https://ok.spam.pl,x@spam.pl", spam, ok).toSet())
    }

    @Test
    fun bothReadingsOfALinkWithGlueBeforeTheAtSignHitTheDomainOnPurpose() {
        assertEquals(listOf("spam"), hitIds("https://spam.pl,@x", spam, ok))
        assertEquals(listOf("spam"), hitIds("(https://spam.pl),@x", spam, ok))
        assertEquals(listOf("spam"), hitIds("https://spam.pl,a@fine.pl", spam, ok))
        assertEquals(listOf("spam"), hitIds("https://spam.pl)x@fine.pl/p", spam, ok))
    }

    @Test
    fun theCutHostStillHitsWhenTheRealHostIsAnotherOneOnPurpose() {
        assertEquals(setOf("spam", "ok"), hitIds("https://ok.spam.pl,x@fine.pl", spam, ok).toSet())
        assertEquals(listOf("fine"), hitIds("https://ok.spam.pl,x@fine.pl", entry("fine.pl", kind = EntryKind.Domain, id = "fine")))
    }

    @Test
    fun withoutGlueTheHostAfterTheLastAtSignStillDecides() {
        assertEquals(emptyList(), hitIds("https://ok.spam.pl:x@fine.pl", spam, ok))
    }
}
