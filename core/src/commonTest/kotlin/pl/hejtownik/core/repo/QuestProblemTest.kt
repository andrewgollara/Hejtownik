package pl.hejtownik.core.repo

import pl.hejtownik.core.api.ApiError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

class QuestProblemTest {
    @Test
    fun everyStatusHasItsOwnReading() {
        assertEquals(QuestProblem.SignedOut, ApiError.Unauthorized.toQuestProblem())
        assertEquals(QuestProblem.NotAllowed, ApiError.Forbidden.toQuestProblem())
        assertEquals(QuestProblem.NotAvailable, ApiError.NotFound.toQuestProblem())
        assertEquals(QuestProblem.NotNow(null), ApiError.Conflict.toQuestProblem())
        assertEquals(QuestProblem.TooManyRequests(30.seconds), ApiError.RateLimited(30.seconds).toQuestProblem())
        assertEquals(QuestProblem.Server, ApiError.Server(503).toQuestProblem())
    }

    @Test
    fun aValidationAnswerKeepsItsTextShortenedAndSingleLine() {
        val p = assertIs<QuestProblem.Refused>(ApiError.Validation("Za wcześnie\n" + "x".repeat(500)).toQuestProblem())
        assertEquals(200, p.detail.length)
        assertEquals(false, p.detail.contains('\n'))
    }

    @Test
    fun aTransportFailureIsOffline() {
        assertEquals(QuestProblem.Offline, ApiError.Network(RuntimeException("secret url")).toQuestProblem())
        assertEquals(QuestProblem.Unexpected, ApiError.Decoding("/account/quests", "x").toQuestProblem())
    }
}
