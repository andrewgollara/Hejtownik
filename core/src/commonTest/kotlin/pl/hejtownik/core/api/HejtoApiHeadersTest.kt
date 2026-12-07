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
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class HejtoApiHeadersTest {

    @Test
    fun politeHeadersAndBearerOnAuthenticatedRequests() = runTest {
        val h = apiOver(FakeTokenSource(token = "T1")) { respond("""{"ok":true}""", HttpStatusCode.OK, jsonHeaders) }
        val result = h.api.get("/account/notifications", deserializer = JsonObject.serializer(), authMode = AuthMode.Required)
        assertIs<ApiResult.Ok<JsonObject>>(result)
        val request = h.requests.single()
        assertEquals("https://api.hejto.pl/account/notifications", request.url.toString())
        assertEquals(TEST_UA, request.headers[HttpHeaders.UserAgent])
        assertEquals("application/json", request.headers[HttpHeaders.Accept])
        assertEquals("pl-PL", request.headers[HttpHeaders.AcceptLanguage])
        assertEquals("Bearer T1", request.headers[HttpHeaders.Authorization])
        assertNull(request.headers[HttpHeaders.Cookie])
    }

    @Test
    fun globalPrivacyControlAndDoNotTrackAreSentOnEveryRequestAnonymousOnesToo() = runTest {
        val signedIn = apiOver(FakeTokenSource(token = "T1")) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        signedIn.api.get("/posts", deserializer = JsonObject.serializer())
        val anonymous = apiOver(FakeTokenSource(token = null)) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        anonymous.api.get("/posts", deserializer = JsonObject.serializer(), authMode = AuthMode.None)
        for (request in signedIn.requests + anonymous.requests) {
            assertEquals("1", request.headers["Sec-GPC"])
            assertEquals("1", request.headers["DNT"])
        }
    }

    @Test
    fun ifAvailableSendsBearerOnlyWhenLoggedIn() = runTest {
        val loggedOut = apiOver(FakeTokenSource(token = null)) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        loggedOut.api.get("/posts", deserializer = JsonObject.serializer())
        assertNull(loggedOut.requests.single().headers[HttpHeaders.Authorization])

        val loggedIn = apiOver(FakeTokenSource(token = "T1")) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        loggedIn.api.get("/posts", deserializer = JsonObject.serializer())
        assertEquals("Bearer T1", loggedIn.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun authModeNoneNeverSendsATokenEvenWhenLoggedIn() = runTest {
        val tokens = FakeTokenSource(token = "T1")
        val h = apiOver(tokens) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        h.api.get("/posts", deserializer = JsonObject.serializer(), authMode = AuthMode.None)
        assertNull(h.requests.single().headers[HttpHeaders.Authorization])
        assertEquals(0, tokens.accessTokenCalls, "a pure public read does not even ask for the token")
    }

    @Test
    fun requiredWithoutTokenIsUnauthorizedWithoutARequest() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), h.api.callNoContent(HttpMethod.Post, "/posts/x/likes"))
        assertEquals(0, h.requests.size)
    }

    @Test
    fun queryParametersKeepRepeatedKeysAndOrder() = runTest {
        val h = apiOver { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        h.api.get("/posts", query = listOf("tags[]" to "gownowpis", "tags[]" to "koty", "limit" to "3"), deserializer = JsonObject.serializer())
        val url = h.requests.single().url
        assertEquals(listOf("gownowpis", "koty"), url.parameters.getAll("tags[]"))
        assertEquals("3", url.parameters["limit"])
    }

    @Test
    fun jsonBodyIsSentAsApplicationJson() = runTest {
        val h = apiOver(FakeTokenSource(token = "T1")) { respond("""{"uuid":"1"}""", HttpStatusCode.Created, jsonHeaders) }
        val body = buildJsonObject { put("content", "Cześć!") }
        val result = h.api.call(HttpMethod.Post, "/posts/x/comments", jsonBody = body, deserializer = JsonObject.serializer())
        assertIs<ApiResult.Ok<JsonObject>>(result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("application/json", request.body.contentType?.withoutParameters()?.toString())
        assertEquals("""{"content":"Cześć!"}""", request.body.toByteArray().decodeToString())
    }

    @Test
    fun aTrailingSlashInTheBaseUrlDoesNotDoubleTheSlash() = runTest {
        val h = apiOver(baseUrl = "https://api.hejto.pl/") { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        h.api.get("/posts", deserializer = JsonObject.serializer())
        assertEquals("https://api.hejto.pl/posts", h.requests.single().url.toString())
    }

    @Test
    fun percentEncodedPathSegmentsArePassedThroughUntouched() = runTest {
        val h = apiOver { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        h.api.get("/users/Ala%20Ma%20Kota/posts", deserializer = JsonObject.serializer())
        assertEquals("/users/Ala%20Ma%20Kota/posts", h.requests.single().url.encodedPath)
    }
}
