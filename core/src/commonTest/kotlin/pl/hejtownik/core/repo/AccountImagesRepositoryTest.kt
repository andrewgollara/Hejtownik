package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AccountImagesRepositoryTest {

    private val uploadResponse = """{"uuid":"11111111-2222-3333-4444-555555555555","type":"image"}"""

    @Test
    fun eachPictureKindHasItsOwnUploadTarget() = runTest {
        val expected = mapOf(
            UploadTarget.UserAvatar to "user_avatar",
            UploadTarget.UserBackground to "user_background",
            UploadTarget.UserUserbar to "user_userbar",
        )
        for ((target, wire) in expected) {
            val h = apiOver(loggedIn()) { respond(uploadResponse, HttpStatusCode.Created, jsonHeaders) }
            HejtoPostRepository(h.api).uploadImage(ByteArray(3) { 1 }, "a.png", "image/png", target)
            assertEquals(wire, h.requests.single().url.parameters["target"], target.name)
        }
    }

    @Test
    fun aChangeSendsAPutWithOnlyTheKeyOfThatPicture() = runTest {
        val keys = mapOf(
            AccountImageSlot.Avatar to "avatar",
            AccountImageSlot.Background to "background",
            AccountImageSlot.Userbar to "userbar",
        )
        for ((slot, key) in keys) {
            val h = apiOver(loggedIn()) { noContent() }

            val result = HejtoAccountImagesRepository(h.api).change(slot, "uuid-1")

            assertEquals(ApiResult.Ok(Unit), result, slot.name)
            val request = h.requests.single()
            assertEquals(HttpMethod.Put, request.method, slot.name)
            assertEquals("/account/images", request.url.encodedPath)
            assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
            assertEquals(ContentType.Application.Json, request.body.contentType?.withoutParameters())
            assertEquals(JsonObject(mapOf(key to JsonPrimitive("uuid-1"))), request.bodyJson(), "${slot.name} sends exactly its own key")
        }
    }

    @Test
    fun aBlankUuidIsRefusedBeforeAnythingIsSent() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        val result = HejtoAccountImagesRepository(h.api).change(AccountImageSlot.Avatar, "   ")
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(result).error)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun withoutALoginItIsUnauthorizedAndSendsNothing() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { noContent() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoAccountImagesRepository(h.api).change(AccountImageSlot.Avatar, "u"))
        assertEquals(0, h.requests.size)
    }

    @Test
    fun theFailuresAreTypedErrors() = runTest {
        val statuses = mapOf(
            HttpStatusCode.TooManyRequests to ApiError.RateLimited(null),
            HttpStatusCode.Forbidden to ApiError.Forbidden,
            HttpStatusCode.BadGateway to ApiError.Server(502),
        )
        for ((status, expected) in statuses) {
            val h = apiOver(loggedIn()) { respond("", status, headersOf(HttpHeaders.RetryAfter, "3600")) }
            val error = assertIs<ApiResult.Err>(HejtoAccountImagesRepository(h.api).change(AccountImageSlot.Background, "u")).error
            assertEquals(expected::class, error::class, status.toString())
        }
    }

    @Test
    fun aBadRequestCarriesTheTextOfTheServer() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"detail":"Obraz jest za duzy"}""", HttpStatusCode.BadRequest, jsonHeaders) }
        val error = assertIs<ApiResult.Err>(HejtoAccountImagesRepository(h.api).change(AccountImageSlot.Userbar, "u")).error
        val validation = assertIs<ApiError.Validation>(error)
        assertTrue(validation.detail.isNotBlank())
    }
}
