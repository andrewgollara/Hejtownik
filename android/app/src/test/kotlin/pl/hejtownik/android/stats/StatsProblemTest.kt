package pl.hejtownik.android.stats

import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.core.stats.StatsError
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

class StatsProblemTest {

    @Test
    fun aNotFoundOnAPageThatShouldBeThereMeansTheFormatChanged() {
        assertEquals(StatsProblem.FormatChanged, StatsError.NotFound.toProblem(shouldExist = true))
    }

    @Test
    fun aNotFoundOnAPageThatMayReallyBeMissingIsJustMissing() {
        assertEquals(StatsProblem.NotFound, StatsError.NotFound.toProblem(shouldExist = false))
    }

    @Test
    fun aPageTheParserCouldNotReadOrThatIsTooBigIsAFormatChangeWhateverTheCaller() {
        for (shouldExist in listOf(true, false)) {
            assertEquals(StatsProblem.FormatChanged, StatsError.Unrecognised.toProblem(shouldExist))
            assertEquals(StatsProblem.FormatChanged, StatsError.TooLarge.toProblem(shouldExist))
        }
    }

    @Test
    fun theSiteAskingForABreakAndAnotherCooldownAreTwoKindsOfPause() {
        assertEquals(StatsProblem.Paused(PauseReason.SiteAskedForBreak, 99L), StatsError.BackingOff(429, 99L).toProblem(true))
        assertEquals(StatsProblem.Paused(PauseReason.OtherCooldown, null), StatsError.HeldOff(null).toProblem(true))
        assertEquals(StatsProblem.Paused(PauseReason.OtherCooldown, 5L), StatsError.HeldOff(5L).toProblem(true))
    }

    @Test
    fun noConnectionAndAClosedRouteAreToldApart() {
        assertEquals(StatsProblem.Offline, StatsError.Network(IOException("down")).toProblem(true))
        assertEquals(StatsProblem.RouteDown, StatsError.RouteBlocked(RouteState.Blocked(RouteBlock.TunnelDown)).toProblem(true))
    }

    @Test
    fun anythingElseIsUnexpected() {
        assertEquals(StatsProblem.Unexpected, StatsError.Unexpected(418).toProblem(true))
        assertEquals(StatsProblem.Unexpected, StatsError.InvalidRequest("tag").toProblem(true))
    }
}
