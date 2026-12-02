package pl.hejtownik.android.community

import pl.hejtownik.android.newpost.isWebAddress
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.core.model.Community
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommunityPickTest {

    private val hydepark = CommunityPick("hydepark", "Hydepark", listOf("discussion", "link"))
    private val memy = CommunityPick("memy", "Memy")
    private val okazje = CommunityPick("okazje", "Okazje", listOf("discussion"))

    @Test
    fun aPickIsKeptAsOneLineAndReadBackWithItsKinds() {
        val picks = listOf(hydepark, memy, okazje)
        assertEquals(picks, decodePicks(picks.encodePicks()))
    }

    @Test
    fun theSeparatorsAreDroppedFromANameAndDamagedLinesAreSkipped() {
        val nasty = CommunityPick("a-b", "Nazwa\twith\nbreaks\r")
        assertEquals(CommunityPick("a-b", "Nazwa with breaks"), decodePick(nasty.encode()))
        val text = "to nie slug!\tX\n\n" + hydepark.encode() + "\n\tbez sluga\n" + memy.encode()
        assertEquals(listOf(hydepark, memy), decodePicks(text))
        assertEquals(emptyList(), decodePicks(null))
        assertNull(decodePick(""))
    }

    @Test
    fun aNameIsBoundedAndAMissingNameFallsBackToTheSlug() {
        assertEquals(CommunityPick.MAX_NAME_LENGTH, decodePick(CommunityPick("x", "n".repeat(500)).encode())!!.name.length)
        assertEquals("kot", decodePick("kot")!!.name)
    }

    @Test
    fun onlyAPlainSlugIsEverSentOrStored() {
        assertTrue(CommunityPick.isValidSlug("wiadomosci-polska"))
        assertTrue(CommunityPick.isValidSlug("a_b-9"))
        for (bad in listOf("", " ", "a b", "a/b", "../x", "a?b", "żółć", "a\n")) assertFalse(CommunityPick.isValidSlug(bad), "slug=$bad")
    }

    @Test
    fun aCommunityFromTheApiBecomesAPickWithItsKinds() {
        val pick = CommunityPick.from(Community(name = "Okazje", slug = "okazje", postTypes = listOf("discussion")))
        assertEquals(okazje, pick)
        assertNull(CommunityPick.from(Community(name = "Zły", slug = "zły slug")))
    }

    @Test
    fun aPickWithoutKindsAcceptsEverythingAndOneWithKindsOnlyThose() {
        assertTrue(memy.accepts("link"))
        assertTrue(okazje.accepts("discussion"))
        assertFalse(okazje.accepts("link"))
    }

    @Test
    fun theRecentOnesKeepTheNewestFirstWithoutRepeatsAtMostFive() {
        var recent = emptyList<CommunityPick>()
        recent = recent.withRecent(hydepark).withRecent(memy).withRecent(hydepark)
        assertEquals(listOf(hydepark, memy), recent)
        for (i in 1..9) recent = recent.withRecent(CommunityPick("c$i", "C$i"))
        assertEquals(MAX_RECENT_COMMUNITIES, recent.size)
        assertEquals("c9", recent.first().slug)
    }

    @Test
    fun theSettingsPreselectTheDefaultThenTheLastUsedAndPinThemInThatOrder() {
        assertNull(LocalSettings().communityToPreselect())
        val onlyRecent = LocalSettings(recentCommunities = listOf(memy, hydepark))
        assertEquals(memy, onlyRecent.communityToPreselect())
        val both = LocalSettings(defaultCommunity = hydepark, recentCommunities = listOf(memy, hydepark, okazje))
        assertEquals(hydepark, both.communityToPreselect())
        assertEquals(listOf(hydepark, memy, okazje), both.pinnedCommunities(), "the default first, and not twice")
        assertEquals(listOf(memy, okazje), LocalSettings(recentCommunities = listOf(memy, okazje)).pinnedCommunities())
    }

    @Test
    fun postingInACommunityMakesItTheNewestRecentAndKeepsTheDefault() {
        val after = LocalSettings(defaultCommunity = hydepark, recentCommunities = listOf(memy)).afterPostingIn(okazje)
        assertEquals(listOf(okazje, memy), after.recentCommunities)
        assertEquals(hydepark, after.defaultCommunity)
    }

    @Test
    fun aWebAddressIsHttpOrHttpsWithAHostThatHasADot() {
        for (good in listOf("https://kotlinlang.org/", "http://example.pl", " https://sub.example.co.uk:8080/a/b?x=1#y ", "HTTPS://Example.com", "https://żółw.pl/")) {
            assertTrue(isWebAddress(good), good)
        }
    }

    @Test
    fun anythingElseIsNotAWebAddress() {
        val bad = listOf(
            "", "  ", "kotlinlang.org", "ftp://example.com", "javascript:alert(1)", "intent://x", "file:///etc/passwd",
            "https://", "https:///a", "https://localhost", "https://a b.pl", "https://good.pl@evil.pl", "https://ex\\ample.pl",
            "https://example.com:port/", "https://-a.pl", "https://a..pl", "https://example.pl/\u0007",
        )
        for (address in bad) assertFalse(isWebAddress(address), address)
    }
}
