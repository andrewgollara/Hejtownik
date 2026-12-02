package pl.hejtownik.core.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.seconds

class ApiErrorMappingTest {

    private val rfc7807 = ErrorBody(title = "An error occurred", detail = "Bad Request", status = 400)
    private val message = ErrorBody(title = null, detail = "Nie znaleziono", status = null)

    @Test fun unauthorized() = assertEquals(ApiError.Unauthorized, apiErrorFor(401, null, null))
    @Test fun forbidden() = assertEquals(ApiError.Forbidden, apiErrorFor(403, message, null))
    @Test fun notFound() = assertEquals(ApiError.NotFound, apiErrorFor(404, message, null))
    @Test fun conflict() = assertEquals(ApiError.Conflict, apiErrorFor(409, null, null))
    @Test fun locked() = assertEquals(ApiError.Locked, apiErrorFor(423, null, null))
    @Test fun rateLimitedKeepsRetryAfter() = assertEquals(ApiError.RateLimited(7.seconds), apiErrorFor(429, null, 7.seconds))
    @Test fun rateLimitedWithoutHint() = assertEquals(ApiError.RateLimited(null), apiErrorFor(429, null, null))
    @Test fun validationUsesDetail() = assertEquals(ApiError.Validation("Bad Request"), apiErrorFor(400, rfc7807, null))
    @Test fun validationUsesMessageWhenNoDetail() = assertEquals(ApiError.Validation("Nie znaleziono"), apiErrorFor(422, message, null))
    @Test fun validationUsesTitleWhenNoDetailOrMessage() = assertEquals(ApiError.Validation("Only title"), apiErrorFor(422, ErrorBody("Only title", null, 422), null))
    @Test fun validationCarriesTheFieldErrors() =
        assertEquals(
            ApiError.Validation("Bad", mapOf("community" to listOf("x"))),
            apiErrorFor(422, ErrorBody(null, "Bad", 422, mapOf("community" to listOf("x"))), null),
        )
    @Test fun validationFallsBackToStatus() = assertEquals(ApiError.Validation("HTTP 418"), apiErrorFor(418, null, null))
    @Test fun serverErrors() {
        assertEquals(ApiError.Server(500), apiErrorFor(500, null, null))
        assertEquals(ApiError.Server(502), apiErrorFor(502, null, null))
        assertEquals(ApiError.Server(503), apiErrorFor(503, rfc7807, null))
    }
    @Test fun unexpectedRedirectIsServer() = assertEquals(ApiError.Server(302), apiErrorFor(302, null, null))

    @Test
    fun networkErrorNamesOnlyTheExceptionClassWhenPrinted() {

        val error = ApiError.Network(IllegalStateException("GET https://api.hejto.pl/search?q=FAKE_QUERY timed out"))
        val printed = error.toString()
        assertEquals("Network(cause=IllegalStateException)", printed)
        assertFalse("FAKE_QUERY" in printed || "hejto" in printed, printed)
    }
}
