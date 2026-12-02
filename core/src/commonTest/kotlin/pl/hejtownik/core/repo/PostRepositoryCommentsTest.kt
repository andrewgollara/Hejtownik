package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostRepositoryCommentsTest {

    @Test
    fun commentsDecodeTheRecordedPageAndAskForTheSlugsCommentList() = runTest {
        val h = harnessReplaying("comments_page1_limit3.json")
        val result = HejtoPostRepository(h.api).comments("some-slug-1")

        val page: Page<Comment> = assertIs<ApiResult.Ok<Page<Comment>>>(result).value
        assertTrue(page.items.isNotEmpty())
        assertTrue(page.items.all { it.uuid.isNotBlank() && it.author.username.isNotBlank() })
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/posts/some-slug-1/comments", request.url.encodedPath)
    }

    @Test
    fun theDefaultOrderIsOldestFirstWithTwentyPerPage() = runTest {
        val h = harnessReplaying("comments_page1_limit3.json")
        HejtoPostRepository(h.api).comments("s")
        assertEquals("orderBy=c.createdAt&orderDir=asc&page=1&limit=20", h.requests.single().url.encodedQuery)
    }

    @Test
    fun everyCommentOrderMapsToItsOrderByAndDirection() = runTest {
        val expected = mapOf(
            CommentOrder.Oldest to ("c.createdAt" to "asc"),
            CommentOrder.Newest to ("c.createdAt" to "desc"),
            CommentOrder.MostLiked to ("c.numLikes" to "desc"),
        )
        assertEquals(CommentOrder.entries.toSet(), expected.keys, "a new CommentOrder needs a mapping and a test")
        for ((order, mapping) in expected) {
            val h = harnessReplaying("comments_page1_limit3.json")
            HejtoPostRepository(h.api).comments("s", order = order)
            assertEquals("orderBy=${mapping.first}&orderDir=${mapping.second}&page=1&limit=20", h.requests.single().url.encodedQuery, "$order")
        }
    }

    @Test
    fun pageAndPageSizeBecomePageAndLimitAndNeverDropBelowOne() = runTest {
        val h = harnessReplaying("comments_page1_limit3.json")
        val repo = HejtoPostRepository(h.api)
        repo.comments("s", page = 4, pageSize = 50)
        repo.comments("s", page = 0, pageSize = 0)
        assertEquals("4", h.requests[0].url.parameters["page"])
        assertEquals("50", h.requests[0].url.parameters["limit"])
        assertEquals("1", h.requests[1].url.parameters["page"])
        assertEquals("1", h.requests[1].url.parameters["limit"])
    }

    @Test
    fun theSlugIsPercentEncodedAndABlankOneNeverReachesTheWire() = runTest {
        val h = harnessReplaying("comments_page1_limit3.json")
        val repo = HejtoPostRepository(h.api)
        repo.comments("a/b c")
        assertEquals("/posts/a%2Fb%20c/comments", h.requests.single().url.encodedPath)

        assertEquals(ApiError.Validation("request path rejected"), assertIs<ApiResult.Err>(repo.comments("")).error)
        assertEquals(1, h.requests.size)
    }

    @Test
    fun repliesComeBackNestedInsideTheirThread() = runTest {
        val body = """
            {"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":[
              {"uuid":"c1","content":"top","post_slug":"s","author":{"username":"a"},"created_at":"2026-09-29T07:00:00+02:00",
               "replies":[{"uuid":"c2","content":"reply","post_slug":"s","author":{"username":"b"},
                           "created_at":"2026-09-29T08:00:00+02:00","parent":{"uuid":"c1"}}]}]}}
        """.trimIndent()
        val h = apiOver { respond(body, HttpStatusCode.OK, jsonHeaders) }

        val page = assertIs<ApiResult.Ok<Page<Comment>>>(HejtoPostRepository(h.api).comments("s")).value

        val thread = page.items.single()
        assertNull(thread.parent)
        assertEquals("c1", thread.replies.single().parent)
        assertEquals("c2", thread.replies.single().uuid)
    }

    @Test
    fun theApiSendsNoParentForRepliesSoTheEnclosingCommentBecomesIt() = runTest {

        val body = """{"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":[${readFixture("comment_with_reply.json")}]}}"""
        val h = apiOver { respond(body, HttpStatusCode.OK, jsonHeaders) }

        val thread = assertIs<ApiResult.Ok<Page<Comment>>>(HejtoPostRepository(h.api).comments("s")).value.items.single()

        assertNull(thread.parent)
        assertTrue(thread.replies.isNotEmpty())
        assertEquals(List(thread.replies.size) { thread.uuid }, thread.replies.map { it.parent })
    }

    @Test
    fun parentsAreFilledInAtEveryDepthButAParentTheApiDoesSendIsKept() = runTest {
        val body = """
            {"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":[
              {"uuid":"c1","author":{"username":"a"},"created_at":"2026-09-29T07:00:00+02:00","replies":[
                {"uuid":"c2","author":{"username":"b"},"created_at":"2026-09-29T08:00:00+02:00","replies":[
                  {"uuid":"c3","author":{"username":"c"},"created_at":"2026-09-29T09:00:00+02:00"}]},
                {"uuid":"c4","author":{"username":"d"},"created_at":"2026-09-29T10:00:00+02:00","parent":"c2"}]}]}}
        """.trimIndent()
        val h = apiOver { respond(body, HttpStatusCode.OK, jsonHeaders) }

        val thread = assertIs<ApiResult.Ok<Page<Comment>>>(HejtoPostRepository(h.api).comments("s")).value.items.single()

        val (c2, c4) = thread.replies
        assertEquals("c1", c2.parent)
        assertEquals("c2", c2.replies.single().parent)
        assertEquals("c2", c4.parent, "what the API says wins over the nesting")
    }

    @Test
    fun aLoggedInUserReadsCommentsWithTheirBearerAndAGuestWithout() = runTest {
        val loggedIn = apiOver(loggedIn()) { fixture("comments_page1_limit3.json") }
        HejtoPostRepository(loggedIn.api).comments("s")
        assertEquals(BEARER, loggedIn.requests.single().headers[HttpHeaders.Authorization])

        val guest = harnessReplaying("comments_page1_limit3.json")
        HejtoPostRepository(guest.api).comments("s")
        assertNull(guest.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun errorsComeBackAsValues() = runTest {
        val missing = apiOver { respond(readFixture("error_404_message.json"), HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoPostRepository(missing.api).comments("nope")).error)

        val forbidden = apiOver { respond("""{"message":"Access Denied"}""", HttpStatusCode.Forbidden, jsonHeaders) }
        assertEquals(ApiError.Forbidden, assertIs<ApiResult.Err>(HejtoPostRepository(forbidden.api).comments("s")).error)

        val notJson = apiOver { respond("<html>maintenance</html>", HttpStatusCode.OK, jsonHeaders) }
        assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(HejtoPostRepository(notJson.api).comments("s")).error)
    }
}
