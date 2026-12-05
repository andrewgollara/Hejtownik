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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReactionRepositoryTest {

    @Test
    fun postReactionsDecodeTheRecordedPageAndAskTheLikesPathAsAGuest() = runTest {
        val h = harnessReplaying("post_likes_limit5.json")
        val page = assertIs<ApiResult.Ok<Page<Reaction>>>(HejtoReactionRepository(h.api).postReactions("a-post", page = 2)).value

        assertEquals(3, page.items.size)
        assertTrue(page.items.all { it.author.username.isNotBlank() && it.createdAt != null })
        assertTrue(page.hasNext)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/posts/a-post/likes", request.url.encodedPath)
        assertEquals("page=2&limit=20", request.url.encodedQuery)
        assertNull(request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun anAuthorWithoutAnAvatarStillDecodes() = runTest {
        val h = harnessReplaying("post_likes_limit5.json")
        val items = assertIs<ApiResult.Ok<Page<Reaction>>>(HejtoReactionRepository(h.api).postReactions("a")).value.items
        assertTrue(items.any { it.author.avatar == null })
        assertTrue(items.any { it.author.avatar != null })
        assertTrue(items.any { it.author.rank != null })
    }

    @Test
    fun commentReactionsAskTheCommentLikesPath() = runTest {
        val h = harnessReplaying("comment_likes_limit5.json")
        val page = assertIs<ApiResult.Ok<Page<Reaction>>>(HejtoReactionRepository(h.api).commentReactions("a-post", "uuid-1")).value
        assertEquals(3, page.items.size)
        assertEquals("/posts/a-post/comments/uuid-1/likes", h.requests.single().url.encodedPath)
        assertEquals("page=1&limit=20", h.requests.single().url.encodedQuery)
    }

    @Test
    fun aPageBelowOneIsSentAsOne() = runTest {
        val h = harnessReplaying("post_likes_limit5.json")
        HejtoReactionRepository(h.api).postReactions("a", page = 0)
        assertEquals("page=1&limit=20", h.requests.single().url.encodedQuery)
    }

    @Test
    fun aRejectedPathSendsNothing() = runTest {
        val h = harnessReplaying("post_likes_limit5.json")
        assertEquals(ApiError.Validation("request path rejected"), assertIs<ApiResult.Err>(HejtoReactionRepository(h.api).postReactions("")).error)
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun noReactionsAndErrorsAreValues() = runTest {
        val empty = apiOver { respond("""{"page":1,"limit":20,"pages":0,"total":0,"_embedded":{"items":[]}}""", HttpStatusCode.OK, pl.hejtownik.core.api.jsonHeaders) }
        assertTrue(assertIs<ApiResult.Ok<Page<Reaction>>>(HejtoReactionRepository(empty.api).postReactions("a")).value.items.isEmpty())
        for ((status, expected) in listOf(404 to ApiError.NotFound, 403 to ApiError.Forbidden)) {
            val h = apiOver { respond("", HttpStatusCode.fromValue(status)) }
            assertEquals(ApiResult.Err(expected), HejtoReactionRepository(h.api).commentReactions("s", "c"), "$status")
        }
    }
}
