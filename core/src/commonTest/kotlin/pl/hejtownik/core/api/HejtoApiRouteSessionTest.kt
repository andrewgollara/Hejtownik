package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

class HejtoApiRouteSessionTest {

    private suspend fun after401(outcome: RefreshOutcome): ApiError {
        val tokens = FakeTokenSource(token = "T1", outcome = outcome)
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }
        val result = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        return assertIs<ApiResult.Err>(result).error
    }

    @Test
    fun aRenewalThatGotNoAnswerIsNotALoginFailure() = runTest {
        val cause = RuntimeException("timeout")
        assertEquals(ApiError.Network(cause), after401(RefreshOutcome.Failed(LoginError.Network(cause))))
        assertEquals(ApiError.RateLimited(5.seconds), after401(RefreshOutcome.Failed(LoginError.RateLimited(5.seconds))))
        assertEquals(ApiError.Challenge, after401(RefreshOutcome.Failed(LoginError.BotProtection)))
    }

    @Test
    fun aVerdictAboutTheLoginStaysALoginFailure() = runTest {
        assertEquals(ApiError.LoginFailed(LoginError.InvalidCredentials), after401(RefreshOutcome.Failed(LoginError.InvalidCredentials)))
        val changed = LoginError.FlowChanged("x")
        assertEquals(ApiError.LoginFailed(changed), after401(RefreshOutcome.Failed(changed)))
    }

    @Test
    fun aForbiddenAnswerOnALoggedInCallNeverAsksTheSessionAnything() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.LoggedOut)
        val h = apiOver(tokens) { respond("<html>blocked</html>", HttpStatusCode.Forbidden, headersOf(HttpHeaders.ContentType, "text/html")) }

        val plain = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        val challenge = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required, detectChallenge = true)

        assertEquals(ApiError.Forbidden, assertIs<ApiResult.Err>(plain).error)
        assertEquals(ApiError.Challenge, assertIs<ApiResult.Err>(challenge).error)
        assertEquals(emptyList(), tokens.refreshCalls, "a 403 or a challenge page is not a reason to renew, let alone to end, the session")
    }
}
