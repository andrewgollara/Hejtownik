package pl.hejtownik.core.livewatch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class LiveCadenceTest {

    @Test
    fun hotBaseIntervalsAreTheSpecTable() {
        assertEquals(20.seconds, LiveCadence.hotBase(LiveSource.Reports))
        assertEquals(25.seconds, LiveCadence.hotBase(LiveSource.Posts))
        assertEquals(25.seconds, LiveCadence.hotBase(LiveSource.Comments))
        assertEquals(60.seconds, LiveCadence.hotBase(LiveSource.ReportsBot))
        assertEquals(120.seconds, LiveCadence.hotBase(LiveSource.Decisions))
        assertEquals(300.seconds, LiveCadence.hotBase(LiveSource.Posts24h))
        assertEquals(300.seconds, LiveCadence.hotBase(LiveSource.UsersTotal))
    }

    @Test
    fun zwyklyHotIsAboutTenPointTwoRequestsPerMinuteAndStaysUnderItsCeiling() {
        val rate = LiveCadence.hotRequestsPerMinute(LiveProfile.Zwykly)
        assertTrue(rate > 10.19 && rate < 10.21, "rate was $rate")
        assertTrue(rate <= LiveProfile.Zwykly.hotPerMinute)
    }

    @Test
    fun everyProfileHotRateFitsItsCeiling() {
        for (profile in LiveProfile.entries) {
            val rate = LiveCadence.hotRequestsPerMinute(profile)
            assertTrue(rate <= profile.hotPerMinute, "$profile $rate")
        }
        assertTrue(LiveCadence.hotRequestsPerMinute(LiveProfile.Oszczedny) in 3.3..3.5)
        assertTrue(LiveCadence.hotRequestsPerMinute(LiveProfile.Czujny) in 13.5..13.7)
    }

    @Test
    fun profileFactorsAndCeilingsAreTheSpecTable() {
        assertEquals(3.0, LiveProfile.Oszczedny.factor)
        assertEquals(1.0, LiveProfile.Zwykly.factor)
        assertEquals(0.75, LiveProfile.Czujny.factor)
        assertEquals(listOf(4, 2, 1), listOf(LiveTier.Hot, LiveTier.Warm, LiveTier.Idle).map { LiveProfile.Oszczedny.perMinute(it) })
        assertEquals(listOf(11, 4, 2), listOf(LiveTier.Hot, LiveTier.Warm, LiveTier.Idle).map { LiveProfile.Zwykly.perMinute(it) })
        assertEquals(listOf(14, 6, 3), listOf(LiveTier.Hot, LiveTier.Warm, LiveTier.Idle).map { LiveProfile.Czujny.perMinute(it) })
        assertEquals(listOf(800, 2_000, 3_000), LiveProfile.entries.map { it.dayCap })
        assertEquals(8, LiveCadence.BURST_ON_OPEN)
        assertEquals(0, LiveProfile.Zwykly.perMinute(LiveTier.Paused))
    }

    @Test
    fun tiersScaleTheIntervalAndTheRouteDoublesIt() {
        val hot = LiveCadence.interval(LiveSource.Reports, LiveTier.Hot, LiveProfile.Zwykly, routeSlow = false)
        assertEquals(20.seconds, hot)
        assertEquals(50.seconds, LiveCadence.interval(LiveSource.Reports, LiveTier.Warm, LiveProfile.Zwykly, false))
        assertEquals(120.seconds, LiveCadence.interval(LiveSource.Reports, LiveTier.Idle, LiveProfile.Zwykly, false))
        assertEquals(120.seconds, LiveCadence.interval(LiveSource.Reports, LiveTier.Shadow, LiveProfile.Zwykly, false))
        assertEquals(60.seconds, LiveCadence.interval(LiveSource.Reports, LiveTier.Hot, LiveProfile.Oszczedny, false))
        assertEquals(15.seconds, LiveCadence.interval(LiveSource.Reports, LiveTier.Hot, LiveProfile.Czujny, false))
        assertEquals(40.seconds, LiveCadence.interval(LiveSource.Reports, LiveTier.Hot, LiveProfile.Zwykly, routeSlow = true))
    }

    @Test
    fun onlyTheReportsReadIsTheBaseCapability() {
        assertEquals(listOf(LiveSource.Reports), LiveSource.entries.filter { it.isBase })
        assertEquals(2, LiveSource.Decisions.requestCost)
    }
}
