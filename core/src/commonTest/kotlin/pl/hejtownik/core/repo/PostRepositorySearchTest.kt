package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.NoTokenSource
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.TokenSource
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostRepositorySearchTest {

    private suspend fun search(query: PostSearchQuery, tokens: TokenSource = NoTokenSource) =
        harnessReplaying("posts_search_kotlin_page1.json", tokens).also { HejtoPostRepository(it.api).searchPosts(query) }

    @Test
    fun theRecordedSearchPageDecodesLikeAFeedPage() = runTest {
        val h = harnessReplaying("posts_search_kotlin_page1.json")
        val page = assertIs<ApiResult.Ok<Page<Post>>>(HejtoPostRepository(h.api).searchPosts(PostSearchQuery("kotlin"))).value
        assertEquals(1, page.page)
        assertEquals(10, page.limit)
        assertEquals(12, page.pages)
        assertEquals(120, page.total)
        assertTrue(page.hasNext, "page 1 of 12")
        assertEquals(3, page.items.size)
        assertEquals(listOf(PostType.Discussion, PostType.Link, PostType.Discussion), page.items.map { it.type })
        assertTrue(page.items.all { it.slug.isNotBlank() && it.author.username.isNotBlank() })
        assertTrue(page.items.first().title.contains("Kotlin", ignoreCase = true), "the first hit is about the phrase")
    }

    @Test
    fun theSearchAsksSearchWithQAndTypePostAsAGuest() = runTest {
        val h = search(PostSearchQuery("kotlin", page = 2))
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/search", request.url.encodedPath)
        assertEquals("q=kotlin&type=post&page=2", request.url.encodedQuery, "no sort, no period and no limit: the server has its own")
        assertNull(request.headers[HttpHeaders.Authorization], "a guest can search")
    }

    @Test
    fun theBearerIsSentWhenSomeoneIsLoggedIn() = runTest {
        val h = search(PostSearchQuery("kotlin"), loggedIn())
        assertEquals(BEARER, h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun theUnderscoreIsNotEscapedBecauseSearchIsNotALike() = runTest {

        val h = search(PostSearchQuery("hyde_park 100%"))
        val request = h.requests.single()
        assertEquals("hyde_park 100%", request.url.parameters["q"])
        assertTrue(request.url.encodedQuery.startsWith("q=hyde_park%20100%25&") || request.url.encodedQuery.startsWith("q=hyde_park+100%25&"), request.url.encodedQuery)
        assertFalse("%5C" in request.url.encodedQuery, "no backslash was added: " + request.url.encodedQuery)
    }

    @Test
    fun theTextIsTrimmedAndPolishLettersArePercentEncoded() = runTest {
        val h = search(PostSearchQuery("  Żółć & co  "))
        val request = h.requests.single()
        assertEquals("Żółć & co", request.url.parameters["q"])
        assertTrue(request.url.encodedQuery.startsWith("q=%C5%BB"), request.url.encodedQuery)
    }

    @Test
    fun theContentSwitchesAreSentWhenKnownAndNotWhenNull() = runTest {
        val all = search(PostSearchQuery("kot", showNsfw = false, showControversial = true, showWarContent = false)).requests.single()
        assertEquals("q=kot&type=post&page=1&showNsfw=0&showControversial=1&showWarContent=0", all.url.encodedQuery)
        val none = search(PostSearchQuery("kot")).requests.single()
        assertEquals("q=kot&type=post&page=1", none.url.encodedQuery, "null leaves the server's default")
    }

    @Test
    fun thePageIsOneBasedAndLowerIsSentAsOne() = runTest {
        val h = harnessReplaying("posts_search_kotlin_page1.json")
        val repo = HejtoPostRepository(h.api)
        repo.searchPosts(PostSearchQuery("kot", page = 0))
        repo.searchPosts(PostSearchQuery("kot", page = -4))
        assertEquals(listOf("1", "1"), h.requests.map { it.url.parameters["page"] })
    }

    @Test
    fun aPhraseUnderTwoCharactersAsksNothingAndIsAValidationError() = runTest {
        val h = harnessReplaying("posts_search_kotlin_page1.json")
        val repo = HejtoPostRepository(h.api)
        for (short in listOf("", " ", "k", "  k  ", "\n")) {
            val result = repo.searchPosts(PostSearchQuery(short))
            assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(result, "'$short'").error, "'$short'")
        }
        assertEquals(0, h.requests.size, "the server would answer 400 'Wpisz co najmniej 2 znaki'")
        assertIs<ApiResult.Ok<*>>(repo.searchPosts(PostSearchQuery("ko")), "two characters are enough")
        assertEquals(1, h.requests.size)
    }

    @Test
    fun anEmptyPageIsTheEndAndTotalsAreReal() = runTest {
        val h = apiOver {
            respond("""{"page":13,"limit":10,"pages":12,"total":120,"_embedded":{"items":[]}}""", HttpStatusCode.OK, jsonHeaders)
        }
        val page = assertIs<ApiResult.Ok<Page<Post>>>(HejtoPostRepository(h.api).searchPosts(PostSearchQuery("kotlin", page = 13))).value
        assertEquals(emptyList(), page.items)
        assertFalse(page.hasNext)
    }

    @Test
    fun theCappedLastPageHasNoNext() = runTest {

        val h = apiOver {
            respond("""{"page":1000,"limit":10,"pages":1000,"total":10000,"_embedded":{"items":[]}}""", HttpStatusCode.OK, jsonHeaders)
        }
        val page = assertIs<ApiResult.Ok<Page<Post>>>(HejtoPostRepository(h.api).searchPosts(PostSearchQuery("wojna", page = 1000))).value
        assertEquals(1000, page.pages)
        assertFalse(page.hasNext)
    }

    @Test
    fun theServers400IsAValidationError() = runTest {

        val h = apiOver { respond("""{"message":"Wpisz co najmniej 2 znaki"}""", HttpStatusCode.BadRequest, jsonHeaders) }
        val error = assertIs<ApiResult.Err>(HejtoPostRepository(h.api).searchPosts(PostSearchQuery("ab"))).error
        assertIs<ApiError.Validation>(error)
    }
}
