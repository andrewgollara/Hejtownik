package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HejtoApiAuthTest {

    private val unauthorizedBody = "The resource server rejected the request."

    @Test
    fun unauthorizedIsRefreshedAndRetriedOnce() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T2"))
        val h = apiOver(tokens) { request ->
            if (request.headers[HttpHeaders.Authorization] == "Bearer T2") respond("""{"ok":true}""", HttpStatusCode.OK, jsonHeaders)
            else respond(unauthorizedBody, HttpStatusCode.Unauthorized, jsonHeaders)
        }
        val result = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        assertIs<ApiResult.Ok<JsonObject>>(result)
        assertEquals(2, h.requests.size)
        assertEquals("Bearer T1", h.requests[0].headers[HttpHeaders.Authorization])
        assertEquals("Bearer T2", h.requests[1].headers[HttpHeaders.Authorization])
        assertEquals(listOf("T1"), tokens.refreshCalls)
    }

    @Test
    fun secondUnauthorizedAfterRetryGivesUpAndInformsTokenSource() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T2"))
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }
        val result = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(2, h.requests.size, "exactly one retry")
        assertEquals("Bearer T1", h.requests[0].headers[HttpHeaders.Authorization])
        assertEquals("Bearer T2", h.requests[1].headers[HttpHeaders.Authorization])
        assertEquals(listOf("T1", "T2"), tokens.refreshCalls, "the session layer learns that T2 was rejected too")
    }

    @Test
    fun aRefreshThatHandsBackTheSameTokenStillRetriesOnlyOnce() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T1"))
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }
        val result = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(2, h.requests.size)
        assertEquals(listOf("T1", "T1"), tokens.refreshCalls)
    }

    @Test
    fun refreshFailureSurfacesAsLoginFailed() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Failed(LoginError.InvalidCredentials))
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }
        val result = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        assertEquals(ApiResult.Err(ApiError.LoginFailed(LoginError.InvalidCredentials)), result)
        assertEquals(1, h.requests.size)
    }

    @Test
    fun refreshLoggedOutSurfacesAsUnauthorized() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.LoggedOut)
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }
        val result = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(1, h.requests.size)
        assertEquals(listOf("T1"), tokens.refreshCalls)
    }

    @Test
    fun unauthorizedWithoutTokenDoesNotRefresh() = runTest {

        val tokens = FakeTokenSource(token = null, outcome = RefreshOutcome.Refreshed("never"))
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }
        val result = h.api.get("/posts", deserializer = JsonObject.serializer())
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(1, h.requests.size)
        assertEquals(emptyList(), tokens.refreshCalls)
    }

    @Test
    fun unauthorizedOnAPublicNoneModeReadNeverRefreshesEvenWhenLoggedIn() = runTest {

        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("never"))
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }
        val result = h.api.get("/posts", deserializer = JsonObject.serializer(), authMode = AuthMode.None)
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(1, h.requests.size)
        assertEquals(emptyList(), tokens.refreshCalls)
    }

    @Test
    fun unauthorizedWithPlainTextBodyMapsToUnauthorized() = runTest {
        val h = apiOver(FakeTokenSource(token = "T1", outcome = RefreshOutcome.LoggedOut)) {
            respond(unauthorizedBody, HttpStatusCode.Unauthorized, jsonHeaders)
        }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), h.api.get("/account/notifications", deserializer = JsonObject.serializer()))
    }

    @Test
    fun ifAvailableAlsoRefreshesAStaleToken() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T2"))
        val h = apiOver(tokens) { request ->
            if (request.headers[HttpHeaders.Authorization] == "Bearer T2") respond("{}", HttpStatusCode.OK, jsonHeaders)
            else respond("", HttpStatusCode.Unauthorized)
        }
        assertIs<ApiResult.Ok<JsonObject>>(h.api.get("/posts", deserializer = JsonObject.serializer()))
        assertEquals(2, h.requests.size)
    }

    @Test
    fun theRetryResendsTheSameJsonBody() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T2"))
        val h = apiOver(tokens) { request ->
            if (request.headers[HttpHeaders.Authorization] == "Bearer T2") respond("""{"uuid":"1"}""", HttpStatusCode.Created, jsonHeaders)
            else respond("", HttpStatusCode.Unauthorized)
        }
        val body = buildJsonObject { put("content", "Cześć!") }
        assertIs<ApiResult.Ok<JsonObject>>(h.api.call(HttpMethod.Post, "/posts/x/comments", jsonBody = body, deserializer = JsonObject.serializer()))
        assertEquals(2, h.requests.size)
        assertEquals("""{"content":"Cześć!"}""", h.requests[0].body.toByteArray().decodeToString())
        assertEquals("""{"content":"Cześć!"}""", h.requests[1].body.toByteArray().decodeToString())
    }

    @Test
    fun aRateLimitedAttemptAfterARefreshDoesNotRefreshAgain() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T2"))
        var calls = 0
        val h = apiOver(tokens) { request ->
            calls++
            when {
                request.headers[HttpHeaders.Authorization] == "Bearer T1" -> respond("", HttpStatusCode.Unauthorized)
                calls == 2 -> respond("", HttpStatusCode.TooManyRequests)
                else -> respond("{}", HttpStatusCode.OK, jsonHeaders)
            }
        }
        assertIs<ApiResult.Ok<JsonObject>>(h.api.get("/posts", deserializer = JsonObject.serializer()))
        assertEquals(3, h.requests.size)
        assertEquals(listOf("T1"), tokens.refreshCalls)
    }

    private fun publicOnlyWhenAnonymous(tokens: FakeTokenSource) = apiOver(tokens) { request ->
        if (request.headers[HttpHeaders.Authorization] != null) respond("", HttpStatusCode.Unauthorized)
        else respond("""{"ok":true}""", HttpStatusCode.OK, jsonHeaders)
    }

    @Test
    fun ifAvailableRetriesAnonymouslyWhenTheRenewalFails() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Failed(LoginError.FlowChanged("login flow changed")))
        val h = publicOnlyWhenAnonymous(tokens)

        val result = h.api.get("/posts", deserializer = JsonObject.serializer())

        assertIs<ApiResult.Ok<JsonObject>>(result)
        assertEquals(2, h.requests.size)
        assertEquals("Bearer T1", h.requests[0].headers[HttpHeaders.Authorization])
        assertNull(h.requests[1].headers[HttpHeaders.Authorization], "the retry is anonymous")
        assertEquals(listOf("T1"), tokens.refreshCalls)
    }

    @Test
    fun ifAvailableRetriesAnonymouslyWhenTheSessionIsGone() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.LoggedOut)
        val h = publicOnlyWhenAnonymous(tokens)

        val result = h.api.get("/posts", deserializer = JsonObject.serializer())

        assertIs<ApiResult.Ok<JsonObject>>(result)
        assertEquals(2, h.requests.size)
        assertNull(h.requests[1].headers[HttpHeaders.Authorization])
        assertEquals(listOf("T1"), tokens.refreshCalls)
    }

    @Test
    fun anAnonymousRetryThatIsRejectedTooStillEndsInUnauthorizedAfterOneRetry() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Failed(LoginError.InvalidCredentials))
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }

        val result = h.api.get("/posts", deserializer = JsonObject.serializer())

        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(2, h.requests.size, "exactly one retry")
        assertNull(h.requests[1].headers[HttpHeaders.Authorization])
        assertEquals(listOf("T1"), tokens.refreshCalls, "no further refresh for a request that carries no token")
    }

    @Test
    fun requiredStillSurfacesAFailedRenewalInsteadOfGoingAnonymous() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Failed(LoginError.InvalidCredentials))
        val h = publicOnlyWhenAnonymous(tokens)

        val result = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)

        assertEquals(ApiResult.Err(ApiError.LoginFailed(LoginError.InvalidCredentials)), result)
        assertEquals(1, h.requests.size, "a Required call is never silently downgraded")
    }

    @Test
    fun theAnonymousRetryIsLoggedWithoutAnySecret() = runTest {
        val lines = mutableListOf<String>()
        val tokens = FakeTokenSource(token = "FAKE_ACCESS_TOKEN_7f3a", outcome = RefreshOutcome.LoggedOut)
        val h = apiOver(tokens, logger = { lines += it }) { request ->
            if (request.headers[HttpHeaders.Authorization] != null) respond("", HttpStatusCode.Unauthorized)
            else respond("{}", HttpStatusCode.OK, jsonHeaders)
        }
        assertIs<ApiResult.Ok<JsonObject>>(h.api.get("/posts", deserializer = JsonObject.serializer()))

        assertTrue(lines.any { "no replacement token, retrying anonymously" in it }, lines.toString())
        assertTrue(lines.none { "FAKE_ACCESS_TOKEN_7f3a" in it }, lines.toString())
    }

    private val unusableTokens = listOf("FAKE\r\nX-Injected: 1", "FAKE\nTOKEN", "FAKE\rTOKEN", "FAKE\u0000TOKEN", "FAKE\tTOKEN", "FAKE\u007FTOKEN")

    @Test
    fun anUnusableTokenIsNeverSentAndAnIfAvailableReadProceedsAnonymously() = runTest {
        for (bad in unusableTokens) {
            val lines = mutableListOf<String>()
            val tokens = FakeTokenSource(token = bad, outcome = RefreshOutcome.Refreshed("never"))
            val h = apiOver(tokens, logger = { lines += it }) { respond("{}", HttpStatusCode.OK, jsonHeaders) }

            val result = h.api.get("/posts", deserializer = JsonObject.serializer())

            assertIs<ApiResult.Ok<JsonObject>>(result, bad.encodeToByteArray().toList().toString())
            assertNull(h.requests.single().headers[HttpHeaders.Authorization])
            assertTrue(lines.any { "token unusable" in it }, lines.toString())
            assertTrue(lines.none { "FAKE" in it || "X-Injected" in it }, "the token value is never logged: $lines")
            assertEquals(emptyList(), tokens.refreshCalls)
        }
    }

    @Test
    fun anUnusableTokenFailsARequiredCallTypedWithoutARequest() = runTest {
        for (bad in unusableTokens) {
            val tokens = FakeTokenSource(token = bad)
            val h = apiOver(tokens) { respond("{}", HttpStatusCode.OK, jsonHeaders) }

            val result = h.api.callNoContent(HttpMethod.Post, "/posts/x/likes")

            assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
            assertEquals(0, h.requests.size)
        }
    }

    @Test
    fun anUnusableReplacementTokenIsTreatedAsNoReplacement() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("FAKE\r\nTOKEN"))
        val publicRead = publicOnlyWhenAnonymous(tokens)
        assertIs<ApiResult.Ok<JsonObject>>(publicRead.api.get("/posts", deserializer = JsonObject.serializer()))
        assertEquals(2, publicRead.requests.size)
        assertNull(publicRead.requests[1].headers[HttpHeaders.Authorization])

        val requiredTokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("FAKE\r\nTOKEN"))
        val required = publicOnlyWhenAnonymous(requiredTokens)
        val result = required.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(1, required.requests.size)
    }

    @Test
    fun aTokenWithOrdinaryPrintableCharactersIsStillSent() = runTest {
        val tokens = FakeTokenSource(token = "eyJhbGciOi.JIUzI1NiJ9 ~!#\$%&'()*+,-./:;<=>?@[]^_`{|}")
        val h = apiOver(tokens) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        h.api.get("/posts", deserializer = JsonObject.serializer())
        assertEquals("Bearer ${tokens.token}", h.requests.single().headers[HttpHeaders.Authorization])
    }
}
