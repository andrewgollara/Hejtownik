package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HejtoApiUploadTest {

    @Serializable
    data class Uploaded(val uuid: String)

    private val png = UploadPart(
        fieldName = "image",
        filename = "photo.png",
        contentType = ContentType.Image.PNG,
        bytes = "PNG-BYTES-0123456789".encodeToByteArray(),
    )

    private suspend fun HttpRequestData.multipart(): String = body.toByteArray().decodeToString()

    private fun created(uuid: String = "u1") = """{"uuid":"$uuid"}"""

    @Test
    fun sendsAMultipartPostWithTheFilePartTheQueryAndTheBearer() = runTest {
        val h = apiOver(FakeTokenSource("TOKEN")) { respond(created(), HttpStatusCode.Created, jsonHeaders) }

        val result = h.api.upload("/uploads", listOf("target" to "post", "source" to "file"), png, deserializer = Uploaded.serializer())

        assertEquals(ApiResult.Ok(Uploaded("u1")), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/uploads", request.url.encodedPath)
        assertEquals("target=post&source=file", request.url.encodedQuery)
        assertEquals("Bearer TOKEN", request.headers[HttpHeaders.Authorization])
        val contentType = assertNotNull(request.body.contentType)
        assertEquals(ContentType.MultiPart.FormData, contentType.withoutParameters())
        assertTrue(contentType.parameter("boundary").orEmpty().isNotBlank(), "a boundary is declared")
        val text = request.multipart()
        assertTrue("name=\"image\"" in text, text)
        assertTrue("filename=\"photo.png\"" in text, text)
        assertTrue("Content-Type: image/png" in text, text)
        assertTrue("PNG-BYTES-0123456789" in text, text)
    }

    @Test
    fun theHonestHeadersAreStillSent() = runTest {
        val h = apiOver(FakeTokenSource("TOKEN")) { respond(created(), HttpStatusCode.Created, jsonHeaders) }
        h.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())
        val request = h.requests.single()
        assertEquals(TEST_UA, request.headers[HttpHeaders.UserAgent])
        assertEquals("application/json", request.headers[HttpHeaders.Accept])
        assertEquals("pl-PL", request.headers[HttpHeaders.AcceptLanguage])
    }

    @Test
    fun anUploadNeedsALoginAndSendsNothingWithoutOne() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { respond(created(), HttpStatusCode.Created, jsonHeaders) }
        val result = h.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun aRejectedTokenIsRefreshedAndTheWholeFileIsSentAgain() = runTest {
        val tokens = FakeTokenSource("OLD", RefreshOutcome.Refreshed("NEW"))
        var calls = 0
        val h = apiOver(tokens) { if (calls++ == 0) respond("", HttpStatusCode.Unauthorized) else respond(created("u2"), HttpStatusCode.Created, jsonHeaders) }

        val result = h.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())

        assertEquals(ApiResult.Ok(Uploaded("u2")), result)
        assertEquals(2, h.requests.size)
        assertEquals("Bearer OLD", h.requests[0].headers[HttpHeaders.Authorization])
        assertEquals("Bearer NEW", h.requests[1].headers[HttpHeaders.Authorization])
        for (request in h.requests) {
            assertTrue("PNG-BYTES-0123456789" in request.multipart(), "attempt carries the whole file")
        }
    }

    private val unusableTokens = listOf("FAKE\r\nX-Injected: 1", "FAKE\nTOKEN", "FAKE\u0000TOKEN", "FAKE\tTOKEN", "FAKE\u007FTOKEN")

    @Test
    fun anUnusableTokenFailsARequiredUploadTypedWithoutARequest() = runTest {
        for (bad in unusableTokens) {
            val h = apiOver(FakeTokenSource(token = bad)) { respond(created(), HttpStatusCode.Created, jsonHeaders) }

            val result = h.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())

            assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
            assertEquals(0, h.requests.size, "nothing is sent with a token that cannot go into a header")
        }
    }

    @Test
    fun aRequiredUploadWhoseRenewalFailsSurfacesTheFailureAndNeverGoesAnonymous() = runTest {
        val tokens = FakeTokenSource("OLD", RefreshOutcome.Failed(LoginError.InvalidCredentials))
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }

        val result = h.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())

        assertEquals(ApiResult.Err(ApiError.LoginFailed(LoginError.InvalidCredentials)), result)
        assertEquals(1, h.requests.size, "a Required upload is never silently downgraded")
    }

    @Test
    fun anUnusableReplacementTokenFailsARequiredUploadAfterOneRequest() = runTest {
        val tokens = FakeTokenSource("OLD", RefreshOutcome.Refreshed("FAKE\r\nTOKEN"))
        val h = apiOver(tokens) { respond("", HttpStatusCode.Unauthorized) }

        val result = h.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())

        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(1, h.requests.size)
    }

    @Test
    fun anIfAvailableUploadRetriesAnonymouslyWithTheWholeFileWhenTheSessionIsGone() = runTest {
        val tokens = FakeTokenSource("OLD", RefreshOutcome.LoggedOut)
        val h = apiOver(tokens) { request ->
            if (request.headers[HttpHeaders.Authorization] != null) respond("", HttpStatusCode.Unauthorized) else respond(created("anon"), HttpStatusCode.Created, jsonHeaders)
        }

        val result = h.api.upload("/uploads", part = png, authMode = AuthMode.IfAvailable, deserializer = Uploaded.serializer())

        assertEquals(ApiResult.Ok(Uploaded("anon")), result)
        assertEquals(2, h.requests.size, "exactly one retry")
        assertNull(h.requests[1].headers[HttpHeaders.Authorization], "the retry is anonymous")
        assertTrue("PNG-BYTES-0123456789" in h.requests[1].multipart(), "the retry carries the whole file")
    }

    @Test
    fun anIfAvailableUploadWithAnUnusableTokenGoesOutAnonymously() = runTest {
        val h = apiOver(FakeTokenSource(token = "FAKE\r\nTOKEN")) { respond(created(), HttpStatusCode.Created, jsonHeaders) }

        assertIs<ApiResult.Ok<Uploaded>>(h.api.upload("/uploads", part = png, authMode = AuthMode.IfAvailable, deserializer = Uploaded.serializer()))

        assertNull(h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun aRateLimitedUploadIsRetriedWithTheWholeFile() = runTest {
        var calls = 0
        val h = apiOver(FakeTokenSource("T")) {
            if (calls++ == 0) respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1")) else respond(created(), HttpStatusCode.Created, jsonHeaders)
        }
        assertIs<ApiResult.Ok<Uploaded>>(h.api.upload("/uploads", part = png, deserializer = Uploaded.serializer()))
        assertEquals(2, h.requests.size)
        assertTrue("PNG-BYTES-0123456789" in h.requests[1].multipart())
    }

    @Test
    fun uploadsGetALongerRequestTimeoutThanOrdinaryCalls() = runTest {
        val h = apiOver(FakeTokenSource("T")) { respond(created(), HttpStatusCode.Created, jsonHeaders) }
        h.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())
        h.api.call(HttpMethod.Post, "/posts/x/likes", deserializer = Uploaded.serializer())

        val upload = assertNotNull(h.requests[0].getCapabilityOrNull(HttpTimeoutCapability))
        val ordinary = assertNotNull(h.requests[1].getCapabilityOrNull(HttpTimeoutCapability))
        assertEquals(30_000L, ordinary.requestTimeoutMillis, "ordinary calls keep the client-wide timeout")
        assertTrue((upload.requestTimeoutMillis ?: 0L) >= 60_000L, "upload request timeout ${upload.requestTimeoutMillis}")
        assertTrue((upload.socketTimeoutMillis ?: 0L) >= 60_000L, "upload socket timeout ${upload.socketTimeoutMillis}")
    }

    @Test
    fun aHostileFilenameCannotInjectPartHeadersOrParameters() = runTest {
        val hostile = UploadPart("image", "a\"; filename=\"evil.php\r\nX-Injected: 1/../é ", ContentType.Image.JPEG, "x".encodeToByteArray())
        val h = apiOver(FakeTokenSource("T")) { respond(created(), HttpStatusCode.Created, jsonHeaders) }

        h.api.upload("/uploads", part = hostile, deserializer = Uploaded.serializer())

        val text = h.requests.single().multipart()
        assertEquals(1, Regex("filename=").findAll(text).count(), text)
        assertTrue(text.lines().none { it.startsWith("X-Injected") }, "no injected header line: $text")
        val name = assertNotNull(Regex("filename=\"([A-Za-z0-9._-]+)\"").find(text), text).groupValues[1]
        assertTrue(".." !in name && !name.startsWith("."), "no dot segments in the name: $name")
    }

    @Test
    fun aBlankFilenameGetsAPlaceholder() = runTest {
        val h = apiOver(FakeTokenSource("T")) { respond(created(), HttpStatusCode.Created, jsonHeaders) }
        h.api.upload("/uploads", part = UploadPart("image", "  ", ContentType.Image.PNG, ByteArray(1)), deserializer = Uploaded.serializer())
        assertTrue("filename=\"upload\"" in h.requests.single().multipart())
    }

    @Test
    fun anUnsafePathIsRejectedBeforeAnythingIsSent() = runTest {
        val h = apiOver(FakeTokenSource("T")) { respond(created(), HttpStatusCode.Created, jsonHeaders) }
        val result = h.api.upload("//evil.example/uploads", part = png, deserializer = Uploaded.serializer())
        assertEquals(ApiResult.Err(ApiError.Validation("request path rejected")), result)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun theTokenNeverLeavesTheApiHostEvenForAnUpload() = runTest {
        val h = apiOver(FakeTokenSource("T"), baseUrl = "https://example.org") { respond(created(), HttpStatusCode.Created, jsonHeaders) }
        val required = h.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())
        assertEquals(ApiResult.Err(ApiError.Unauthorized), required)
        assertEquals(0, h.requests.size, "a Required call on another host never goes out")

        val none = h.api.upload("/uploads", part = png, authMode = AuthMode.None, deserializer = Uploaded.serializer())
        assertIs<ApiResult.Ok<Uploaded>>(none)
        assertNull(h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun serverErrorsMapLikeEverywhereElse() = runTest {
        val bad = apiOver(FakeTokenSource("T")) { respond(readFixture("error_400_rfc7807.json"), HttpStatusCode.BadRequest, jsonHeaders) }
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(bad.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())).error)

        val tooBig = apiOver(FakeTokenSource("T")) { respond("", HttpStatusCode.PayloadTooLarge) }
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(tooBig.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())).error)

        val notJson = apiOver(FakeTokenSource("T")) { respond("<html>", HttpStatusCode.Created, jsonHeaders) }
        assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(notJson.api.upload("/uploads", part = png, deserializer = Uploaded.serializer())).error)
    }
}
