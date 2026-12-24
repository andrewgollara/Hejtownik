package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonObject
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HejtoApiErrorTest {

    private suspend fun errorFor(status: HttpStatusCode, body: String): ApiError {
        val h = apiOver { respond(body, status, jsonHeaders) }
        return assertIs<ApiResult.Err>(h.api.get("/x", deserializer = JsonObject.serializer())).error
    }

    @Test fun badRequestFromRecordedFixture() = runTest {
        assertEquals(ApiError.Validation("Bad Request"), errorFor(HttpStatusCode.BadRequest, readFixture("error_400_rfc7807.json")))
    }
    @Test fun notFoundFromRecordedFixture() = runTest {
        assertEquals(ApiError.NotFound, errorFor(HttpStatusCode.NotFound, readFixture("error_404_message.json")))
    }
    @Test fun unauthorizedFromRecordedFixture() = runTest {
        assertEquals(ApiError.Unauthorized, errorFor(HttpStatusCode.Unauthorized, readFixture("error_401_empty.json")))
    }
    @Test fun forbidden() = runTest { assertEquals(ApiError.Forbidden, errorFor(HttpStatusCode.Forbidden, """{"message":"Brak dostępu"}""")) }
    @Test fun conflict() = runTest { assertEquals(ApiError.Conflict, errorFor(HttpStatusCode.Conflict, "")) }
    @Test fun locked() = runTest { assertEquals(ApiError.Locked, errorFor(HttpStatusCode.Locked, "")) }
    @Test fun unprocessableUsesMessage() = runTest {
        assertEquals(ApiError.Validation("Treść jest wymagana"), errorFor(HttpStatusCode.UnprocessableEntity, """{"message":"Treść jest wymagana"}"""))
    }
    @Test fun serverErrorWithHtmlBody() = runTest {
        assertEquals(ApiError.Server(502), errorFor(HttpStatusCode.BadGateway, "<html>502</html>"))
    }
    @Test fun internalServerError() = runTest { assertEquals(ApiError.Server(500), errorFor(HttpStatusCode.InternalServerError, "")) }

    private suspend fun resultFor(status: HttpStatusCode, body: String): ApiResult.Err {
        val h = apiOver { respond(body, status, jsonHeaders) }
        return assertIs<ApiResult.Err>(h.api.get("/x", deserializer = JsonObject.serializer()))
    }

    @Test
    fun aForbiddenOrServerErrorKeepsTheServersWordsAsTheDetailOfTheResult() = runTest {
        assertEquals("Brak dostępu", resultFor(HttpStatusCode.Forbidden, """{"message":"Brak dostępu"}""").detail)
        val server = resultFor(HttpStatusCode.InternalServerError, """{"title":"An error occurred","detail":"Database is down"}""")
        assertEquals(ApiError.Server(500), server.error)
        assertEquals("Database is down", server.detail)
        assertEquals(200, resultFor(HttpStatusCode.BadGateway, """{"message":"${"x".repeat(900)}"}""").detail?.length)
    }

    @Test
    fun noDetailForGatewayPagesEmptyBodiesOrOtherErrors() = runTest {
        assertNull(resultFor(HttpStatusCode.BadGateway, "<html>502 Bad Gateway</html>").detail)
        assertNull(resultFor(HttpStatusCode.InternalServerError, "").detail)
        assertNull(resultFor(HttpStatusCode.NotFound, """{"message":"Nie znaleziono"}""").detail)
        assertNull(resultFor(HttpStatusCode.BadRequest, """{"message":"Zły"}""").detail, "a validation error quotes the body itself")
    }

    private suspend fun explainedResultFor(status: HttpStatusCode, body: String): ApiResult.Err {
        val h = apiOver { respond(body, status, jsonHeaders) }
        return assertIs<ApiResult.Err>(h.api.callNoContent(io.ktor.http.HttpMethod.Post, "/x", authMode = AuthMode.None, explainRefusals = true))
    }

    @Test
    fun aConflictOrRateLimitKeepsTheServersWordsOnlyForACallThatAsks() = runTest {
        val conflict = explainedResultFor(HttpStatusCode.Conflict, """{"message":"Za wcześnie"}""")
        assertEquals(ApiError.Conflict, conflict.error)
        assertEquals("Za wcześnie", conflict.detail)
        val limited = explainedResultFor(HttpStatusCode.TooManyRequests, """{"detail":"Zwolnij"}""")
        assertIs<ApiError.RateLimited>(limited.error)
        assertEquals("Zwolnij", limited.detail)
        assertNull(explainedResultFor(HttpStatusCode.Conflict, "<html>x</html>").detail)
        assertNull(explainedResultFor(HttpStatusCode.Conflict, "").detail)
        assertEquals(200, explainedResultFor(HttpStatusCode.Conflict, """{"message":"${"x".repeat(900)}"}""").detail?.length)

        assertNull(resultFor(HttpStatusCode.Conflict, """{"message":"Za wcześnie"}""").detail)
        assertNull(resultFor(HttpStatusCode.TooManyRequests, """{"detail":"Zwolnij"}""").detail)
    }

    @Test
    fun anUnexpectedRedirectIsAServerErrorAndIsNeverFollowed() = runTest {
        val h = apiOver { respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://evil.example/steal")) }
        val error = assertIs<ApiResult.Err>(h.api.get("/x", deserializer = JsonObject.serializer())).error
        assertEquals(ApiError.Server(302), error)
        assertEquals(1, h.requests.size, "the Location is never fetched")
    }

    @Test
    fun anErrorWithoutAnyBodyOrJsonFieldsFallsBackToTheStatus() = runTest {
        assertEquals(ApiError.Validation("HTTP 400"), errorFor(HttpStatusCode.BadRequest, ""))
        assertEquals(ApiError.Validation("HTTP 418"), errorFor(HttpStatusCode.fromValue(418), """{"unrelated":true}"""))
    }

    @Test
    fun anOversizedDetailIsTruncatedBeforeItReachesTheError() = runTest {
        val long = "d".repeat(5_000)
        assertEquals(ApiError.Validation("d".repeat(200)), errorFor(HttpStatusCode.BadRequest, """{"detail":"$long"}"""))
        assertEquals(ApiError.Validation("d".repeat(200)), errorFor(HttpStatusCode.UnprocessableEntity, """{"message":"$long"}"""))
    }

    @Test
    fun anOversizedErrorBodyIsNeverParsed() = runTest {

        val padding = "x".repeat(1_100_000)
        val error = errorFor(HttpStatusCode.BadRequest, """{"detail":"BODY_MARKER","pad":"$padding"}""")
        assertEquals(ApiError.Validation("HTTP 400"), error)
    }

    @Test
    fun aDeclaredContentLengthOverTheCapMeansTheErrorBodyIsNotRead() = runTest {
        val h = apiOver {
            respond(
                """{"detail":"BODY_MARKER"}""",
                HttpStatusCode.BadRequest,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.ContentLength to listOf("5000000")),
            )
        }
        val error = assertIs<ApiResult.Err>(h.api.get("/x", deserializer = JsonObject.serializer())).error
        assertEquals(ApiError.Validation("HTTP 400"), error)
    }

    @Test
    fun aLargeButAcceptableErrorBodyIsStillParsed() = runTest {
        val padding = "x".repeat(900_000)
        assertEquals(ApiError.Validation("edge"), errorFor(HttpStatusCode.BadRequest, """{"detail":"edge","pad":"$padding"}"""))
    }

    @Test
    fun transportFailureIsNetworkNotThrown() = runTest {
        val h = apiOver { throw IOException("connection reset") }
        val error = assertIs<ApiResult.Err>(h.api.get("/x", deserializer = JsonObject.serializer())).error
        val network = assertIs<ApiError.Network>(error)
        assertIs<IOException>(network.cause)
    }

    @Test
    fun aPrintedNetworkErrorNeverShowsTheEngineMessage() = runTest {
        val h = apiOver { throw IOException("reset: https://api.hejto.pl/search?query=ENGINE_MESSAGE_MARKER Bearer FAKE_TOKEN") }
        val result = h.api.get("/x", deserializer = JsonObject.serializer())
        assertTrue("ENGINE_MESSAGE_MARKER" !in result.toString(), result.toString())
        assertTrue("FAKE_TOKEN" !in result.toString(), result.toString())
    }

    @Test
    fun anyOtherEngineExceptionIsNetworkToo() = runTest {
        val h = apiOver { throw IllegalStateException("engine broke") }
        assertIs<ApiError.Network>(assertIs<ApiResult.Err>(h.api.get("/x", deserializer = JsonObject.serializer())).error)
    }

    @Test
    fun aCancellationExceptionFromTheEngineWhileTheCallerIsActiveIsNetwork() = runTest {
        val h = apiOver { throw CancellationException("engine gave up") }
        assertIs<ApiError.Network>(assertIs<ApiResult.Err>(h.api.get("/x", deserializer = JsonObject.serializer())).error)
    }

    @Test
    fun theCallersOwnCancellationPropagatesInsteadOfBecomingANetworkError() = runTest {
        val entered = CompletableDeferred<Unit>()
        val h = apiOver {
            entered.complete(Unit)
            awaitCancellation()
        }
        var returned: ApiResult<JsonObject>? = null
        val job = launch { returned = h.api.get("/x", deserializer = JsonObject.serializer()) }
        entered.await()

        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertNull(returned, "a cancelled call returns nothing")
    }
}
