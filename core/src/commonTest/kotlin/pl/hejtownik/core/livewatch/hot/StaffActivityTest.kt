package pl.hejtownik.core.livewatch.hot

import pl.hejtownik.core.livewatch.TestEpoch
import pl.hejtownik.core.livewatch.source.LiveDecision
import pl.hejtownik.core.model.ModeratorLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class StaffActivityTest {
    private val now: Instant = TestEpoch + 30.hours

    private fun decision(
        n: Int,
        ago: Duration = 1.hours,
        waited: Duration? = 30.minutes,
        rejected: Boolean = false,
        actions: List<String> = listOf("deleted"),
        moderator: String? = "mod_a",
    ) = LiveDecision("d$n", now - ago, rejected, actions, null, reportedAt = waited?.let { now - ago - it }, moderator = moderator)

    private fun view(decisions: List<LiveDecision>, level: ModeratorLevel = ModeratorLevel.Moderator1, optIn: Boolean = false) =
        StaffActivity.view(decisions, now, level, optIn)

    @Test
    fun theConstantsAreTheSpecNumbers() {
        assertEquals(24.hours, StaffActivityRules.WINDOW)
        assertEquals(12, StaffActivityRules.BINS)
        assertEquals(2.hours, StaffActivityRules.BIN)
        assertEquals(3, StaffActivityRules.MIN_WAITS)
        assertEquals(ModeratorLevel.Admin, StaffActivityRules.BREAKDOWN_MIN_LEVEL)
        assertEquals(20, StaffActivityRules.PAGE)
    }

    @Test
    fun onlyTheLastDayIsCounted() {
        val summary = view(listOf(decision(1, ago = 23.hours + 59.minutes), decision(2, ago = 24.hours + 1.minutes), decision(3, ago = 5.minutes))).summary
        assertEquals(2, summary.count)
        assertFalse(summary.atLeast)
    }

    @Test
    fun resolvedAndRejectedAreCountedApart() {
        val summary = view(listOf(decision(1), decision(2), decision(3, rejected = true))).summary
        assertEquals(2, summary.resolved)
        assertEquals(1, summary.rejected)
    }

    @Test
    fun theMedianWaitNeedsThreeSamplesAndIsTheMiddleOne() {
        assertNull(view(listOf(decision(1), decision(2))).summary.medianWait)
        val odd = view(listOf(decision(1, waited = 10.minutes), decision(2, waited = 50.minutes), decision(3, waited = 30.minutes))).summary
        assertEquals(30.minutes, odd.medianWait)
        val even = view(listOf(decision(1, waited = 10.minutes), decision(2, waited = 50.minutes), decision(3, waited = 30.minutes), decision(4, waited = 20.minutes))).summary
        assertEquals(25.minutes, even.medianWait)
        val unknown = view(listOf(decision(1, waited = null), decision(2, waited = null), decision(3, waited = null))).summary
        assertNull(unknown.medianWait, "no filing time, no wait")
    }

    @Test
    fun aDecisionBeforeItsReportWasFiledIsNotAWait() {
        val backwards = listOf(decision(1, waited = (-5).minutes), decision(2, waited = 10.minutes), decision(3, waited = 20.minutes))
        assertNull(view(backwards).summary.medianWait)
    }

    @Test
    fun theKindsOfActionAreCountedOncePerDecisionMostUsedFirst() {
        val summary = view(
            listOf(
                decision(1, actions = listOf("deleted", "ban")),
                decision(2, actions = listOf("deleted", "warning")),
                decision(3, actions = listOf("deleted")),
                decision(4, actions = listOf("moderator-note")),
                decision(5, actions = listOf("flagged")),
                decision(6, actions = emptyList()),
            ),
        ).summary
        assertEquals(
            listOf(StaffAction.Delete to 3, StaffAction.Ban to 1, StaffAction.Warn to 1, StaffAction.Note to 1, StaffAction.Other to 1).sortedByDescending { it.second }.toSet(),
            summary.actions.toSet(),
        )
        assertEquals(StaffAction.Delete, summary.actions.first().first)
        assertEquals(setOf(StaffAction.Delete), StaffActivity.kindsOf(decision(7, actions = listOf("deleted", "deleted"))))
        assertEquals(setOf(StaffAction.Ban), StaffActivity.kindsOf(decision(8, actions = listOf("account-locked"))))
    }

    @Test
    fun aFullPageThatDoesNotReachBackADayIsAFloor() {
        val full = (1..20).map { decision(it, ago = (it * 10).minutes) }
        assertTrue(view(full).summary.atLeast, "twenty resolved, the oldest 3.3 hours old: there may be more")
        val reaching = full.dropLast(1) + decision(99, ago = 25.hours)
        assertFalse(view(reaching).summary.atLeast, "the page reaches back past the window: nothing was cut")
        val short = (1..19).map { decision(it, ago = (it * 10).minutes) }
        assertFalse(view(short).summary.atLeast, "a short page is the whole list")
        val rejectedFull = (1..20).map { decision(it, ago = (it * 10).minutes, rejected = true) }
        assertTrue(view(rejectedFull).summary.atLeast, "the rejected list is judged on its own")
    }

    @Test
    fun theSeriesHasTwelveBinsAndSaysNothingWhereTheFeedDoesNotReach() {
        val full = (1..20).map { decision(it, ago = (it * 10).minutes) }
        val series = view(full).summary.series
        assertEquals(12, series.size)
        assertNull(series.first(), "a page cut at 3.3 hours knows nothing of the first bins")
        assertTrue(series.last()!! > 0f)
        val whole = view((1..5).map { decision(it, ago = (it * 90).minutes) }).summary.series
        assertTrue(whole.all { it != null }, "a list that is not cut reaches the whole day")
        assertEquals(5f, whole.filterNotNull().sum())
    }

    @Test
    fun anEmptyFeedIsAnEmptyDay() {
        val summary = view(emptyList()).summary
        assertEquals(0, summary.count)
        assertFalse(summary.atLeast)
        assertNull(summary.medianWait)
        assertTrue(summary.actions.isEmpty())
    }



    private val everyone = listOf(decision(1, moderator = "Ala"), decision(2, moderator = "ala"), decision(3, moderator = "Bruno"), decision(4, moderator = null), decision(5, ago = 30.hours, moderator = "Stary"))

    @Test
    fun noLevelBelowAdminEverGetsTheBreakdownEvenWithTheSwitchOn() {
        for (level in ModeratorLevel.entries.filter { it != ModeratorLevel.Admin }) {
            assertNull(view(everyone, level, optIn = true).breakdown, "$level")
        }
    }

    @Test
    fun anAdminWhoDidNotSwitchItOnGetsNoBreakdownEither() {
        assertNull(view(everyone, ModeratorLevel.Admin, optIn = false).breakdown)
    }

    @Test
    fun anAdminWithTheSwitchOnSeesWhoDecidedHowManyMostFirstWithinTheDay() {
        val breakdown = assertNotNull(view(everyone, ModeratorLevel.Admin, optIn = true).breakdown)
        assertEquals(listOf("Ala" to 2, "Bruno" to 1), breakdown.map { it.name to it.count })
    }

    @Test
    fun theBreakdownIsCappedAtEightModerators() {
        val many = (1..12).map { decision(it, moderator = "mod_$it") }
        assertEquals(8, assertNotNull(view(many, ModeratorLevel.Admin, optIn = true).breakdown).size)
    }

    @Test
    fun theAggregatesAreTheSameForEveryLevelAndCarryNoName() {
        val junior = view(everyone, ModeratorLevel.Moderator1, optIn = true).summary
        val admin = view(everyone, ModeratorLevel.Admin, optIn = true).summary
        assertEquals(junior, admin)
        val text = junior.toString()
        assertFalse("Ala" in text || "Bruno" in text || "mod_a" in text)
    }

    @Test
    fun noNameIsPrintedByAnythingThatHoldsOne() {
        val view = view(everyone, ModeratorLevel.Admin, optIn = true)
        val text = view.toString() + view.breakdown!!.joinToString() + everyone.joinToString()
        assertFalse("Ala" in text || "Bruno" in text || "Stary" in text, text)
    }
}
