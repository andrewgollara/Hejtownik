package pl.hejtownik.android.commandcenter

import pl.hejtownik.android.commandcenter.CommandCenterWidgetFixtures.report
import pl.hejtownik.core.livewatch.source.ReportsState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ReportQueueModelTest {
    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)

    private fun state(vararg reports: pl.hejtownik.core.livewatch.source.LiveReport, total: Int? = reports.size) =
        ReportsState(total = total, items = reports.toList(), updatedAt = now)

    @Test
    fun reportsAboutTheSameContentFormOneGroupInTheOrderOfTheirFirstReport() {
        val view = ReportQueueModel.build(
            state(
                report("1", now - 1.minutes, identifier = "a"),
                report("2", now - 2.minutes, identifier = "b"),
                report("3", now - 3.minutes, identifier = "a"),
            ),
        )
        assertEquals(listOf("post:a", "post:b"), view.rows.map { it.key })
        assertEquals(listOf(2, 1), view.rows.map { it.reportCount })
    }

    @Test
    fun onlyTheFirstFiveGroupsAreShownAndTheRestIsCounted() {
        val reports = (1..8).map { report("r$it", now - it.minutes, identifier = "w$it") }.toTypedArray()
        val view = ReportQueueModel.build(state(*reports, total = 14))
        assertEquals(5, view.rows.size)
        assertEquals(3, view.moreGroups)
        assertEquals(14, view.total)
    }

    @Test
    fun reasonsAreCountedMostFrequentFirstAndTheAgeIsTheOldestReport() {
        val row = ReportQueueModel.build(
            state(
                report("1", now - 5.minutes, identifier = "a", reason = "duplicate"),
                report("2", now - 30.minutes, identifier = "a", reason = "spam-flood"),
                report("3", now - 10.minutes, identifier = "a", reason = "spam-flood"),
            ),
        ).rows.single()
        assertEquals(listOf("spam-flood" to 2, "duplicate" to 1), row.reasons)
        assertEquals(now - 30.minutes, row.oldestAt)
    }

    @Test
    fun theBotAgreesWhenItWouldUpholdTheLeadingReason() {
        val row = ReportQueueModel.build(
            state(
                report("1", now, identifier = "a", reason = "spam-flood", bot = "resolved", confidence = 70),
                report("2", now, identifier = "a", reason = "spam-flood", bot = "resolved", confidence = 87),
                report("3", now, identifier = "a", reason = "duplicate", bot = "rejected", confidence = 99),
            ),
        ).rows.single()
        assertEquals(BotSuggestion(BotStance.Agrees, 87), row.bot)
    }

    @Test
    fun theBotDisagreesWhenItWouldRejectTheLeadingReason() {
        val row = ReportQueueModel.build(
            state(report("1", now, identifier = "a", bot = "rejected", confidence = 64)),
        ).rows.single()
        assertEquals(BotSuggestion(BotStance.Disagrees, 64), row.bot)
    }

    @Test
    fun mixedAnswersOnTheLeadingReasonAreSplitAndNoSuggestionIsNull() {
        val split = ReportQueueModel.build(
            state(
                report("1", now, identifier = "a", bot = "resolved", confidence = 50),
                report("2", now, identifier = "a", bot = "rejected", confidence = 60),
            ),
        ).rows.single()
        assertEquals(BotStance.Split, split.bot?.stance)
        assertNull(ReportQueueModel.build(state(report("3", now, identifier = "b"))).rows.single().bot)
    }

    @Test
    fun theAutomoderatorMarkIsKeptIfAnyReportCameFromTheBot() {
        val row = ReportQueueModel.build(
            state(report("1", now, identifier = "a"), report("2", now, identifier = "a", auto = true)),
        ).rows.single()
        assertEquals(true, row.automoderator)
    }

    @Test
    fun anEmptyQueueHasNoRowsAndKeepsItsTotal() {
        val view = ReportQueueModel.build(ReportsState(total = 0, items = emptyList(), updatedAt = now))
        assertEquals(emptyList(), view.rows)
        assertEquals(0, view.total)
        assertEquals(0, view.moreGroups)
    }
}
