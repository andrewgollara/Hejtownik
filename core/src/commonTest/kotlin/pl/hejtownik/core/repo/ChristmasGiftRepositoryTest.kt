package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.ChristmasGiftApplicationType
import pl.hejtownik.core.model.GiftCarrier
import pl.hejtownik.core.model.GiftCountry
import pl.hejtownik.core.model.GiftShipmentProblem
import pl.hejtownik.core.model.validateTrackingNumber
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChristmasGiftRepositoryTest {

    private fun application(regulations: Boolean = true, personal: Boolean = true, content: String = "Lubie koty") =
        ChristmasGiftApplicationType(GiftCountry.Poland, content, null, "600100200", "WAW01M", false, regulations, personal)

    private fun repo(status: HttpStatusCode, body: String = "") =
        apiOver(loggedIn()) { respond(body, status, jsonHeaders) }.let { it to HejtoChristmasGiftRepository(it.api) }

    @Test
    fun getReadsAnOpenEditionLeniently() = runTest {
        val (_, repo) = repo(HttpStatusCode.OK, """{"open":true,"may_apply":true,"surprise":{"x":1}}""")
        val status = (repo.get() as ApiResult.Ok).value
        assertEquals(true, status.open)
        assertNull(status.application)
        assertTrue(status.worthOffering)
    }

    @Test
    fun getWithAnApplicationIsOfferedEvenWhenClosed() = runTest {
        val (_, repo) = repo(HttpStatusCode.OK, """{"open":false,"application":{"country":"pl","phone":"123","drawn":true}}""")
        val status = (repo.get() as ApiResult.Ok).value
        assertTrue(status.worthOffering)
        assertEquals(true, status.application?.drawn)
        assertFalse("123" in status.application.toString())
    }

    @Test
    fun anUnknownOrEmptyAnswerOffersNothing() = runTest {
        for (body in listOf("", "[]", "\"x\"", "{}", """{"open":"yes"}""")) {
            val (_, repo) = repo(HttpStatusCode.OK, body)
            val status = (repo.get() as ApiResult.Ok).value
            assertFalse(status.worthOffering, body)
        }
    }

    @Test
    fun closedForThisAccountIsNotOffered() = runTest {
        val (_, repo) = repo(HttpStatusCode.OK, """{"open":true,"may_apply":false}""")
        assertFalse((repo.get() as ApiResult.Ok).value.worthOffering)
    }

    @Test
    fun getErrorsAreTyped() = runTest {
        assertEquals(ApiError.Forbidden, (repo(HttpStatusCode.Forbidden).second.get() as ApiResult.Err).error)
        assertEquals(ApiError.NotFound, (repo(HttpStatusCode.NotFound).second.get() as ApiResult.Err).error)
    }

    @Test
    fun applySendsTheDocumentedBodyAndAnswersNoContent() = runTest {
        val (h, repo) = repo(HttpStatusCode.NoContent)
        assertIs<ApiResult.Ok<Unit>>(repo.apply(application()))
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/christmas-gift/application", request.url.encodedPath)
        val body = request.bodyJson().jsonObject
        assertEquals("pl", body.getValue("country").jsonPrimitive.content)
        assertEquals("true", body.getValue("regulations_consent").jsonPrimitive.content)
        assertEquals("true", body.getValue("processing_personal_data_consent").jsonPrimitive.content)
        assertEquals("WAW01M", body.getValue("pickup_point").jsonPrimitive.content)
        assertFalse("gender" in body)
    }

    @Test
    fun anIncompleteApplicationSendsNothing() = runTest {
        val (h, repo) = repo(HttpStatusCode.NoContent)
        for (a in listOf(application(regulations = false), application(personal = false), application(content = " "))) {
            assertIs<ApiError.Validation>((repo.apply(a) as ApiResult.Err).error)
        }
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun applyMapsTheDocumentedErrors() = runTest {
        assertEquals(ApiError.Forbidden, (repo(HttpStatusCode.Forbidden).second.apply(application()) as ApiResult.Err).error)
        assertIs<ApiError.Validation>((repo(HttpStatusCode.BadRequest, """{"detail":"x"}""").second.apply(application()) as ApiResult.Err).error)
    }

    @Test
    fun withdrawIsADeleteAndMapsTheErrors() = runTest {
        val (h, repo) = repo(HttpStatusCode.NoContent)
        assertIs<ApiResult.Ok<Unit>>(repo.withdraw())
        assertEquals(HttpMethod.Delete, h.requests.single().method)
        assertEquals(ApiError.NotFound, (repo(HttpStatusCode.NotFound).second.withdraw() as ApiResult.Err).error)
        assertIs<ApiError.Validation>((repo(HttpStatusCode.BadRequest, """{"detail":"drawn"}""").second.withdraw() as ApiResult.Err).error)
    }

    @Test
    fun registerShipmentValidatesInPostLocallyAndPuts() = runTest {
        val (h, repo) = repo(HttpStatusCode.NoContent)
        assertIs<ApiError.Validation>((repo.registerShipment(GiftCarrier.InPost, "123") as ApiResult.Err).error)
        assertTrue(h.requests.isEmpty())
        assertIs<ApiResult.Ok<Unit>>(repo.registerShipment(GiftCarrier.InPost, "1234 5678 9012 3456 7890 1234"))
        val request = h.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("/christmas-gift/application/shipment", request.url.encodedPath)
        val body = request.bodyJson().jsonObject
        assertEquals("inpost", body.getValue("carrier").jsonPrimitive.content)
        assertEquals("123456789012345678901234", body.getValue("tracking_number").jsonPrimitive.content)
    }

    @Test
    fun trackingRules() {
        assertEquals(GiftShipmentProblem.TrackingNumberMissing, validateTrackingNumber(GiftCarrier.Other, " ").problem)
        assertEquals(GiftShipmentProblem.InPostNeeds24Digits, validateTrackingNumber(GiftCarrier.InPost, "12345678901234567890123x").problem)
        assertNotNull(validateTrackingNumber(GiftCarrier.Other, "RR123CN").number)
    }

    @Test
    fun applicationNeverPrintsPersonalData() {
        val text = application().toString()
        assertFalse("600100200" in text || "WAW01M" in text || "koty" in text)
    }
}
