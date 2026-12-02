package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TagRepositoryTest {

    private val tagsPage = readFixture("tags_page.json")

    private class Case(val name: String, val method: HttpMethod, val path: String, val call: suspend (TagRepository) -> ApiResult<Unit>)

    private val writes = listOf(
        Case("follow", HttpMethod.Post, "/tags/sport/follows") { it.follow("sport") },
        Case("unfollow", HttpMethod.Delete, "/tags/sport/follows") { it.unfollow("sport") },
        Case("block", HttpMethod.Post, "/tags/sport/blocks") { it.block("sport") },
        Case("unblock", HttpMethod.Delete, "/tags/sport/blocks") { it.unblock("sport") },
    )

    @Test
    fun tagsFetchesAPageOfTagsMostUsedFirst() = runTest {
        val h = apiOver { respond(tagsPage, HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoTagRepository(h.api).tags()

        val page: Page<Tag> = assertIs<ApiResult.Ok<Page<Tag>>>(result).value
        assertEquals(3, page.items.size)
        assertTrue(page.items.all { it.name.isNotBlank() && it.numPosts > 0 })
        assertEquals(true, page.hasNext)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/tags", request.url.encodedPath)
        assertEquals("page=1&limit=20", request.url.encodedQuery)
        assertNull(request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun tagsSearchByQueryAndPage() = runTest {
        val h = apiOver { respond(tagsPage, HttpStatusCode.OK, jsonHeaders) }
        HejtoTagRepository(h.api).tags(query = " żółć ", page = 3)
        val p = h.requests.single().url.parameters
        assertEquals("żółć", p["query"])
        assertEquals("3", p["page"])
    }

    @Test
    fun tagsSearchEscapesUnderscoresAndPercentSignsLikeTheWebClient() = runTest {
        val h = apiOver { respond(tagsPage, HttpStatusCode.OK, jsonHeaders) }
        HejtoTagRepository(h.api).tags(query = " otwarte_oprogramowanie 5% ")
        val request = h.requests.single()
        assertEquals("otwarte\\_oprogramowanie 5\\%", request.url.parameters["query"], "an unescaped _ is a wildcard of the server's LIKE")
        assertTrue("query=otwarte%5C_oprogramowanie" in request.url.encodedQuery, request.url.encodedQuery)
        assertTrue("5%5C%25" in request.url.encodedQuery, "a percent sign is sent as backslash + %25: " + request.url.encodedQuery)
    }

    @Test
    fun aBlankQueryAndALowPageAreNotSentAsIs() = runTest {
        val h = apiOver { respond(tagsPage, HttpStatusCode.OK, jsonHeaders) }
        HejtoTagRepository(h.api).tags(query = "  ", page = 0)
        val p = h.requests.single().url.parameters
        assertNull(p["query"])
        assertEquals("1", p["page"])
    }

    @Test
    fun theTagPageSizeIsSnappedToTheValuesTheApiAccepts() = runTest {

        val expected = mapOf(-3 to "5", 0 to "5", 1 to "5", 5 to "5", 6 to "10", 10 to "10", 11 to "20", 20 to "20", 21 to "50", 50 to "50", 1000 to "50")
        for ((requested, sent) in expected) {
            val h = apiOver { respond(tagsPage, HttpStatusCode.OK, jsonHeaders) }
            HejtoTagRepository(h.api).tags(pageSize = requested)
            assertEquals(sent, h.requests.single().url.parameters["limit"], "pageSize=$requested")
        }
    }

    @Test
    fun aLoggedInUserGetsTheirFollowedFlags() = runTest {
        val h = apiOver(loggedIn()) { respond(tagsPage, HttpStatusCode.OK, jsonHeaders) }
        HejtoTagRepository(h.api).tags()
        assertEquals(BEARER, h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun tagFetchesOneTagAndAcceptsAHashPrefix() = runTest {
        val h = apiOver { respond(readFixture("tag_detail.json"), HttpStatusCode.OK, jsonHeaders) }
        val repo = HejtoTagRepository(h.api)

        val tag = assertIs<ApiResult.Ok<Tag>>(repo.tag("#sport")).value

        assertTrue(tag.name.isNotBlank() && tag.numPosts > 0 && tag.numFollows > 0, "the real counters are read: ${tag}")
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/tags/sport", request.url.encodedPath, "the # is dropped")
        assertEquals("", request.url.encodedQuery)
        assertNull(request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun polishTagNamesArePercentEncodedInThePath() = runTest {
        val h = apiOver { respond("""{"name":"żółć"}""", HttpStatusCode.OK, jsonHeaders) }
        HejtoTagRepository(h.api).tag("żółć")
        assertEquals("/tags/%C5%BC%C3%B3%C5%82%C4%87", h.requests.single().url.encodedPath)
    }

    @Test
    fun tagRefusesBlankNamesAndMapsMissingOnes() = runTest {
        val blank = apiOver { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiError.Validation("request path rejected"), assertIs<ApiResult.Err>(HejtoTagRepository(blank.api).tag("#")).error)
        assertEquals(0, blank.requests.size)

        val missing = apiOver { respond(readFixture("error_404_message.json"), HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoTagRepository(missing.api).tag("nope")).error)
    }

    @Test
    fun followAndBlockSendTheRightMethodAndPathWithABearerAndNoBody() = runTest {
        for (case in writes) {
            val h = apiOver(loggedIn()) { if (case.method == HttpMethod.Delete) noContent() else created() }

            assertEquals(ApiResult.Ok(Unit), case.call(HejtoTagRepository(h.api)), case.name)

            val request = h.requests.single()
            assertEquals(case.method, request.method, case.name)
            assertEquals(case.path, request.url.encodedPath, case.name)
            assertEquals(BEARER, request.headers[HttpHeaders.Authorization], case.name)
            assertIs<OutgoingContent.NoContent>(request.body, "${case.name}: no body")
        }
    }

    @Test
    fun followAndBlockNeedALoginAndSendNothingWithoutOne() = runTest {
        for (case in writes) {
            val h = apiOver(FakeTokenSource(token = null)) { created() }
            assertEquals(ApiResult.Err(ApiError.Unauthorized), case.call(HejtoTagRepository(h.api)), case.name)
            assertEquals(0, h.requests.size, case.name)
        }
    }

    @Test
    fun followStripsTheHashAndMapsConflicts() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"message":"already"}""", HttpStatusCode.Conflict, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.Conflict), HejtoTagRepository(h.api).follow("#sport"))
        assertEquals("/tags/sport/follows", h.requests.single().url.encodedPath)
    }

    private fun bodyText(h: pl.hejtownik.core.api.ApiHarness): String =
        (h.requests.single().body as OutgoingContent.ByteArrayContent).bytes().decodeToString()

    @Test
    fun tagSuggestionsPostsTheTitleAndContentWithTheBearerAndTheLimit() = runTest {
        val h = apiOver(loggedIn()) { respond("""["kotlin","android"]""", HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoTagRepository(h.api).tagSuggestions(title = " Nowy telefon ", content = "Kupilem telefon z Androidem", limit = 7)

        assertEquals(listOf("kotlin", "android"), assertIs<ApiResult.Ok<List<String>>>(result).value)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/posts/tag-suggestions", request.url.encodedPath)
        assertEquals("7", request.url.parameters["limit"])
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals("""{"title":"Nowy telefon","content":"Kupilem telefon z Androidem"}""", bodyText(h))
    }

    @Test
    fun tagSuggestionsAreNeverSentForBlankInput() = runTest {
        val h = apiOver(loggedIn()) { respond("[]", HttpStatusCode.OK, jsonHeaders) }
        val repo = HejtoTagRepository(h.api)
        assertIs<ApiResult.Err>(repo.tagSuggestions(title = "", content = "  \n "))
        assertIs<ApiResult.Err>(repo.tagSuggestions(title = null, content = null))
        assertEquals(0, h.requests.size)
    }

    @Test
    fun tagSuggestionsNeedALoginAndSendNothingWithoutOne() = runTest {
        val h = apiOver { respond("[]", HttpStatusCode.OK, jsonHeaders) }
        val result = HejtoTagRepository(h.api).tagSuggestions(title = null, content = "tekst")
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun tagSuggestionsReadEveryShapeTheAnswerMayHave() = runTest {

        val bodies = listOf(
            """["#Kotlin"," android ","kotlin"]""",
            """[{"name":"kotlin"},{"name":"android"}]""",
            """{"tags":["kotlin","android"]}""",
            """{"0":"kotlin","2":"android"}""",
            """{"_embedded":{"items":[{"name":"kotlin"},{"name":"android"}]}}""",
        )
        for (body in bodies) {
            val h = apiOver(loggedIn()) { respond(body, HttpStatusCode.OK, jsonHeaders) }
            val tags = assertIs<ApiResult.Ok<List<String>>>(HejtoTagRepository(h.api).tagSuggestions(null, "tekst")).value
            assertEquals(listOf("kotlin", "android"), tags.map { it.lowercase() }, body)
        }
    }

    @Test
    fun tagSuggestionsDropWhatIsNotATagAndAnEmptyAnswerIsAnEmptyList() = runTest {
        val h = apiOver(loggedIn()) { respond("""["ok","bad tag","x!","","ż_ó",42,null]""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(listOf("ok", "ż_ó"), assertIs<ApiResult.Ok<List<String>>>(HejtoTagRepository(h.api).tagSuggestions(null, "tekst")).value)
        for (empty in listOf("[]", "{}", "null", "\"text\"")) {
            val e = apiOver(loggedIn()) { respond(empty, HttpStatusCode.OK, jsonHeaders) }
            assertEquals(emptyList(), assertIs<ApiResult.Ok<List<String>>>(HejtoTagRepository(e.api).tagSuggestions(null, "tekst")).value, "answer: $empty")
        }
    }

    @Test
    fun tagSuggestionsClampTheLimitAndCapTheResult() = runTest {
        val many = (1..20).joinToString(",", "[", "]") { "\"t$it\"" }
        val h = apiOver(loggedIn()) { respond(many, HttpStatusCode.OK, jsonHeaders) }
        val tags = assertIs<ApiResult.Ok<List<String>>>(HejtoTagRepository(h.api).tagSuggestions(null, "tekst", limit = 99)).value
        assertEquals("10", h.requests.single().url.parameters["limit"], "the spec allows 1 to 10")
        assertEquals(10, tags.size)
    }

    @Test
    fun tagSuggestionsRateLimitAndFailuresAreApiErrors() = runTest {
        val limited = apiOver(loggedIn()) { respond("", HttpStatusCode.TooManyRequests) }
        assertIs<ApiError.RateLimited>(assertIs<ApiResult.Err>(HejtoTagRepository(limited.api).tagSuggestions(null, "tekst")).error)
        val broken = apiOver(loggedIn()) { respond("", HttpStatusCode.InternalServerError) }
        assertIs<ApiResult.Err>(HejtoTagRepository(broken.api).tagSuggestions(null, "tekst"))
    }
}
