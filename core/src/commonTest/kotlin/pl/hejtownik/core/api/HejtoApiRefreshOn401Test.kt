package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class HejtoApiRefreshOn401Test {

    private fun tokens() = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T2"))

    @Test
    fun aRejectedTokenIsUnauthorizedWithoutAnyRefreshOnGet() = runTest {
        val tokens = tokens()
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }

        val result = h.api.get("/conversations", deserializer = JsonObject.serializer(), authMode = AuthMode.Required, refreshOn401 = false)

        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(1, h.requests.size, "no retry")
        assertEquals(emptyList(), tokens.refreshCalls, "refreshAfterUnauthorized must never be called")
    }

    @Test
    fun theSameHoldsOnGetPageCallCallForReplyAndCallNoContent() = runTest {
        val tokens = tokens()
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }

        val page = h.api.getPage("/conversations", itemDeserializer = String.serializer(), authMode = AuthMode.Required, refreshOn401 = false)
        val call = h.api.call(HttpMethod.Post, "/conversations", deserializer = JsonObject.serializer(), refreshOn401 = false)
        val reply = h.api.callForReply(HttpMethod.Post, "/conversations", refreshOn401 = false)
        val noContent = h.api.callNoContent(HttpMethod.Get, "/conversations", refreshOn401 = false)

        assertEquals(ApiResult.Err(ApiError.Unauthorized), page)
        assertEquals(ApiResult.Err(ApiError.Unauthorized), call)
        assertEquals(ApiResult.Err(ApiError.Unauthorized), reply)
        assertEquals(ApiResult.Err(ApiError.Unauthorized), noContent)
        assertEquals(4, h.requests.size)
        assertEquals(emptyList(), tokens.refreshCalls)
    }

    @Test
    fun theTokenIsStillSentAsUsual() = runTest {
        val h = apiOver(tokens()) { respond("""{"ok":true}""", HttpStatusCode.OK, jsonHeaders) }

        val result = h.api.get("/conversations", deserializer = JsonObject.serializer(), authMode = AuthMode.Required, refreshOn401 = false)

        assertIs<ApiResult.Ok<JsonObject>>(result)
        assertEquals("Bearer T1", h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun aForbiddenAnswerIsForbiddenAndNeverTouchesTheTokenSource() = runTest {
        val tokens = tokens()
        val h = apiOver(tokens) { respond("""{"message":"no scope"}""", HttpStatusCode.Forbidden, jsonHeaders) }

        val result = h.api.get("/conversations", deserializer = JsonObject.serializer(), authMode = AuthMode.Required, refreshOn401 = false)

        assertEquals(ApiError.Forbidden, assertIs<ApiResult.Err>(result).error)
        assertEquals(emptyList(), tokens.refreshCalls)
    }

    @Test
    fun aPublicReadWithRefreshOff401sTooInsteadOfGoingAnonymous() = runTest {
        val tokens = tokens()
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }

        val result = h.api.get("/posts", deserializer = JsonObject.serializer(), authMode = AuthMode.IfAvailable, refreshOn401 = false)

        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(1, h.requests.size)
        assertEquals(emptyList(), tokens.refreshCalls)
    }

    @Test
    fun theDefaultStillRefreshesOnce() = runTest {
        val tokens = tokens()
        val h = apiOver(tokens) { request ->
            if (request.headers[HttpHeaders.Authorization] == "Bearer T2") respond("""{"ok":true}""", HttpStatusCode.OK, jsonHeaders)
            else respond("", HttpStatusCode.Unauthorized)
        }

        val result = h.api.get("/conversations", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)

        assertIs<ApiResult.Ok<JsonObject>>(result)
        assertEquals(listOf("T1"), tokens.refreshCalls)
    }

    @Test
    fun aRateLimitFollowedBy401NeverRefreshesEither() = runTest {
        val tokens = tokens()
        var calls = 0
        val h = apiOver(tokens) {
            if (calls++ == 0) respond("", HttpStatusCode.TooManyRequests, io.ktor.http.headersOf(HttpHeaders.RetryAfter, "1")) else respond("", HttpStatusCode.Unauthorized)
        }

        val result = h.api.get("/conversations", deserializer = JsonObject.serializer(), authMode = AuthMode.Required, refreshOn401 = false)

        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(2, calls, "the 429 was waited out once, then the 401 ended it")
        assertEquals(emptyList(), tokens.refreshCalls)
    }
}
