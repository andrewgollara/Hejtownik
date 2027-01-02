package pl.hejtownik.android.watch

import pl.hejtownik.android.commandcenter.ExceptionOutcome
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.WatchLimits
import pl.hejtownik.core.watch.WatchList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PlanExceptionTest {
    private fun listOf(vararg entries: pl.hejtownik.core.watch.WatchEntry) = WatchList(entries = entries.toList())

    private val spam = entry("e1", "reklam", match = MatchMode.Contains)

    @Test
    fun anExceptionThatStopsTheMatchIsAddedToTheEntry() {
        val plan = planException(listOf(spam), "e1", "reklamacja", ContentKind.Post, WatchNow)
        assertEquals(ExceptionOutcome.Added, plan.outcome)
        assertEquals(listOf("reklamacja"), assertNotNull(plan.entry).exceptions)
    }

    @Test
    fun anExceptionAlreadyThereIsSaidSoAndNothingChanges() {
        val list = listOf(spam.copy(exceptions = listOf("Reklamacja")))
        val plan = planException(list, "e1", "reklamacja", ContentKind.Post, WatchNow)
        assertEquals(ExceptionOutcome.AlreadyThere, plan.outcome)
        assertNull(plan.entry)
    }

    @Test
    fun anExceptionThatWouldStopNothingIsRefused() {
        val plan = planException(listOf(spam), "e1", "reklam", ContentKind.Post, WatchNow)
        assertEquals(ExceptionOutcome.Ineffective, plan.outcome)
        assertNull(plan.entry)
    }

    @Test
    fun aMissingEntryAndAnEmptyTextAreRefused() {
        assertEquals(ExceptionOutcome.Unavailable, planException(listOf(spam), "zz", "reklamacja", ContentKind.Post, WatchNow).outcome)
        assertEquals(ExceptionOutcome.Ineffective, planException(listOf(spam), "e1", "  ", ContentKind.Post, WatchNow).outcome)
        assertEquals(ExceptionOutcome.Ineffective, planException(listOf(spam), "e1", "x".repeat(WatchLimits.MAX_EXCEPTION_TEXT + 1), ContentKind.Post, WatchNow).outcome)
    }

    @Test
    fun theLimitOfExceptionsIsRespected() {
        val full = spam.copy(exceptions = List(WatchLimits.MAX_EXCEPTIONS) { "reklam$it" })
        assertEquals(ExceptionOutcome.TooMany, planException(listOf(full), "e1", "reklamacja", ContentKind.Post, WatchNow).outcome)
    }

    private val oszust = entry("e2", "oszust", match = MatchMode.Exact)

    private fun refusedFor(matched: String) = planException(listOf(oszust), "e2", matched, ContentKind.Post, WatchNow)

    @Test
    fun aLookAlikeOfTheEntrysOwnWordIsRefusedNotSavedAsAnExceptionThatEndsTheEntry() {
        for (matched in listOf("oszúst", "Oszust", "ＯＳＺＵＳＴ", "osz\u3164ust", "osz\u200Bust", "𝗼𝘀𝘇𝘂𝘀𝘁")) {
            val plan = refusedFor(matched)
            assertEquals(ExceptionOutcome.Ineffective, plan.outcome, "refused: ${matched.map { it.code.toString(16) }}")
            assertNull(plan.entry)
        }
    }

    @Test
    fun aTextWithALineBreakOrACommaIsRefusedAndNeverSplitIntoSeveralExceptions() {
        for (matched in listOf("o\ns\nz\nu\ns\nt", "o\r\ns", "o,s,z,u,s,t", "oszust,x", "x\ny")) {
            val plan = refusedFor(matched)
            assertEquals(ExceptionOutcome.Ineffective, plan.outcome, "refused: ${matched.map { it.code.toString(16) }}")
            assertNull(plan.entry)
        }
    }

    @Test
    fun anExceptionAlreadyThereInADifferentShapeIsRecognised() {
        val list = listOf(oszust.copy(exceptions = listOf("oszustwo")))
        assertEquals(ExceptionOutcome.AlreadyThere, planException(list, "e2", "OSZUSTWO", ContentKind.Post, WatchNow).outcome)
        assertEquals(ExceptionOutcome.AlreadyThere, planException(list, "e2", "oszustwó", ContentKind.Post, WatchNow).outcome)
    }

    @Test
    fun anExceptionThatKeepsTheEntryWorkingIsStillAdded() {
        val plan = planException(listOf(oszust.copy(match = MatchMode.Contains, text = "oszust")), "e2", "oszustwo", ContentKind.Comment, WatchNow)
        assertEquals(ExceptionOutcome.Added, plan.outcome)
        assertEquals(listOf("oszustwo"), assertNotNull(plan.entry).exceptions)
    }
}
