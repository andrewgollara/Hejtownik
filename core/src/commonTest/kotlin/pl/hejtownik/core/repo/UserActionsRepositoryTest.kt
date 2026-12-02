package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.BlockEntry
import pl.hejtownik.core.model.UserProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserActionsRepositoryTest {

    @Test
    fun aProfileCarriesTheViewersNoteWhenTheServerSendsOne() = runTest {
        val h = apiOver(loggedIn()) {
            respond(
                """{"username":"alice","user_note":{"content":"poznany na zlocie","created_at":"2026-11-01T10:00:00+01:00","updated_at":"2026-11-02T10:00:00+01:00"}}""",
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }
        val profile = assertIs<ApiResult.Ok<UserProfile>>(HejtoUserRepository(h.api).user("alice")).value
        assertEquals("poznany na zlocie", profile.userNote?.content)
    }

    @Test
    fun aProfileWithoutANoteOrWithAnEmptyOneHasNone() = runTest {
        for (body in listOf(
            """{"username":"alice"}""",
            """{"username":"alice","user_note":null}""",
            """{"username":"alice","user_note":[]}""",
            """{"username":"alice","user_note":{}}""",
            """{"username":"alice","user_note":"text instead of an object"}""",
        )) {
            val h = apiOver(loggedIn()) { respond(body, HttpStatusCode.OK, jsonHeaders) }
            val profile = assertIs<ApiResult.Ok<UserProfile>>(HejtoUserRepository(h.api).user("alice")).value
            assertNull(profile.userNote, body)
        }
    }

    @Test
    fun savingANewNoteIsAPostWithTheContent() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val result = HejtoUserRepository(h.api).saveNote("alice", " kolega z pracy ", hasNote = false)
        assertEquals(ApiResult.Ok(Unit), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/users/alice/notes", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals(JsonObject(mapOf("content" to JsonPrimitive("kolega z pracy"))), request.bodyJson())
    }

    @Test
    fun savingOverAnExistingNoteIsAPut() = runTest {
        val h = apiOver(loggedIn()) { created() }
        assertEquals(ApiResult.Ok(Unit), HejtoUserRepository(h.api).saveNote("alice", "nowa treść", hasNote = true))
        val request = h.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("/users/alice/notes", request.url.encodedPath)
        assertEquals("nowa treść", request.bodyJson().jsonObject["content"]?.let { (it as JsonPrimitive).content })
    }

    @Test
    fun aPostThatFindsANoteAlreadyThereIsRetriedAsAPut() = runTest {
        val h = apiOver(loggedIn()) { request ->
            if (request.method == HttpMethod.Post) respond("""{"message":"exists"}""", HttpStatusCode.Conflict, jsonHeaders) else created()
        }
        assertEquals(ApiResult.Ok(Unit), HejtoUserRepository(h.api).saveNote("alice", " x ", hasNote = false))
        assertEquals(listOf(HttpMethod.Post, HttpMethod.Put), h.requests.map { it.method })

        assertEquals(listOf("/users/alice/notes", "/users/alice/notes"), h.requests.map { it.url.encodedPath })
        assertEquals(h.requests[0].bodyJson(), h.requests[1].bodyJson())
        assertEquals(JsonObject(mapOf("content" to JsonPrimitive("x"))), h.requests[1].bodyJson())
        assertEquals(BEARER, h.requests[1].headers[HttpHeaders.Authorization])
    }

    @Test
    fun aPutThatFindsNoNoteIsRetriedAsAPost() = runTest {
        val h = apiOver(loggedIn()) { request ->
            if (request.method == HttpMethod.Put) respond("""{"message":"none"}""", HttpStatusCode.NotFound, jsonHeaders) else created()
        }
        assertEquals(ApiResult.Ok(Unit), HejtoUserRepository(h.api).saveNote("alice", " x ", hasNote = true))
        assertEquals(listOf(HttpMethod.Put, HttpMethod.Post), h.requests.map { it.method })
        assertEquals(listOf("/users/alice/notes", "/users/alice/notes"), h.requests.map { it.url.encodedPath })
        assertEquals(h.requests[0].bodyJson(), h.requests[1].bodyJson())
        assertEquals(JsonObject(mapOf("content" to JsonPrimitive("x"))), h.requests[1].bodyJson())
        assertEquals(BEARER, h.requests[1].headers[HttpHeaders.Authorization])
    }

    @Test
    fun aNoteForAMissingUserIsNotFoundAndIsNotRetried() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"message":"no user"}""", HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoUserRepository(h.api).saveNote("nobody", "x", hasNote = false)).error)
        assertEquals(1, h.requests.size)
    }

    @Test
    fun aBlankOrTooLongNoteIsRefusedBeforeAnythingIsSent() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val repo = HejtoUserRepository(h.api)
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(repo.saveNote("alice", "   ", hasNote = false)).error)
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(repo.saveNote("alice", "x".repeat(USER_NOTE_MAX_LENGTH + 1), hasNote = false)).error)
        assertEquals(ApiResult.Ok(Unit), repo.saveNote("alice", "x".repeat(USER_NOTE_MAX_LENGTH), hasNote = false))
        assertEquals(1, h.requests.size)
    }

    @Test
    fun theServersRefusalOfANoteIsKeptForTheScreen() = runTest {
        val h = apiOver(loggedIn()) {
            respond("""{"errors":{"content":["Treść jest za długa."]}}""", HttpStatusCode.BadRequest, jsonHeaders)
        }
        val error = assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoUserRepository(h.api).saveNote("alice", "x", hasNote = false)).error)
        assertEquals(listOf("Treść jest za długa."), error.fields["content"])
    }

    @Test
    fun savingANeedsALoginAndSendsNothingWithoutOne() = runTest {
        val h = apiOver { created() }
        assertEquals(ApiError.Unauthorized, assertIs<ApiResult.Err>(HejtoUserRepository(h.api).saveNote("alice", "x", hasNote = false)).error)
        assertEquals(ApiError.Unauthorized, assertIs<ApiResult.Err>(HejtoUserRepository(h.api).deleteNote("alice")).error)
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun deletingANoteIsADeleteWithoutABodyAndAMissingOneIsAlreadyGone() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        assertEquals(ApiResult.Ok(Unit), HejtoUserRepository(h.api).deleteNote("alice"))
        val request = h.requests.single()
        assertEquals(HttpMethod.Delete, request.method)
        assertEquals("/users/alice/notes", request.url.encodedPath)

        val gone = apiOver(loggedIn()) { respond("""{"message":"none"}""", HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoUserRepository(gone.api).deleteNote("alice")).error)
    }

    @Test
    fun theReasonsAreTheOnesTheApiListsInTheirOrder() {
        assertEquals(
            listOf("inappropriate-content", "harassment-and-aggression", "false-information", "privacy-violation", "spam-flood", "other"),
            ReportReason.entries.map { it.wire },
        )
    }

    @Test
    fun reportingAUserPostsTheTypeTheNameAndTheReason() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val result = HejtoReportRepository(h.api).report(ReportTarget.User("alice"), ReportReason.HarassmentAndAggression)
        assertEquals(ApiResult.Ok(Unit), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/reports", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals(
            JsonObject(
                mapOf(
                    "type" to JsonPrimitive("user"),
                    "identifier" to JsonPrimitive("alice"),
                    "reason" to JsonPrimitive("harassment-and-aggression"),
                ),
            ),
            request.bodyJson(),
        )
    }

    @Test
    fun reportingAPostAndACommentNameThemBySlugAndByUuid() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val repo = HejtoReportRepository(h.api)
        repo.report(ReportTarget.Post("moj-wpis"), ReportReason.SpamFlood)
        repo.report(ReportTarget.Comment("5b1c8a3e-aaaa-bbbb-cccc-123456789012"), ReportReason.FalseInformation)
        val (post, comment) = h.requests.map { it.bodyJson().jsonObject }
        assertEquals("post", (post["type"] as JsonPrimitive).content)
        assertEquals("moj-wpis", (post["identifier"] as JsonPrimitive).content)
        assertEquals("post_comment", (comment["type"] as JsonPrimitive).content)
        assertEquals("5b1c8a3e-aaaa-bbbb-cccc-123456789012", (comment["identifier"] as JsonPrimitive).content)
    }

    @Test
    fun theOtherReasonCarriesTheTextAndOnlyTheOtherReasonDoes() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val repo = HejtoReportRepository(h.api)
        repo.report(ReportTarget.User("alice"), ReportReason.Other, "  podszywa się pod mnie ")
        repo.report(ReportTarget.User("alice"), ReportReason.SpamFlood, "ignored text")
        val (other, spam) = h.requests.map { it.bodyJson().jsonObject }
        assertEquals("podszywa się pod mnie", (other["other"] as JsonPrimitive).content)
        assertNull(spam["other"])
    }

    @Test
    fun theOtherReasonNeedsATextAndTheTextHasALimit() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val repo = HejtoReportRepository(h.api)
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(repo.report(ReportTarget.User("a"), ReportReason.Other, "  ")).error)
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(repo.report(ReportTarget.User("a"), ReportReason.Other, null)).error)
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(repo.report(ReportTarget.User("a"), ReportReason.Other, "x".repeat(REPORT_TEXT_MAX_LENGTH + 1))).error)
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun aBlankTargetIsRefusedAndAGuestSendsNothing() = runTest {
        val h = apiOver(loggedIn()) { created() }
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoReportRepository(h.api).report(ReportTarget.Post(" "), ReportReason.SpamFlood)).error)
        val guest = apiOver { created() }
        assertEquals(ApiError.Unauthorized, assertIs<ApiResult.Err>(HejtoReportRepository(guest.api).report(ReportTarget.User("a"), ReportReason.SpamFlood)).error)
        assertTrue(h.requests.isEmpty() && guest.requests.isEmpty())
    }

    @Test
    fun theServersAnswersToAReportAreTheApiErrorsWithItsWords() = runTest {
        val refused = apiOver(loggedIn()) { respond("""{"errors":{"reason":["Wybierz powód."]}}""", HttpStatusCode.BadRequest, jsonHeaders) }
        val validation = assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoReportRepository(refused.api).report(ReportTarget.User("a"), ReportReason.SpamFlood)).error)
        assertEquals(listOf("Wybierz powód."), validation.fields["reason"])

        val forbidden = apiOver(loggedIn()) { respond("""{"message":"Konto zawieszone."}""", HttpStatusCode.Forbidden, jsonHeaders) }
        val err = assertIs<ApiResult.Err>(HejtoReportRepository(forbidden.api).report(ReportTarget.User("a"), ReportReason.SpamFlood))
        assertEquals(ApiError.Forbidden, err.error)
        assertEquals("Konto zawieszone.", err.detail)

        val missing = apiOver(loggedIn()) { respond("""{"message":"x"}""", HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoReportRepository(missing.api).report(ReportTarget.Post("p"), ReportReason.SpamFlood)).error)
    }

    @Test
    fun theBlockListAsksTheBlocksOfTheUserWithABearerAndAnAcceptedPageSize() = runTest {
        val h = apiOver(loggedIn()) {
            respond(
                """{"page":1,"limit":20,"pages":1,"total":2,"_embedded":{"items":[
                    {"blocker":{"username":"me"},"blocked":{"username":"troll","current_rank":"Sum"}},
                    {"blocker":{"username":"me"},"blocked":{"username":"spammer"}}]}}""",
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }
        val page: Page<BlockEntry> = assertIs<ApiResult.Ok<Page<BlockEntry>>>(HejtoUserRepository(h.api).blockedUsers("me", page = 1, pageSize = 15)).value
        assertEquals(listOf("troll", "spammer"), page.items.map { it.blockedUser?.username })
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/users/me/blocks", request.url.encodedPath)
        assertEquals("20", request.url.parameters["limit"], "15 snaps up to an accepted size")
        assertEquals("1", request.url.parameters["page"])
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun aBlockListEntryWithOnlyTheBlockerStillDecodes() = runTest {
        val h = apiOver(loggedIn()) {
            respond("""{"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":[{"blocker":{"username":"someone"}}]}}""", HttpStatusCode.OK, jsonHeaders)
        }
        val entry = assertIs<ApiResult.Ok<Page<BlockEntry>>>(HejtoUserRepository(h.api).blockedUsers("me")).value.items.single()
        assertEquals("someone", entry.blocker?.username)
        assertNull(entry.blockedUser)
    }

    @Test
    fun theBlockListNeedsALoginAndRefusesABlankName() = runTest {
        val guest = apiOver { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiError.Unauthorized, assertIs<ApiResult.Err>(HejtoUserRepository(guest.api).blockedUsers("me")).error)
        val h = apiOver(loggedIn()) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoUserRepository(h.api).blockedUsers(" ")).error)
        assertTrue(guest.requests.isEmpty() && h.requests.isEmpty())
    }

    @Test
    fun theBlockWritesStayAsTheyWereVerifiedAgainstTheSpec() = runTest {

        val h = apiOver(loggedIn()) { request -> if (request.method == HttpMethod.Delete) noContent() else created() }
        val repo = HejtoUserRepository(h.api)
        assertEquals(ApiResult.Ok(Unit), repo.block("alice"))
        assertEquals(ApiResult.Ok(Unit), repo.unblock("alice"))
        assertEquals(listOf(HttpMethod.Post, HttpMethod.Delete), h.requests.map { it.method })
    }
}
