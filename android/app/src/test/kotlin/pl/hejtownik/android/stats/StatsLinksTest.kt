package pl.hejtownik.android.stats

import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.designsystem.markdown.safeExternalUrlOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class StatsLinksTest {

    @Test
    fun theHomeAndARankingAreOnTheSite() {
        assertEquals("https://hejtostats.pl/", StatsLinks.home)
        assertEquals("https://hejtostats.pl/rowerowyrownik", StatsLinks.ranking("rowerowyrownik"))
        assertEquals("https://hejtostats.pl/b%C4%99bensmalcu", StatsLinks.ranking("#Bebensmalcu"))
        assertNull(StatsLinks.ranking("not a tag"), "an unknown tag has no address the app would build")
    }

    @Test
    fun addEntryIsTheSitesOwnFormOfThatChallenge() {
        assertEquals("https://hejtostats.pl/rowerowyrownik/add", StatsLinks.addEntry("rowerowyrownik"))
        assertEquals("https://hejtostats.pl/pompujwpoprzekziemi/add", StatsLinks.addEntry("#pompujwpoprzekziemi"))
        assertEquals("https://hejtostats.pl/b%C4%99bensmalcu/add_custom", StatsLinks.addEntry("bębensmalcu"))
        assertEquals("https://hejtostats.pl/b%C4%99bensmalcu/add_custom", StatsLinks.addEntry("bebensmalcu"))
    }

    @Test
    fun anUnknownChallengeHasNoAddEntryLink() {
        assertNull(StatsLinks.addEntry("nowywyzwaniaznikad"))
        assertNull(StatsLinks.addEntry("../../evil"))
        assertNull(StatsLinks.addEntry(""))
    }

    @Test
    fun aUserPageHoldsAPlainNameOnly() {
        assertEquals("https://hejtostats.pl/stats/user/Rider.Two", StatsLinks.user("@Rider.Two"))
        assertNull(StatsLinks.user("a/../b"))
        assertNull(StatsLinks.user("a b"))
        assertNull(StatsLinks.user(""))
    }

    @Test
    fun everyAddressPassesTheAppsOwnExternalLinkCheck() {
        val all = listOf(StatsLinks.home, StatsLinks.ranking("sztafeta"), StatsLinks.addEntry("sztafeta"), StatsLinks.addEntry("bebensmalcu"), StatsLinks.user("kasia"))
        for (url in all) assertEquals(url, safeExternalUrlOrNull(checkNotNull(url)))
    }

    @Test
    fun theLeaveQuestionSaysWhereTheBrowserGoesWhenTheRouteIsOn() {
        val off = StatsLinks.leaveQuestion(RouteMode.Off)
        val tor = StatsLinks.leaveQuestion(RouteMode.Tor)
        val wireGuard = StatsLinks.leaveQuestion(RouteMode.WireGuard)
        val proxy = StatsLinks.leaveQuestion(RouteMode.Proxy)
        assertEquals(4, setOf(off, tor, wireGuard, proxy).size, "each mode has its own words")
        assertNotEquals(off, tor)
        assertEquals(pl.hejtownik.android.R.string.route_leave_link, tor, "the Tor sentence is the shared one, not a copy")
    }
}
