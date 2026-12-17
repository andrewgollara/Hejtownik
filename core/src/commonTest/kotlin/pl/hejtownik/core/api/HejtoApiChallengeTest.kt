package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class HejtoApiChallengeTest {

    private suspend fun answer(status: HttpStatusCode, body: String, detect: Boolean): ApiError {
        val h = apiOver { respond(body, status, jsonHeaders) }
        return assertIs<ApiResult.Err>(h.api.get("/x", deserializer = JsonObject.serializer(), detectChallenge = detect)).error
    }

    @Test
    fun aNonJsonAnswerIsAChallengeOnlyWhenAskedFor() = runTest {
        for (status in listOf(HttpStatusCode.Forbidden, HttpStatusCode.ServiceUnavailable, HttpStatusCode.BadGateway, HttpStatusCode.OK)) {
            assertEquals(ApiError.Challenge, answer(status, "<html>Just a moment</html>", detect = true), "$status")
        }
        assertEquals(ApiError.Challenge, answer(HttpStatusCode.OK, "plain words", detect = true))
    }

    @Test
    fun aPlainGatewayErrorPageIsAServerErrorNotAChallenge() = runTest {
        for (status in listOf(HttpStatusCode.BadGateway, HttpStatusCode.ServiceUnavailable, HttpStatusCode.GatewayTimeout)) {
            val page = "<html><head><title>${status.value} ${status.description}</title></head><body><center>nginx</center></body></html>"
            assertEquals(ApiError.Server(status.value), answer(status, page, detect = true), "$status")
        }
        assertEquals(ApiError.Challenge, answer(HttpStatusCode.ServiceUnavailable, "<html>Attention Required! | Cloudflare</html>", detect = true))
    }

    @Test
    fun withoutTheFlagNothingChangesForEveryoneElse() = runTest {
        assertEquals(ApiError.Forbidden, answer(HttpStatusCode.Forbidden, "<html>x</html>", detect = false))
        assertEquals(ApiError.Server(502), answer(HttpStatusCode.BadGateway, "<html>x</html>", detect = false))
        assertIs<ApiError.Decoding>(answer(HttpStatusCode.OK, "<html>x</html>", detect = false))
    }

    @Test
    fun aNormalJsonErrorOrAnEmptyOneIsNotAChallenge() = runTest {
        assertEquals(ApiError.Forbidden, answer(HttpStatusCode.Forbidden, """{"message":"Brak dostępu"}""", detect = true))
        assertEquals(ApiError.Forbidden, answer(HttpStatusCode.Forbidden, "", detect = true))
        assertEquals(ApiError.NotFound, answer(HttpStatusCode.NotFound, """{"message":"Nie znaleziono"}""", detect = true))
        assertEquals(ApiError.Server(500), answer(HttpStatusCode.InternalServerError, """{"title":"x"}""", detect = true))
        assertEquals(ApiError.Server(500), answer(HttpStatusCode.InternalServerError, "", detect = true))
    }

    @Test
    fun aJsonSuccessStillDecodes() = runTest {
        val h = apiOver { respond("""{"a":1}""", HttpStatusCode.OK, jsonHeaders) }
        assertIs<ApiResult.Ok<JsonObject>>(h.api.get("/x", deserializer = JsonObject.serializer(), detectChallenge = true))
    }
}
