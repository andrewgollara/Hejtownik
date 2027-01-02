package pl.hejtownik.android.mute

import pl.hejtownik.android.feed.testPost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MuteRulesTest {

    private fun rules(vararg entries: String) = MuteRules.of(entries.toList())

    @Test
    fun noEntriesMatchNothing() {
        assertNull(MuteRules.None.firstMatch(testPost(title = "kawa")))
        assertEquals(true, MuteRules.None.isEmpty)
    }

    @Test
    fun aLongRunOfUnclosedLinkOpeningsIsScannedInLinearTime() {
        val hostile = "](".repeat(10_000)
        val started = System.nanoTime()
        MuteRules.withoutLinkTargets(hostile)
        MuteRules.withoutLinkTargets("](" + "a".repeat(20_000))
        MuteRules.withoutLinkTargets("](aaaa".repeat(4_000))
        assertEquals(true, (System.nanoTime() - started) < 500_000_000L, "scanning hostile text must not be quadratic")
    }

    @Test
    fun aWordMatchesInTheTitleTheTextAndTheTags() {
        val rules = rules("kawa")
        assertEquals(MuteMatch("kawa", isTag = false), rules.firstMatch(testPost(title = "Moja kawa", excerpt = "x", tags = emptyList())))
        assertEquals(MuteMatch("kawa", isTag = false), rules.firstMatch(testPost(title = "t", content = "Poranna kawa smakuje", tags = emptyList())))
        assertEquals(MuteMatch("kawa", isTag = false), rules.firstMatch(testPost(title = "t", content = "tekst", tags = listOf("kawa"))))
        assertNull(rules.firstMatch(testPost(title = "herbata", content = "tekst", tags = listOf("herbata"))))
    }

    @Test
    fun caseAndPolishLettersAreNotTold() {
        assertNotNull(rules("zażółć").firstMatch(testPost(title = "ZAZOLC gesla jazn", tags = emptyList())))
        assertNotNull(rules("zazolc").firstMatch(testPost(title = "Zażółć gęślą jaźń", tags = emptyList())))
        assertNotNull(rules("ŁÓDŹ").firstMatch(testPost(title = "pociąg do lodz", tags = emptyList())))
        assertNotNull(rules("lodz").firstMatch(testPost(title = "Łódź jest piękna", tags = emptyList())))
    }

    @Test
    fun aWordMatchesWholeWordsOnly() {
        val rules = rules("kot")
        assertNull(rules.firstMatch(testPost(title = "kotlet i kotwica", excerpt = "skoty", tags = emptyList())))
        assertNotNull(rules.firstMatch(testPost(title = "Kot, który chodzi", tags = emptyList())))
        assertNotNull(rules.firstMatch(testPost(title = "(kot)", tags = emptyList())))
    }

    @Test
    fun inflectedFormsAreNotMatched() {
        val rules = rules("kot")
        assertNull(rules.firstMatch(testPost(title = "Widziałem kota", excerpt = "z kotem i o kotach", tags = emptyList())))
    }

    @Test
    fun aPhraseMatchesWordsThatFollowEachOther() {
        val rules = rules("szybki kot")
        assertNotNull(rules.firstMatch(testPost(title = "To był Szybki,  kot!", tags = emptyList())))
        assertNull(rules.firstMatch(testPost(title = "szybki i bystry kot", tags = emptyList())))
        assertNull(rules.firstMatch(testPost(title = "kot szybki", tags = emptyList())))
    }

    @Test
    fun aPhraseDoesNotRunFromTheTitleIntoTheText() {
        val rules = rules("szybki kot")
        assertNull(rules.firstMatch(testPost(title = "szybki", excerpt = "kot", content = "kot", tags = emptyList())))
    }

    @Test
    fun aTagEntryMatchesTheTagsAndHashtagsInTheText() {
        val rules = rules("#kawa")
        assertEquals(MuteMatch("#kawa", isTag = true), rules.firstMatch(testPost(title = "t", tags = listOf("Kawa"))))
        assertNotNull(rules.firstMatch(testPost(title = "t", content = "Pijemy [\\#kawa](https://www.hejto.pl/tag/kawa) razem", tags = emptyList())))
        assertNotNull(rules.firstMatch(testPost(title = "t", content = "#Kawa i herbata", tags = emptyList())))
    }

    @Test
    fun aTagEntryIsNotAWordAndAWordIsNotATagEntry() {
        assertNull(rules("#kawa").firstMatch(testPost(title = "Kawa jest dobra", content = "kawa", tags = emptyList())))
        assertNull(rules("#kawa").firstMatch(testPost(title = "t", tags = listOf("kawiarnia", "kawa-mrozona"))))
    }

    @Test
    fun tagEntriesFoldLettersToo() {
        assertNotNull(rules("#żółć").firstMatch(testPost(title = "t", tags = listOf("zolc"))))
    }

    @Test
    fun theFirstEntryThatMatchesIsReported() {
        val match = rules("nic", "herbata", "kawa").firstMatch(testPost(title = "kawa i herbata", tags = emptyList()))
        assertEquals("herbata", match?.entry)
    }

    @Test
    fun onlyABoundedPrefixOfALongTextIsRead() {
        val long = "a ".repeat(MuteRules.SCAN_LIMIT) + "kawa"
        assertNull(rules("kawa").firstMatch(testPost(title = "t", content = long, tags = emptyList())))
    }

    @Test
    fun anEntryWithoutLettersOrDigitsMatchesNothing() {
        assertNull(rules("!!", "#").firstMatch(testPost(title = "!! #", tags = emptyList())))
    }

    @Test
    fun theAddressOfAMarkdownLinkIsNotRead() {
        val post = testPost(title = "t", content = "Zobacz [ten film](https://www.youtube.com/watch?v=abc) i [profil](/uzytkownik/hejto-fan \"tytuł\")", tags = emptyList())
        assertNull(rules("youtube", "watch", "hejto", "fan").firstMatch(post))
        assertNotNull(rules("film").firstMatch(post))
        assertNotNull(rules("profil").firstMatch(post))
    }

    @Test
    fun aBareUrlAndAnAutolinkAreNotRead() {
        val post = testPost(title = "Link https://youtube.com/x", content = "Tu: <https://hejto.pl/wpis/kawa> oraz www.kawa.pl/strona i http://twitter.com/a", tags = emptyList())
        assertNull(rules("youtube", "hejto", "kawa", "twitter", "strona").firstMatch(post))
        assertNotNull(rules("oraz").firstMatch(post))
    }

    @Test
    fun theTextOfALinkStaysAndAHashtagLinkStillCountsAsAHashtag() {
        val post = testPost(title = "t", content = "Pijemy [\\#kawa](https://www.hejto.pl/tag/kawa) i [youtube](https://example.com)", tags = emptyList())
        assertNotNull(rules("#kawa").firstMatch(post))
        assertNotNull(rules("youtube").firstMatch(post))
        assertNull(rules("example").firstMatch(post))
    }

    @Test
    fun anExemptEntryIsSkippedAndTheOthersStillApply() {
        val prepared = MuteRules.prepare(testPost(title = "kawa", tags = listOf("Kawa", "herbata")))
        val rules = rules("#kawa", "herbata")
        assertEquals("#kawa", rules.firstMatch(prepared)?.entry)
        assertEquals("herbata", rules.firstMatch(prepared, exempt = "#KAWA")?.entry)
        assertNull(rules("#kawa").firstMatch(prepared, exempt = "#kawa"))
    }

    @Test
    fun aPreparedPostGivesTheAnswerOfThePostForAnyRules() {
        val post = testPost(title = "Szybki kot", content = "Poranna kawa #herbata", tags = listOf("zażółć"))
        val prepared = MuteRules.prepare(post)
        for (entries in listOf(listOf("kot"), listOf("#herbata"), listOf("zazolc"), listOf("pies"), listOf("szybki kot", "kawa"))) {
            assertEquals(rules(*entries.toTypedArray()).firstMatch(post), rules(*entries.toTypedArray()).firstMatch(prepared))
        }
    }

    private fun assertNotNull(value: Any?) = kotlin.test.assertNotNull(value)
}
