package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HejtoApiReplyTest {

    private fun tokens() = FakeTokenSource(token = "T1")

    @Test
    fun returnsStatusLocationLinkAndBody() = runTest {
        val h = apiOver(tokens()) {
            respond(
                """{"uuid":"c1"}""",
                HttpStatusCode.Created,
                headersOf(
                    HttpHeaders.ContentType to listOf("application/json"),
                    HttpHeaders.Location to listOf("/conversations/c1"),
                    HttpHeaders.Link to listOf("<https://hub.example/.well-known/mercure>; rel=\"mercure\""),
                ),
            )
        }

        val reply = assertIs<ApiResult.Ok<ApiReply>>(h.api.callForReply(HttpMethod.Post, "/conversations")).value

        assertEquals(201, reply.status)
        assertEquals("/conversations/c1", reply.location)
        assertEquals("<https://hub.example/.well-known/mercure>; rel=\"mercure\"", reply.link)
        assertEquals("""{"uuid":"c1"}""", reply.body)
    }

    @Test
    fun anEmpty201HasNoHeadersAndAnEmptyBody() = runTest {
        val h = apiOver(tokens()) { respond("", HttpStatusCode.Created) }

        val reply = assertIs<ApiResult.Ok<ApiReply>>(h.api.callForReply(HttpMethod.Post, "/conversations")).value

        assertEquals(201, reply.status)
        assertNull(reply.location)
        assertNull(reply.link)
        assertEquals("", reply.body)
    }

    @Test
    fun sendsTheJsonBodyAndTheBearerThroughTheSamePipeline() = runTest {
        val h = apiOver(tokens()) { respond("", HttpStatusCode.Created) }

        h.api.callForReply(HttpMethod.Post, "/conversations", jsonBody = buildJsonObject { put("content", "hej") })

        val request = h.requests.single()
        assertEquals("Bearer T1", request.headers[HttpHeaders.Authorization])
        assertEquals("""{"content":"hej"}""", (request.body as io.ktor.http.content.TextContent).text)
    }

    @Test
    fun anUnsafePathIsRejectedBeforeAnythingIsSent() = runTest {
        val h = apiOver(tokens()) { respond("", HttpStatusCode.Created) }

        val result = h.api.callForReply(HttpMethod.Post, "//evil.example/x")

        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(result).error)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun aRequiredCallWithoutATokenIsUnauthorizedWithoutARequest() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { respond("", HttpStatusCode.Created) }

        assertEquals(ApiResult.Err(ApiError.Unauthorized), h.api.callForReply(HttpMethod.Post, "/conversations"))
        assertEquals(0, h.requests.size)
    }

    @Test
    fun errorsMapLikeEveryOtherCall() = runTest {
        val h = apiOver(tokens()) { respond("""{"errors":{"participants":["bad"]}}""", HttpStatusCode.BadRequest, jsonHeaders) }

        val error = assertIs<ApiResult.Err>(h.api.callForReply(HttpMethod.Post, "/conversations")).error

        assertEquals(mapOf("participants" to listOf("bad")), assertIs<ApiError.Validation>(error).fields)
    }

    @Test
    fun aRejectedTokenIsRefreshedOnceByDefault() = runTest {
        val tokens = FakeTokenSource(token = "T1", outcome = RefreshOutcome.Refreshed("T2"))
        val h = apiOver(tokens) { request ->
            if (request.headers[HttpHeaders.Authorization] == "Bearer T2") respond("", HttpStatusCode.Created) else respond("", HttpStatusCode.Unauthorized)
        }

        assertIs<ApiResult.Ok<ApiReply>>(h.api.callForReply(HttpMethod.Post, "/conversations"))
        assertEquals(listOf("T1"), tokens.refreshCalls)
    }

    @Test
    fun aBodyOverTheCapIsTreatedAsAbsentButTheHeadersSurvive() = runTest {
        val huge = "x".repeat(1_048_577)
        val h = apiOver(tokens()) {
            respond(huge, HttpStatusCode.Created, headersOf(HttpHeaders.Location to listOf("/conversations/c9")))
        }

        val reply = assertIs<ApiResult.Ok<ApiReply>>(h.api.callForReply(HttpMethod.Post, "/conversations")).value

        assertNull(reply.body)
        assertEquals("/conversations/c9", reply.location)
        assertTrue(reply.bodyTooLarge)
    }

    @Test
    fun anAbsurdlyLongLocationOrLinkIsDropped() = runTest {
        val long = "/conversations/" + "a".repeat(2_100)
        val h = apiOver(tokens()) {
            respond("", HttpStatusCode.Created, headersOf(HttpHeaders.Location to listOf(long), HttpHeaders.Link to listOf("<" + "b".repeat(2_100) + ">")))
        }

        val reply = assertIs<ApiResult.Ok<ApiReply>>(h.api.callForReply(HttpMethod.Post, "/conversations")).value

        assertNull(reply.location)
        assertNull(reply.link)
    }

    @Test
    fun theLocationJustUnderTheCapSurvives() = runTest {
        val edge = "/conversations/" + "a".repeat(2_048 - "/conversations/".length)
        val h = apiOver(tokens()) { respond("", HttpStatusCode.Created, headersOf(HttpHeaders.Location, edge)) }

        assertEquals(edge, assertIs<ApiResult.Ok<ApiReply>>(h.api.callForReply(HttpMethod.Post, "/conversations")).value.location)
    }
}
