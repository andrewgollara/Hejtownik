package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.MockRequestHandleScope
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
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.CommunityCategory
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommunityRepositoryTest {

    private fun MockRequestHandleScope.ok(fixture: String) = respond(readFixture(fixture), HttpStatusCode.OK, jsonHeaders)

    @Test
    fun communitiesDecodesTheRecordedPageAndSendsTheDefaultQuery() = runTest {
        val h = apiOver { ok("communities_page1_limit20.json") }

        val page = assertIs<ApiResult.Ok<Page<Community>>>(HejtoCommunityRepository(h.api).communities()).value

        assertEquals(20, page.items.size)
        assertTrue(page.items.all { it.name.isNotBlank() && it.slug.isNotBlank() })
        assertTrue(page.hasNext)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/communities", request.url.encodedPath)
        assertEquals("page=1&limit=20", request.url.encodedQuery)
        assertNull(request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun aRecordedCommunityKeepsWhatThePickerNeeds() = runTest {
        val h = apiOver { ok("communities_page1_limit20.json") }
        val items = assertIs<ApiResult.Ok<Page<Community>>>(HejtoCommunityRepository(h.api).communities()).value.items

        val ciekawostki = items.first { it.slug == "ciekawostki" }
        assertEquals("Ciekawostki", ciekawostki.name)
        assertEquals(listOf("discussion", "link", "article"), ciekawostki.postTypes)
        assertTrue(ciekawostki.accepts("link"))
        assertEquals("ciekawostki", ciekawostki.category?.slug)
        assertTrue(ciekawostki.numMembers > 0 && ciekawostki.numPosts > 0)
        assertFalse(ciekawostki.isMember, "a guest is never a member")
        assertTrue(ciekawostki.avatar?.smallest().orEmpty().startsWith("https://"), "avatar")

        val okazje = items.first { it.slug == "okazje" }
        assertEquals(listOf("discussion"), okazje.postTypes)
        assertTrue(okazje.accepts("discussion"))
        assertFalse(okazje.accepts("link"))
        assertTrue(items.first { it.slug == "nsfw" }.nsfw)
    }

    @Test
    fun aCommunityWithoutPostTypesAcceptsEverything() {
        assertTrue(Community(name = "A", slug = "a").accepts("link"))
    }

    @Test
    fun searchSendsTheTypedTextWithUnderscoresEscapedAndPages() = runTest {
        val h = apiOver { ok("communities_search_hyde.json") }

        val page = assertIs<ApiResult.Ok<Page<Community>>>(
            HejtoCommunityRepository(h.api).communities(query = "  hyde_park ", page = 2, pageSize = 10),
        ).value

        assertEquals(10, page.items.size)
        val p = h.requests.single().url.parameters
        assertEquals("hyde\\_park", p["query"], "an underscore is a wildcard in the server's LIKE; the web client escapes it too")
        assertEquals("2", p["page"])
        assertEquals("10", p["limit"])
    }

    @Test
    fun searchEscapesPercentSignsAndBackslashesToo() = runTest {
        val h = apiOver { ok("communities_search_hyde.json") }
        HejtoCommunityRepository(h.api).communities(query = "100% a\\b")
        val request = h.requests.single()
        assertEquals("100\\% a\\\\b", request.url.parameters["query"], "% is a wildcard of the server's LIKE and a lone backslash would be swallowed")
        assertTrue("100%5C%25" in request.url.encodedQuery, request.url.encodedQuery)
    }

    @Test
    fun aBlankQueryCategoryAndALowPageAreNotSentAsIs() = runTest {
        val h = apiOver { ok("communities_page1_limit20.json") }
        HejtoCommunityRepository(h.api).communities(query = "  ", category = " ", page = 0)
        val p = h.requests.single().url.parameters
        assertNull(p["query"])
        assertNull(p["category"])
        assertNull(p["belonged"])
        assertEquals("1", p["page"])
    }

    @Test
    fun theCategoryAndTheJoinedOnlyFlagAreSent() = runTest {
        val h = apiOver(loggedIn()) { ok("communities_page1_limit20.json") }
        HejtoCommunityRepository(h.api).communities(category = "sport", onlyJoined = true)
        val request = h.requests.single()
        assertEquals("sport", request.url.parameters["category"])
        assertEquals("1", request.url.parameters["belonged"])
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization], "the viewer's own memberships need the bearer")
    }

    @Test
    fun theSortSendsTheApisOrderByAndDirectionAndNoSortSendsNeither() = runTest {
        val expected = mapOf(
            CommunitySort.MostPosts to ("numPosts" to "desc"),
            CommunitySort.MostMembers to ("numMembers" to "desc"),
            CommunitySort.Name to ("c.name" to "asc"),
        )
        for ((sort, wire) in expected) {
            val h = apiOver { ok("communities_page1_limit20.json") }
            HejtoCommunityRepository(h.api).communities(sort = sort)
            val p = h.requests.single().url.parameters
            assertEquals(wire.first, p["orderBy"])
            assertEquals(wire.second, p["orderDir"])
        }
        val none = apiOver { ok("communities_page1_limit20.json") }
        HejtoCommunityRepository(none.api).communities()
        assertNull(none.requests.single().url.parameters["orderBy"])
        assertNull(none.requests.single().url.parameters["orderDir"])
    }

    @Test
    fun theCommunityPageSizeIsSnappedToTheValuesTheApiAccepts() = runTest {
        val expected = mapOf(0 to "5", 7 to "10", 20 to "20", 21 to "50", 500 to "50")
        for ((requested, sent) in expected) {
            val h = apiOver { ok("communities_page1_limit20.json") }
            HejtoCommunityRepository(h.api).communities(pageSize = requested)
            assertEquals(sent, h.requests.single().url.parameters["limit"], "pageSize=$requested")
        }
    }

    @Test
    fun communityReadsTheDetailBySlug() = runTest {
        val h = apiOver { ok("community_hydepark.json") }

        val community = assertIs<ApiResult.Ok<Community>>(HejtoCommunityRepository(h.api).community("hydepark")).value

        assertEquals("Hydepark", community.name)
        assertEquals(listOf("nocna", "ogolny-4", "pokazmorde", "powitanie", "wykop"), community.topics.map { it.slug })
        assertEquals("/communities/hydepark", h.requests.single().url.encodedPath)
    }

    @Test
    fun communityRefusesABlankSlugAndMapsAMissingOne() = runTest {
        val blank = apiOver { ok("community_hydepark.json") }
        assertEquals(ApiError.Validation("request path rejected"), assertIs<ApiResult.Err>(HejtoCommunityRepository(blank.api).community(" ")).error)
        assertEquals(0, blank.requests.size)

        val missing = apiOver { respond(readFixture("error_404_message.json"), HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoCommunityRepository(missing.api).community("nope")).error)
    }

    @Test
    fun categoriesReadsTheRecordedList() = runTest {
        val h = apiOver { ok("community_categories.json") }

        val categories = assertIs<ApiResult.Ok<List<CommunityCategory>>>(HejtoCommunityRepository(h.api).categories()).value

        assertEquals(23, categories.size)
        assertEquals("hydepark", categories.first().slug)
        assertTrue(categories.all { it.name.isNotBlank() && it.slug.isNotBlank() })
        val request = h.requests.single()
        assertEquals("/community-categories", request.url.encodedPath)
        assertEquals("page=1&limit=50", request.url.encodedQuery)
    }

    @Test
    fun anUnreadableItemFailsThePageAndNamesIt() = runTest {
        val h = apiOver {
            respond("""{"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":[{"slug":"no-name"}]}}""", HttpStatusCode.OK, jsonHeaders)
        }
        assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(HejtoCommunityRepository(h.api).communities()).error)
    }
}
