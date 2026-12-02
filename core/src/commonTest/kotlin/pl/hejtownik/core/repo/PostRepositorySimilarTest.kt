package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostRepositorySimilarTest {

    @Test
    fun decodesTheRecordedAnswerAndAsksTheSimilarPathWithoutAnyFilterByDefault() = runTest {
        val h = harnessReplaying("posts_similar.json")
        val result = HejtoPostRepository(h.api).similar("a-post")

        val posts = assertIs<ApiResult.Ok<List<pl.hejtownik.core.model.Post>>>(result).value
        assertEquals(3, posts.size)
        assertTrue(posts.all { it.slug.isNotBlank() })
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/posts/a-post/similar", request.url.encodedPath)
        assertEquals("", request.url.encodedQuery)
        assertNull(request.headers[HttpHeaders.Authorization], "a guest sends no bearer")
    }

    @Test
    fun theContentSwitchesAreSentAsOneOrZeroOnlyWhenGiven() = runTest {
        val h = harnessReplaying("posts_similar.json")
        HejtoPostRepository(h.api).similar("s", showNsfw = false, showControversial = true, showWarContent = false)
        assertEquals("showNsfw=0&showControversial=1&showWarContent=0", h.requests.single().url.encodedQuery)
    }

    @Test
    fun aBearerIsSentWhenThereIsOne() = runTest {
        val h = apiOver(loggedIn()) { fixture("posts_similar.json") }
        HejtoPostRepository(h.api).similar("s")
        assertEquals(BEARER, h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun phpEmptyShapesAreNoPostsNotAFailure() = runTest {
        for (body in listOf("""{"items":[]}""", """{"items":{}}""", "[]", "{}", """{"items":null}""")) {
            val h = apiOver { respond(body, HttpStatusCode.OK, jsonHeaders) }
            assertEquals(ApiResult.Ok(emptyList()), HejtoPostRepository(h.api).similar("s"), body)
        }
    }

    @Test
    fun aListKeyedByIntegersIsTheList() = runTest {
        val one = readFixtureItems().first()
        val h = apiOver { respond("""{"items":{"0":$one,"2":$one}}""", HttpStatusCode.OK, jsonHeaders) }
        val posts = assertIs<ApiResult.Ok<List<pl.hejtownik.core.model.Post>>>(HejtoPostRepository(h.api).similar("s")).value
        assertEquals(2, posts.size)
    }

    @Test
    fun errorsAreMappedLikeTheOtherRepositoryCalls() = runTest {
        for ((status, expected) in listOf(404 to ApiError.NotFound, 403 to ApiError.Forbidden)) {
            val h = apiOver { respond("", HttpStatusCode.fromValue(status)) }
            assertEquals(ApiResult.Err(expected), HejtoPostRepository(h.api).similar("s"), "$status")
        }
        val h = apiOver { respond("", HttpStatusCode.InternalServerError) }
        assertIs<ApiError.Server>(assertIs<ApiResult.Err>(HejtoPostRepository(h.api).similar("s")).error)
    }

    @Test
    fun aBlankSlugIsRejectedWithoutARequestAndAnUnreadablePostIsADecodingError() = runTest {
        val h = harnessReplaying("posts_similar.json")
        assertEquals(PATH_REJECTED, HejtoPostRepository(h.api).similar(" "))
        assertTrue(h.requests.isEmpty())
        val bad = apiOver { respond("""{"items":[{"slug":5}]}""", HttpStatusCode.OK, jsonHeaders) }
        assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(HejtoPostRepository(bad.api).similar("s")).error)
    }

    private fun readFixtureItems(): List<String> {
        val root = kotlinx.serialization.json.Json.parseToJsonElement(pl.hejtownik.core.testing.readFixture("posts_similar.json"))
        return (root as kotlinx.serialization.json.JsonObject)["items"]!!.let { (it as kotlinx.serialization.json.JsonArray).map(Any::toString) }
    }
}
