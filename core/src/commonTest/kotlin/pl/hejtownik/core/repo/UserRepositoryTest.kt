package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.UserStats
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserRepositoryTest {

    private val profile = """{"username":"alice","current_rank":"Sum","num_posts":4,"is_followed":true,"created_at":"2023-01-17T11:55:27+01:00"}"""

    private class Case(val name: String, val method: HttpMethod, val path: String, val call: suspend (UserRepository) -> ApiResult<Unit>)

    private val writes = listOf(
        Case("follow", HttpMethod.Post, "/users/alice/follows") { it.follow("alice") },
        Case("unfollow", HttpMethod.Delete, "/users/alice/follows") { it.unfollow("alice") },
        Case("block", HttpMethod.Post, "/users/alice/blocks") { it.block("alice") },
        Case("unblock", HttpMethod.Delete, "/users/alice/blocks") { it.unblock("alice") },
    )

    @Test
    fun userFetchesTheProfileByUsername() = runTest {
        val h = apiOver { respond(profile, HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoUserRepository(h.api).user("alice")

        val user: UserProfile = assertIs<ApiResult.Ok<UserProfile>>(result).value
        assertEquals("alice", user.username)
        assertEquals(4, user.numPosts)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/users/alice", request.url.encodedPath)
        assertEquals("", request.url.encodedQuery)
        assertNull(request.headers[HttpHeaders.Authorization], "a guest can read a profile")
    }

    @Test
    fun userCarriesTheBearerSoFollowStateIsTheViewers() = runTest {
        val h = apiOver(loggedIn()) { respond(profile, HttpStatusCode.OK, jsonHeaders) }
        HejtoUserRepository(h.api).user("alice")
        assertEquals(BEARER, h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun userEncodesTheUsernameAndRefusesBlanks() = runTest {
        val h = apiOver { respond(profile, HttpStatusCode.OK, jsonHeaders) }
        val repo = HejtoUserRepository(h.api)
        repo.user("jan kowalski/../x")
        assertEquals("/users/jan%20kowalski%2F..%2Fx", h.requests.single().url.encodedPath)

        assertEquals(ApiError.Validation("request path rejected"), assertIs<ApiResult.Err>(repo.user(" ")).error)
        assertEquals(1, h.requests.size)
    }

    @Test
    fun userMapsErrorsAndBadBodies() = runTest {
        val missing = apiOver { respond(readFixture("error_404_message.json"), HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoUserRepository(missing.api).user("nobody")).error)

        val noName = apiOver { respond("""{"city":"x"}""", HttpStatusCode.OK, jsonHeaders) }
        assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(HejtoUserRepository(noName.api).user("x")).error)
    }

    @Test
    fun userDecodesARealRecordedProfile() = runTest {
        val h = apiOver { respond(readFixture("user_profile.json"), HttpStatusCode.OK, jsonHeaders) }

        val user = assertIs<ApiResult.Ok<UserProfile>>(HejtoUserRepository(h.api).user("whoever")).value

        assertTrue(user.username.isNotBlank() && user.numPosts > 0)
        assertNull(user.lastDayStats)
    }

    @Test
    fun statsNeedALoginBecauseTheLiveApiAnswers401ToAGuest() = runTest {

        val h = apiOver { respond(readFixture("error_401_empty.json"), HttpStatusCode.Unauthorized) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoUserRepository(h.api).stats("alice"))
        assertEquals(0, h.requests.size, "no request is wasted on a guest")
    }

    @Test
    fun statsFetchesThePeriodsOfTheUserWithTheBearer() = runTest {
        val body = """
            {"page":1,"limit":20,"pages":1,"total":2,"_embedded":{"items":[
              {"period":"week","num_posts":3,"num_comments":4,"position":12},
              {"period":"month","num_posts":9,"num_comments":8}]}}
        """.trimIndent()
        val h = apiOver(loggedIn()) { respond(body, HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoUserRepository(h.api).stats("alice")

        val stats: List<UserStats> = assertIs<ApiResult.Ok<List<UserStats>>>(result).value
        assertEquals(listOf("week", "month"), stats.map { it.period })
        assertEquals(12, stats.first().position)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/users/alice/stats", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun statsOfAnUnknownUserIsNotFound() = runTest {
        val h = apiOver(loggedIn()) { respond(readFixture("error_404_message.json"), HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoUserRepository(h.api).stats("nobody")).error)
    }

    @Test
    fun followAndBlockSendTheRightMethodAndPathWithABearerAndNoBody() = runTest {
        for (case in writes) {
            val h = apiOver(loggedIn()) { if (case.method == HttpMethod.Delete) noContent() else created() }

            assertEquals(ApiResult.Ok(Unit), case.call(HejtoUserRepository(h.api)), case.name)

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
            assertEquals(ApiResult.Err(ApiError.Unauthorized), case.call(HejtoUserRepository(h.api)), case.name)
            assertEquals(0, h.requests.size, case.name)
        }
    }

    @Test
    fun followAndBlockMapConflictsAndMissingUsers() = runTest {
        val conflict = apiOver(loggedIn()) { respond("""{"message":"already"}""", HttpStatusCode.Conflict, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.Conflict), HejtoUserRepository(conflict.api).follow("alice"))

        val missing = apiOver(loggedIn()) { respond(readFixture("error_404_message.json"), HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.NotFound), HejtoUserRepository(missing.api).block("nobody"))
    }

    @Test
    fun meReadsTheAccountWithTheBearer() = runTest {
        val h = apiOver(loggedIn()) {
            respond("""{"username":"alice","num_unread_notifications":3,"show_nsfw":true}""", HttpStatusCode.OK, jsonHeaders)
        }

        val account: Account = assertIs<ApiResult.Ok<Account>>(HejtoUserRepository(h.api).me()).value

        assertEquals("alice", account.username)
        assertEquals(3, account.numUnreadNotifications)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/account", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun meWithoutALoginIsUnauthorizedAndSendsNothing() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoUserRepository(h.api).me())
        assertEquals(0, h.requests.size)
    }

    @Test
    fun meWithARejectedTokenIsUnauthorized() = runTest {
        val h = apiOver(FakeTokenSource("T", RefreshOutcome.LoggedOut)) { respond(readFixture("error_401_empty.json"), HttpStatusCode.Unauthorized) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoUserRepository(h.api).me())
    }

    @Test
    fun searchAsksForTheUsersMatchingTheQueryAsAGuest() = runTest {
        val h = harnessReplaying("users_search_limit3.json")

        val page = assertIs<ApiResult.Ok<pl.hejtownik.core.api.Page<UserProfile>>>(HejtoUserRepository(h.api).search("kas", page = 2, pageSize = 3)).value

        assertEquals(listOf("user_23", "user_24", "user_25"), page.items.map { it.username })
        assertEquals("Specjalista", page.items.first().rank)
        assertTrue(page.hasNext, "the live envelope says pages = 1000: an empty page is the real end")
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/users", request.url.encodedPath)
        assertEquals("kas", request.url.parameters["query"])
        assertEquals("2", request.url.parameters["page"])
        assertEquals("3", request.url.parameters["limit"])
        assertNull(request.headers[HttpHeaders.Authorization], "GET /users is public: a guest can search")
    }

    @Test
    fun searchEscapesUnderscoresAndPercentSignsLikeTheWebClient() = runTest {
        val h = harnessReplaying("users_search_limit3.json")
        HejtoUserRepository(h.api).search("  Kwasny_konfident 100% ")
        val request = h.requests.single()
        assertEquals("Kwasny\\_konfident 100\\%", request.url.parameters["query"], "an unescaped _ is a wildcard of the server's LIKE")
        assertTrue("query=Kwasny%5C_konfident" in request.url.encodedQuery, request.url.encodedQuery)
        assertTrue("100%5C%25" in request.url.encodedQuery, "a percent sign is sent as backslash + %25: " + request.url.encodedQuery)
    }

    @Test
    fun searchDoublesATypedBackslashSoTheServerDoesNotSwallowIt() = runTest {
        val h = harnessReplaying("users_search_limit3.json")
        HejtoUserRepository(h.api).search("a\\_b")
        val request = h.requests.single()
        assertEquals("a\\\\\\_b", request.url.parameters["query"])
        assertTrue("query=a%5C%5C%5C_b" in request.url.encodedQuery, request.url.encodedQuery)
    }

    @Test
    fun searchCarriesTheBearerWhenSomeoneIsLoggedIn() = runTest {
        val h = harnessReplaying("users_search_limit3.json", loggedIn())
        HejtoUserRepository(h.api).search("kas")
        assertEquals(BEARER, h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun searchPercentEncodesPolishLettersAndTrimsTheQuery() = runTest {
        val h = harnessReplaying("users_search_limit3.json")
        HejtoUserRepository(h.api).search("  Żółć & co  ")
        val request = h.requests.single()
        assertEquals("Żółć & co", request.url.parameters["query"])
        assertTrue("&query=%C5%BB" in "&" + request.url.encodedQuery, request.url.encodedQuery)
    }

    @Test
    fun searchClampsPageAndPageSize() = runTest {
        val h = harnessReplaying("users_search_limit3.json")
        val repo = HejtoUserRepository(h.api)
        repo.search("kas", page = 0, pageSize = 500)
        repo.search("kas", page = 1, pageSize = 0)
        assertEquals(listOf("1", "1"), h.requests.map { it.url.parameters["page"] })
        assertEquals(listOf("50", "1"), h.requests.map { it.url.parameters["limit"] })
    }

    @Test
    fun aBlankSearchSendsNothingBecauseTheServerWouldListEveryone() = runTest {
        val h = harnessReplaying("users_search_limit3.json")
        val repo = HejtoUserRepository(h.api)
        for (blank in listOf("", "   ", "\n\t")) {
            assertEquals(ApiResult.Err(ApiError.Validation("the search query is blank")), repo.search(blank))
        }
        assertEquals(0, h.requests.size)
    }

    @Test
    fun searchAnEmptyPageIsTheEndOfTheResults() = runTest {
        val h = apiOver {
            respond("""{"page":1,"limit":20,"pages":1000,"total":1000,"_embedded":{"items":[]}}""", HttpStatusCode.OK, jsonHeaders)
        }
        val page = assertIs<ApiResult.Ok<pl.hejtownik.core.api.Page<UserProfile>>>(HejtoUserRepository(h.api).search("zzzqqq")).value
        assertEquals(emptyList(), page.items)
    }

    @Test
    fun searchAnEmptyObjectInPlaceOfTheItemsIsAnEmptyPage() = runTest {

        val h = apiOver { respond("""{"page":1,"limit":20,"pages":1,"total":0,"_embedded":{"items":{}}}""", HttpStatusCode.OK, jsonHeaders) }
        val page = assertIs<ApiResult.Ok<pl.hejtownik.core.api.Page<UserProfile>>>(HejtoUserRepository(h.api).search("zzz")).value
        assertEquals(emptyList(), page.items)
    }

    @Test
    fun searchFailuresAreTheApiErrors() = runTest {
        val h = apiOver { respond("", HttpStatusCode.InternalServerError) }
        assertIs<ApiResult.Err>(HejtoUserRepository(h.api).search("kas"))
    }

    @Test
    fun theDirectoryAsksForTheMostFollowedFirstByDefaultAsAGuest() = runTest {
        val h = harnessReplaying("users_directory_by_followers_limit3.json")

        val page = assertIs<ApiResult.Ok<pl.hejtownik.core.api.Page<UserProfile>>>(HejtoUserRepository(h.api).users(pageSize = 3)).value

        assertEquals(listOf("user_07", "hejto", "user_06"), page.items.map { it.username })
        assertEquals("GURU", page.items.first().rank)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/users", request.url.encodedPath)
        assertEquals("u.numFollows", request.url.parameters["orderBy"])
        assertEquals("desc", request.url.parameters["orderDir"])
        assertEquals("1", request.url.parameters["page"])
        assertEquals("3", request.url.parameters["limit"])
        assertNull(request.url.parameters["query"], "no name filter is sent when there is none")
        assertNull(request.headers[HttpHeaders.Authorization], "GET /users is public")
    }

    @Test
    fun theDirectoryByNameAscendingSendsTheUsernameOrder() = runTest {
        val h = harnessReplaying("users_directory_by_name_limit3.json")

        val page = assertIs<ApiResult.Ok<pl.hejtownik.core.api.Page<UserProfile>>>(
            HejtoUserRepository(h.api).users(sort = UserSort.Name, ascending = true, page = 2, pageSize = 3),
        ).value

        assertEquals(listOf("user_01", "user_02", "user_03"), page.items.map { it.username })
        val request = h.requests.single()
        assertEquals("u.username", request.url.parameters["orderBy"])
        assertEquals("asc", request.url.parameters["orderDir"])
        assertEquals("2", request.url.parameters["page"])
    }

    @Test
    fun theDirectoryEscapesTheNameFilterAndLeavesABlankOneOut() = runTest {
        val h = harnessReplaying("users_directory_by_name_limit3.json")
        val repo = HejtoUserRepository(h.api)
        repo.users(query = "  a_b%c\\d ")
        repo.users(query = "   ")
        repo.users(query = null)
        assertEquals("a\\_b\\%c\\\\d", h.requests[0].url.parameters["query"], "_, % and the backslash are wildcards of the server's LIKE")
        assertNull(h.requests[1].url.parameters["query"], "a blank filter would list everyone anyway: it is not sent")
        assertNull(h.requests[2].url.parameters["query"])
    }

    @Test
    fun theDirectoryClampsPageAndPageSizeAndCarriesTheBearer() = runTest {
        val h = harnessReplaying("users_directory_by_name_limit3.json", loggedIn())
        val repo = HejtoUserRepository(h.api)
        repo.users(page = 0, pageSize = 500)
        repo.users(page = 3, pageSize = 0)
        assertEquals(listOf("1", "3"), h.requests.map { it.url.parameters["page"] })
        assertEquals(listOf("50", "1"), h.requests.map { it.url.parameters["limit"] })
        assertEquals(BEARER, h.requests.first().headers[HttpHeaders.Authorization])
    }

    @Test
    fun aPageBeyondTheEndOfTheDirectoryIsNotFound() = runTest {

        val h = apiOver { respond("""{"message":"Nie znaleziono"}""", HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.NotFound), HejtoUserRepository(h.api).users(page = 11))
    }
}
