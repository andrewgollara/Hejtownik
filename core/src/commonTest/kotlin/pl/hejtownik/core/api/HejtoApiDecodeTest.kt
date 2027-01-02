package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HejtoApiDecodeTest {

    @Serializable
    data class Slugged(val slug: String)

    @Test
    fun recordedPostsPageDecodesThroughGetPage() = runTest {
        val h = apiOver { respond(readFixture("posts_page1_limit3.json"), HttpStatusCode.OK, jsonHeaders) }
        val result = h.api.getPage("/posts", query = listOf("limit" to "3"), itemDeserializer = Slugged.serializer())
        val page = assertIs<ApiResult.Ok<Page<Slugged>>>(result).value
        assertEquals(3, page.items.size)
        assertTrue(page.items.all { it.slug.isNotBlank() })
    }

    @Test
    fun recordedSinglePostsDecodeAsJsonObjects() = runTest {
        for (type in listOf("discussion", "article", "link")) {
            val h = apiOver { respond(readFixture("post_$type.json"), HttpStatusCode.OK, jsonHeaders) }
            val post = assertIs<ApiResult.Ok<Slugged>>(h.api.get("/posts/whatever", deserializer = Slugged.serializer())).value
            assertTrue(post.slug.isNotBlank(), type)
        }
    }

    @Test
    fun reifiedHelpersDecodeTheSameWay() = runTest {
        val h = apiOver { respond("""{"slug":"abc"}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(Slugged("abc")), h.api.getAs<Slugged>("/posts/abc"))
        assertEquals(ApiResult.Ok(Slugged("abc")), h.api.callAs<Slugged>(HttpMethod.Get, "/posts/abc", authMode = AuthMode.None))
    }

    @Test
    fun malformedSuccessBodyIsDecodingError() = runTest {
        val h = apiOver { respond("<html>maintenance</html>", HttpStatusCode.OK, jsonHeaders) }
        val result = h.api.get("/posts/abc", deserializer = Slugged.serializer())
        val error = assertIs<ApiResult.Err>(result).error
        val decoding = assertIs<ApiError.Decoding>(error)
        assertEquals("/posts/abc", decoding.path)
        assertTrue(decoding.detail.isNotBlank())
    }

    @Test
    fun theDecodingDetailNeverQuotesTheBody() = runTest {
        val h = apiOver { respond("""<html>BODY_MARKER_9c1</html>""", HttpStatusCode.OK, jsonHeaders) }
        val decoding = assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(h.api.get("/posts/abc", deserializer = Slugged.serializer())).error)
        assertTrue("BODY_MARKER_9c1" !in decoding.detail, decoding.detail)
        assertTrue(decoding.detail.length <= 200, "detail is bounded")
    }

    @Test
    fun emptySuccessBodyForATypedCallIsDecodingError() = runTest {
        val h = apiOver { respond("", HttpStatusCode.OK, jsonHeaders) }
        val error = assertIs<ApiResult.Err>(h.api.get("/posts/abc", deserializer = Slugged.serializer())).error
        assertIs<ApiError.Decoding>(error)
    }

    @Test
    fun missingRequiredFieldIsDecodingError() = runTest {
        val h = apiOver { respond("""{"title":"no slug"}""", HttpStatusCode.OK, jsonHeaders) }
        val error = assertIs<ApiResult.Err>(h.api.get("/posts/abc", deserializer = Slugged.serializer())).error
        assertIs<ApiError.Decoding>(error)
    }

    @Test
    fun noContentCallIgnoresTheBody() = runTest {
        val noContent = apiOver { respond("", HttpStatusCode.NoContent) }
        assertEquals(ApiResult.Ok(Unit), noContent.api.callNoContent(HttpMethod.Delete, "/posts/abc/likes", authMode = AuthMode.None))

        val withBody = apiOver { respond("""{"ignored":true}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(Unit), withBody.api.callNoContent(HttpMethod.Post, "/posts/abc/likes", authMode = AuthMode.None))
    }

    @Test
    fun noContentCallDoesNotCareHowBigTheIgnoredBodyIs() = runTest {
        val huge = apiOver { respond("x".repeat(2_000_000), HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(Unit), huge.api.callNoContent(HttpMethod.Post, "/posts/abc/likes", authMode = AuthMode.None))
    }

    @Test
    fun rawJsonObjectAlwaysDecodes() = runTest {
        val h = apiOver { respond("""{"anything":[1,2,3]}""", HttpStatusCode.OK, jsonHeaders) }
        assertIs<ApiResult.Ok<JsonObject>>(h.api.get("/x", deserializer = JsonObject.serializer()))
    }

    @Test
    fun oversizedSuccessBodyIsADecodingErrorAndIsNeverParsed() = runTest {

        val padding = "x".repeat(1_100_000)
        val h = apiOver { respond("""{"slug":"BODY_MARKER","pad":"$padding"}""", HttpStatusCode.OK, jsonHeaders) }
        val decoding = assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(h.api.get("/posts/abc", deserializer = Slugged.serializer())).error)
        assertEquals("/posts/abc", decoding.path)
        assertTrue("too large" in decoding.detail, decoding.detail)
        assertTrue("BODY_MARKER" !in decoding.detail)
    }

    @Test
    fun aDeclaredContentLengthOverTheCapIsRefusedWithoutReadingTheBody() = runTest {
        val h = apiOver { respond("""{"slug":"BODY_MARKER"}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.ContentLength to listOf("5000000"))) }
        val decoding = assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(h.api.get("/posts/abc", deserializer = Slugged.serializer())).error)
        assertTrue("too large" in decoding.detail, decoding.detail)
    }

    @Test
    fun aLargeButAcceptableSuccessBodyIsStillDecoded() = runTest {
        val padding = "x".repeat(900_000)
        val h = apiOver { respond("""{"slug":"abc","pad":"$padding"}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(Slugged("abc")), h.api.get("/posts/abc", deserializer = Slugged.serializer()))
    }

    @Test
    fun aBodyNestedTooDeepIsADecodingErrorInsteadOfAStackOverflow() = runTest {
        val depth = 50_000
        val body = """{"slug":"abc","pad":""" + "[".repeat(depth) + "]".repeat(depth) + "}"
        val h = apiOver { respond(body, HttpStatusCode.OK, jsonHeaders) }
        val error = assertIs<ApiResult.Err>(h.api.get("/posts/abc", deserializer = Slugged.serializer())).error
        assertIs<ApiError.Decoding>(error)
        assertTrue("nested" in error.detail, error.detail)
    }

    @Test
    fun bracketsInsideStringsAndOrdinaryNestingAreFine() = runTest {
        val body = """{"slug":"abc","pad":"${"[".repeat(1000)}","deep":${"[".repeat(100)}${"]".repeat(100)}}"""
        val h = apiOver { respond(body, HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(Slugged("abc")), h.api.get("/posts/abc", deserializer = Slugged.serializer()))
    }
}
