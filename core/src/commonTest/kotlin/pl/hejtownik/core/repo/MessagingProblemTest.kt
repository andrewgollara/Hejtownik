package pl.hejtownik.core.repo

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.model.MessagingAccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

class MessagingProblemTest {

    private fun problem(error: ApiError, operation: MessagingOperation) = error.toMessagingProblem(operation)

    @Test
    fun unauthorizedIsSignedOutEverywhere() {
        for (operation in MessagingOperation.entries) {
            assertEquals(MessagingProblem.SignedOut, problem(ApiError.Unauthorized, operation), operation.name)
        }
    }

    @Test
    fun forbiddenOnStartAndSendIsNotAllowed() {
        assertEquals(MessagingProblem.NotAllowed, problem(ApiError.Forbidden, MessagingOperation.Start))
        assertEquals(MessagingProblem.NotAllowed, problem(ApiError.Forbidden, MessagingOperation.Send))
    }

    @Test
    fun forbiddenOnWritesToAnExistingConversationOrMessageIsNotAllowed() {
        for (operation in listOf(MessagingOperation.Archive, MessagingOperation.Delete, MessagingOperation.DeleteMessage)) {
            assertEquals(MessagingProblem.NotAllowed, problem(ApiError.Forbidden, operation), operation.name)
        }
    }

    @Test
    fun forbiddenOnReadingAConversationThatIsNotYoursIsMissing() {
        for (operation in listOf(MessagingOperation.Open, MessagingOperation.Messages, MessagingOperation.MarkRead)) {
            assertEquals(MessagingProblem.Missing, problem(ApiError.Forbidden, operation), operation.name)
        }
    }

    @Test
    fun noAccessComesOnlyFromTheProbesVerdictNotFromAnApiError() {

        assertEquals(MessagingProblem.Unavailable, problem(ApiError.Forbidden, MessagingOperation.CheckAccess))
        assertEquals(MessagingProblem.Unavailable, problem(ApiError.Forbidden, MessagingOperation.List), "the list is the account's own: not a blocked-by-someone refusal")
        assertEquals(MessagingProblem.NoAccess, MessagingAccess.NoAccess(null).toMessagingProblem())
        assertEquals(null, MessagingAccess.Verified.toMessagingProblem())
        assertEquals(null, MessagingAccess.Unknown.toMessagingProblem())
    }

    @Test
    fun notFoundIsMissing() {
        for (operation in MessagingOperation.entries) {
            assertEquals(MessagingProblem.Missing, problem(ApiError.NotFound, operation), operation.name)
        }
    }

    @Test
    fun validationCarriesItsFieldsAndABoundedPlainDetail() {
        val fields = mapOf("content" to listOf("Za dluga"), "participants" to listOf("Nieznany"))
        val result = assertIs<MessagingProblem.Invalid>(problem(ApiError.Validation("Bad Request", fields), MessagingOperation.Send))
        assertEquals(fields, result.fields)
        assertEquals("Bad Request", result.detail)

        val long = assertIs<MessagingProblem.Invalid>(problem(ApiError.Validation("x".repeat(5000)), MessagingOperation.Send))
        assertEquals(200, long.detail.length)
    }

    @Test
    fun rateLimitKeepsTheRetryHint() {
        assertEquals(MessagingProblem.TooFast(30.seconds), problem(ApiError.RateLimited(30.seconds), MessagingOperation.Send))
        assertEquals(MessagingProblem.TooFast(null), problem(ApiError.RateLimited(null), MessagingOperation.Start))
    }

    @Test
    fun transportAndServerFailuresAreOfflineAndUnavailable() {
        assertEquals(MessagingProblem.Offline, problem(ApiError.Network(RuntimeException("x")), MessagingOperation.List))
        assertEquals(MessagingProblem.Unavailable, problem(ApiError.Server(503), MessagingOperation.List))
        assertEquals(MessagingProblem.Unavailable, problem(ApiError.Decoding("/conversations", "unreadable JSON"), MessagingOperation.Open))
        assertEquals(MessagingProblem.Unavailable, problem(ApiError.Conflict, MessagingOperation.Start))
        assertEquals(MessagingProblem.Unavailable, problem(ApiError.Locked, MessagingOperation.Send))
    }

    @Test
    fun aFailedReloginIsSignedOutOrOffline() {
        assertEquals(MessagingProblem.SignedOut, problem(ApiError.LoginFailed(LoginError.InvalidCredentials), MessagingOperation.List))
        assertEquals(MessagingProblem.Offline, problem(ApiError.LoginFailed(LoginError.Network(RuntimeException("x"))), MessagingOperation.List))
        assertEquals(MessagingProblem.Unavailable, problem(ApiError.LoginFailed(LoginError.BotProtection), MessagingOperation.List))
        assertEquals(MessagingProblem.TooFast(5.seconds), problem(ApiError.LoginFailed(LoginError.RateLimited(5.seconds)), MessagingOperation.List))
    }

    @Test
    fun invalidFieldsAreCappedForDisplay() {
        val many = (1..40).associate { "field$it" to List(8) { n -> "m".repeat(500) + n } }
        val result = assertIs<MessagingProblem.Invalid>(problem(ApiError.Validation("d", many), MessagingOperation.Send))

        assertEquals(10, result.fields.size)
        assertEquals(listOf("field1", "field2", "field3"), result.fields.keys.take(3))
        for (messages in result.fields.values) {
            assertEquals(3, messages.size)
            assertEquals(true, messages.all { it.length == 200 })
        }
        val longKey = assertIs<MessagingProblem.Invalid>(problem(ApiError.Validation("d", mapOf("k".repeat(900) to listOf("x"))), MessagingOperation.Send))
        assertEquals(200, longKey.fields.keys.single().length)
    }
}
