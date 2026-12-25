package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import pl.hejtownik.android.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatsNavigationTest {

    private fun targets(paired: Boolean) = drawerSectionsFor(moderator = false, hejtoStats = paired).flatMap { it.entries }.map { it.target }

    @Test
    fun theDrawerHasNoHejtoStatsEntryUnlessPaired() {
        assertFalse(DrawerTarget.HejtoStats in targets(paired = false))
        assertEquals(drawerSections, drawerSectionsFor(moderator = false, gift = false, tinder = false, hejtoStats = false), "no dead entry, no changed list")
        assertTrue(DrawerTarget.HejtoStats in targets(paired = true))
    }

    @Test
    fun theDrawerListsItOnlyForAPairedAndLoggedInPerson() {
        assertTrue(pl.hejtownik.android.stats.hejtoStatsInDrawer(paired = true, loggedIn = true))
        assertFalse(pl.hejtownik.android.stats.hejtoStatsInDrawer(paired = true, loggedIn = false))
        assertFalse(pl.hejtownik.android.stats.hejtoStatsInDrawer(paired = false, loggedIn = true))
        assertFalse(pl.hejtownik.android.stats.hejtoStatsInDrawer(paired = false, loggedIn = false))
    }

    @Test
    fun theEntryIsInTheDiscoverSectionWithItsOwnWordsAndIcon() {
        val discover = drawerSectionsFor(moderator = false, tinder = true, hejtoStats = true).first { it.title == R.string.drawer_section_discover }
        val entry = discover.entries.single { it.target == DrawerTarget.HejtoStats }
        assertEquals(R.string.drawer_hejtostats, entry.label)
        assertEquals(DrawerIcon.Stats, entry.icon)
        assertNull(entry.badge)
        assertTrue(discover.entries.indexOf(entry) > discover.entries.indexOfFirst { it.target == DrawerTarget.Videos }, "after Filmy")
    }

    @Test
    fun theEntryPushesTheChallengeListOnceAndAsksNothingOfTheFeed() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed)
        assertNull(MainDrawer.select(stack, DrawerTarget.HejtoStats))
        assertEquals(listOf<NavKey>(MainDestination.Feed, HejtoStatsPage), stack)
        MainDrawer.select(stack, DrawerTarget.HejtoStats)
        assertEquals(2, stack.size, "a double tap pushes once")
    }

    @Test
    fun aRankingIsPushedForAPlainTagOnlyAndOnce() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed, HejtoStatsPage)
        assertTrue(MainBackStack.openHejtoStatsRanking(stack, "#rowerowyrownik"))
        assertEquals(HejtoStatsRankingPage("rowerowyrownik"), stack.last())
        assertFalse(MainBackStack.openHejtoStatsRanking(stack, "rowerowyrownik"))
        assertFalse(MainBackStack.openHejtoStatsRanking(stack, "../x"))
        assertFalse(MainBackStack.openHejtoStatsRanking(stack, ""))
        assertTrue(MainBackStack.openHejtoStatsRanking(stack, "bębensmalcu"), "the weigh-in challenge has a Polish letter")
        assertEquals(4, stack.size)
    }

    @Test
    fun aPersonIsPushedForAPlainUserNameOnlyAndOnce() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed, HejtoStatsPage)
        assertTrue(MainBackStack.openHejtoStatsUser(stack, "@rider_one"))
        assertEquals(HejtoStatsUserPage("rider_one"), stack.last())
        assertFalse(MainBackStack.openHejtoStatsUser(stack, "RIDER_ONE"))
        assertFalse(MainBackStack.openHejtoStatsUser(stack, "a/../b"))
        assertFalse(MainBackStack.openHejtoStatsUser(stack, " "))
        assertEquals(3, stack.size)
    }

    @Test
    fun theStatsPagesAreNotTabsSoTheBottomBarIsHiddenWhileTheyShow() {
        assertFalse(MainBackStack.showsShellChrome(listOf(MainDestination.Feed, HejtoStatsPage)))
        assertFalse(MainBackStack.showsShellChrome(listOf(MainDestination.Feed, HejtoStatsPage, HejtoStatsRankingPage("sztafeta"))))
    }
}
