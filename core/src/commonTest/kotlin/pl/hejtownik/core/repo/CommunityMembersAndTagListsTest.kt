package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CommunityMembersAndTagListsTest {

    private val membersBody = """{"page":1,"limit":25,"pages":1,"total":3,"_embedded":{"items":[
        {"user":{"username":"ala"},"role":"owner","status":"active","uuid":"m1"},
        {"role":"member"},
        {"user":{"username":"ola"},"role":"member","status":"active","uuid":"m3"}]}}"""

    @Test
    fun joinAndLeaveAreBodylessWritesWithABearer() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val repo = HejtoCommunityRepository(h.api)
        assertEquals(ApiResult.Ok(Unit), repo.join("hydepark"))
        assertEquals(ApiResult.Ok(Unit), repo.leave("hydepark"))
        assertEquals(listOf(HttpMethod.Post, HttpMethod.Delete), h.requests.map { it.method })
        for (request in h.requests) {
            assertEquals("/communities/hydepark/members", request.url.encodedPath)
            assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
            assertIs<OutgoingContent.NoContent>(request.body)
        }
    }

    @Test
    fun joinAndLeaveRefusalsAreValuesAndAGuestSendsNothing() = runTest {
        for ((status, error) in mapOf(HttpStatusCode.Conflict to ApiError.Conflict, HttpStatusCode.NotFound to ApiError.NotFound, HttpStatusCode.Forbidden to ApiError.Forbidden)) {
            val h = apiOver(loggedIn()) { respond("""{"message":"x"}""", status, jsonHeaders) }
            assertEquals(error, assertIs<ApiResult.Err>(HejtoCommunityRepository(h.api).join("c")).error)
            assertEquals(error, assertIs<ApiResult.Err>(HejtoCommunityRepository(h.api).leave("c")).error)
        }
        val out = apiOver(FakeTokenSource(token = null)) { created() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoCommunityRepository(out.api).join("c"))
        assertEquals(0, out.requests.size)
        val h = apiOver(loggedIn()) { created() }
        assertEquals(ApiResult.Err(ApiError.Validation("request path rejected")), HejtoCommunityRepository(h.api).leave(" "))
        assertEquals(0, h.requests.size)
    }

    @Test
    fun membersAreReadWithoutALoginPagedAndLinesWithoutAUserAreDropped() = runTest {
        val h = apiOver { respond(membersBody, HttpStatusCode.OK, jsonHeaders) }
        val page = assertIs<ApiResult.Ok<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.CommunityMember>>>(HejtoCommunityRepository(h.api).members("hydepark", page = 2, pageSize = 20)).value
        assertEquals(listOf("ala", "ola"), page.items.map { it.user?.username })
        assertEquals("owner", page.items.first().role)
        val request = h.requests.single()
        assertEquals("/communities/hydepark/members", request.url.encodedPath)
        assertEquals("page=2&limit=25", request.url.encodedQuery, "20 is not an accepted size: the next one up is")
        assertEquals(null, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun aMissingCommunityHasNoMembers() = runTest {
        val h = apiOver { respond("""{"message":"x"}""", HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoCommunityRepository(h.api).members("nope")).error)
    }

    @Test
    fun followedAndBlockedTagsAskTheTagListWithTheFilterAndNeedALogin() = runTest {
        val body = """{"page":1,"limit":50,"pages":1,"total":1,"_embedded":{"items":[{"name":"kotlin","is_followed":true}]}}"""
        val h = apiOver(loggedIn()) { respond(body, HttpStatusCode.OK, jsonHeaders) }
        val repo = HejtoTagRepository(h.api)
        assertEquals("kotlin", assertIs<ApiResult.Ok<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.Tag>>>(repo.followedTags()).value.items.single().name)
        repo.blockedTags(page = 2, pageSize = 30)
        assertEquals("followed=1&page=1&limit=50", h.requests[0].url.encodedQuery)
        assertEquals("blocked=1&page=2&limit=50", h.requests[1].url.encodedQuery)
        for (request in h.requests) {
            assertEquals("/tags", request.url.encodedPath)
            assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        }
        val out = apiOver(FakeTokenSource(token = null)) { respond(body, HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoTagRepository(out.api).followedTags())
        assertTrue(out.requests.isEmpty())
    }
}
