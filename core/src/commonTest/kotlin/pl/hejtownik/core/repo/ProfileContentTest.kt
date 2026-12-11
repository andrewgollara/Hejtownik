package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Comment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileContentTest {

    private suspend fun postsQuery(query: FeedQuery): String {
        val h = harnessReplaying("posts_page1_limit3.json")
        HejtoPostRepository(h.api).feed(query)
        val request = h.requests.single()
        assertEquals("/posts", request.url.encodedPath)
        return request.url.encodedQuery
    }

    @Test
    fun theOldestFirstFlagSendsAscendingOrderAndNothingElseChanges() = runTest {
        assertEquals(
            "orderBy=p.createdAt&orderDir=asc&period=all&page=1&limit=20",
            postsQuery(FeedQuery(oldestFirst = true)),
        )
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20",
            postsQuery(FeedQuery()),
        )
    }

    @Test
    fun theUsersOwnPostsAskForTheirUsersFilterAndNothingElse() = runTest {
        val query = ProfilePosts.Added.query("Autor1", ProfileOrder.Newest, page = 1, pageSize = 20)
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20&users%5B%5D=Autor1",
            postsQuery(query),
        )
    }

    @Test
    fun theCommentedPostsAskForCommentedByWithoutTheUsersFilter() = runTest {

        val query = ProfilePosts.Commented.query("Autor1", ProfileOrder.Newest, page = 1, pageSize = 20)
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20&commentedBy=Autor1",
            postsQuery(query),
        )
        assertTrue(query.users.isEmpty())
    }

    @Test
    fun theLikedPostsAskForLikedBy() = runTest {
        val query = ProfilePosts.Liked.query("Autor1", ProfileOrder.Newest, page = 1, pageSize = 20)
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20&likedBy=Autor1",
            postsQuery(query),
        )
    }

    @Test
    fun theOldestOrderReachesEveryPostsViewAsAscending() = runTest {
        for (view in ProfilePosts.entries) {
            val query = view.query("Autor1", ProfileOrder.Oldest, page = 3, pageSize = 10)
            val text = postsQuery(query)
            assertTrue("orderDir=asc" in text, "$view: $text")
            assertTrue("page=3&limit=10" in text, "$view: $text")
        }
    }

    @Test
    fun aLeadingAtAndBlanksInTheNameAreCleaned() = runTest {
        val query = ProfilePosts.Commented.query(" @Autor1 ", ProfileOrder.Newest, page = 1, pageSize = 20)
        assertEquals("Autor1", query.commentedBy)
    }

    @Test
    fun theUsersCommentsDecodeWithTheirPostAndAskForTheAuthor() = runTest {
        val h = harnessReplaying("user_comments_page1_limit3.json")
        val result = HejtoPostRepository(h.api).userComments("Autor1")

        val page = assertIs<ApiResult.Ok<Page<Comment>>>(result).value
        assertEquals(3, page.items.size)
        assertEquals(123, page.total)
        assertTrue(page.hasNext)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/post-comments", request.url.encodedPath)
        assertEquals("author=Autor1&orderDir=desc&page=1&limit=20", request.url.encodedQuery)

        val reply = page.items[0]
        assertEquals("00000000-0000-4000-8000-000000000202", reply.uuid)
        assertEquals("00000000-0000-4000-8000-000000000201", reply.parent)
        assertEquals("wpis-testowy-1-tag", reply.post?.slug)
        assertEquals("Wpis testowy 1 #tag", reply.post?.excerpt)
        assertEquals("Wpis testowy 1 #tag", reply.post?.title)
        assertEquals("wpis-testowy-1-tag", reply.postSlug)
        assertNull(page.items[1].parent)
        assertTrue(page.items[2].isDeleted)
    }

    @Test
    fun theOldestCommentsAskForAscendingAndPagingIsClamped() = runTest {
        val h = harnessReplaying("user_comments_page1_limit3.json")
        HejtoPostRepository(h.api).userComments("@Autor1", page = 0, order = ProfileOrder.Oldest, pageSize = 500)
        assertEquals("author=Autor1&orderDir=asc&page=1&limit=${ProfileContent.MAX_COMMENTS_PAGE_SIZE}", h.requests.single().url.encodedQuery)
    }

    @Test
    fun aNameThatCannotBeAUsernameIsRefusedWithoutARequest() = runTest {
        val h = harnessReplaying("user_comments_page1_limit3.json")
        val result = HejtoPostRepository(h.api).userComments("  ")
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(result).error)
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun aPostWithoutASlugDoesNotFailThePage() = runTest {
        val body = """{"page":1,"limit":20,"pages":1,"total":2,"_embedded":{"items":[
            {"content":"a","post_slug":"wpis-a","status":"published","post":{"title":"Tytuł","excerpt":"Treść","uuid":"u1"},
             "author":{"username":"Autor1"},"created_at":"2026-12-10T10:00:00+01:00","uuid":"c1"},
            {"content":"b","post_slug":"wpis-b","status":"published","post":[],
             "author":{"username":"Autor1"},"created_at":"2026-12-10T10:00:00+01:00","uuid":"c2"}
        ]}}"""
        val h = apiOver { respond(body, HttpStatusCode.OK, jsonHeaders) }
        val page = assertIs<ApiResult.Ok<Page<Comment>>>(HejtoPostRepository(h.api).userComments("Autor1")).value
        assertEquals(listOf("c1", "c2"), page.items.map { it.uuid })
        assertNull(page.items[0].post?.slug)
        assertEquals("Tytuł", page.items[0].post?.title)
        assertEquals("wpis-a", page.items[0].postSlug)
        assertNull(page.items[1].post)
    }

    @Test
    fun commentsDoNotCarryThePostFieldWhenTheServerLeavesItOut() = runTest {
        val h = harnessReplaying("comments_page1_limit3.json")
        val page = assertIs<ApiResult.Ok<Page<Comment>>>(HejtoPostRepository(h.api).comments("s")).value
        assertFalse(page.items.isEmpty())
    }
}
