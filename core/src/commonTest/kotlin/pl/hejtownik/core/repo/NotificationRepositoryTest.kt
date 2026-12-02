package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Notification
import pl.hejtownik.core.model.PostNotification
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class NotificationRepositoryTest {

    private val page = """
        {"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":[
          {"uuid":"n1","type":"comment","created_at":"2026-10-01T14:22:14+02:00","excerpt":"bob commented","sender":{"username":"bob"},"future_field":42}]}}
    """.trimIndent()

    @Test
    fun listReadsMyNotificationsWithTheBearerAndKeepsTheRawObject() = runTest {
        val h = apiOver(loggedIn()) { respond(page, HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoNotificationRepository(h.api).list()

        val notifications: Page<Notification> = assertIs<ApiResult.Ok<Page<Notification>>>(result).value
        val n = notifications.items.single()
        assertEquals("n1", n.uuid)
        assertEquals("bob", n.sender?.username)
        assertEquals(JsonPrimitive(42), assertNotNull(n.raw)["future_field"], "unknown fields survive in raw")
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/account/notifications", request.url.encodedPath)
        assertEquals("type=my&page=1&limit=20", request.url.encodedQuery)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun aListWithoutRefreshNeverAsksTheTokenSourceOnA401OrA403() = runTest {
        for (status in listOf(HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden)) {
            val tokens = FakeTokenSource(token = "TEST_TOKEN", outcome = RefreshOutcome.Refreshed("OTHER"))
            val h = apiOver(tokens) { respond("{}", status, jsonHeaders) }
            val result = HejtoNotificationRepository(h.api).list(refreshOn401 = false)
            assertIs<ApiResult.Err>(result)
            assertEquals(emptyList(), tokens.refreshCalls, "$status: the worker's feed call must never reach refreshAfterUnauthorized")
            assertEquals(1, h.requests.size, "$status: no retry")
        }
    }

    @Test
    fun aDefaultListStillRefreshesOnA401() = runTest {
        val tokens = FakeTokenSource(token = "OLD", outcome = RefreshOutcome.Refreshed("NEW"))
        val h = apiOver(tokens) { respond("{}", HttpStatusCode.Unauthorized, jsonHeaders) }
        HejtoNotificationRepository(h.api).list()
        assertEquals("OLD", tokens.refreshCalls.first(), "an ordinary call refreshes once on a 401")
    }

    @Test
    fun listCanAskForTheFollowedKindAndAnotherPage() = runTest {
        val h = apiOver(loggedIn()) { respond(page, HttpStatusCode.OK, jsonHeaders) }
        HejtoNotificationRepository(h.api).list(page = 2, scope = NotificationScope.Followed, pageSize = 10)
        assertEquals("type=followed&page=2&limit=10", h.requests.single().url.encodedQuery)
    }

    @Test
    fun theNotificationPageSizeIsSnappedToTheValuesTheApiAccepts() = runTest {

        val expected = mapOf(0 to "5", 7 to "10", 15 to "20", 30 to "50", 500 to "50")
        for ((requested, sent) in expected) {
            val h = apiOver(loggedIn()) { respond(page, HttpStatusCode.OK, jsonHeaders) }
            HejtoNotificationRepository(h.api).list(pageSize = requested)
            assertEquals(sent, h.requests.single().url.parameters["limit"], "pageSize=$requested")
        }
    }

    @Test
    fun listWithoutALoginIsUnauthorizedAndSendsNothing() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { respond(page, HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoNotificationRepository(h.api).list())
        assertEquals(0, h.requests.size)
    }

    @Test
    fun listWithARejectedTokenMatchesTheRecorded401() = runTest {
        val h = apiOver(FakeTokenSource("T", RefreshOutcome.LoggedOut)) { respond(readFixture("error_401_empty.json"), HttpStatusCode.Unauthorized) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoNotificationRepository(h.api).list())
    }

    @Test
    fun aNotificationShapeTheModelDoesNotUnderstandIsADecodingErrorNotAnException() = runTest {
        val h = apiOver(loggedIn()) {
            respond("""{"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":[{"id":7}]}}""", HttpStatusCode.OK, jsonHeaders)
        }
        assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(HejtoNotificationRepository(h.api).list()).error)
    }

    @Test
    fun markAllReadPutsToTheReadEndpointWithABearerAndNoBody() = runTest {
        val h = apiOver(loggedIn()) { noContent() }

        assertEquals(ApiResult.Ok(Unit), HejtoNotificationRepository(h.api).markAllRead())

        val request = h.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("/account/notifications/all/read", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertIs<OutgoingContent.NoContent>(request.body)
    }

    @Test
    fun markAllReadNeedsALogin() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { noContent() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoNotificationRepository(h.api).markAllRead())
        assertEquals(0, h.requests.size)
    }

    private fun bodyOf(request: io.ktor.client.request.HttpRequestData): kotlinx.serialization.json.JsonObject =
        kotlinx.serialization.json.Json.parseToJsonElement(request.bodyText()) as kotlinx.serialization.json.JsonObject

    @Test
    fun markReadPutsTheUuidsToTheReadEndpointAsJsonWithABearer() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"marked":2}""", HttpStatusCode.OK, jsonHeaders) }

        assertEquals(ApiResult.Ok(2), HejtoNotificationRepository(h.api).markRead(listOf("u-1", "u-2")))

        val request = h.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("/account/notifications/read", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        val body = bodyOf(request)
        assertEquals(listOf("u-1", "u-2"), (body["notifications"] as kotlinx.serialization.json.JsonArray).map { (it as JsonPrimitive).content })
        assertEquals(setOf("notifications"), body.keys)
    }

    @Test
    fun markReadToleratesAnEmptyOrUnexpectedSuccessBody() = runTest {

        val empty = apiOver(loggedIn()) { noContent() }
        assertEquals(ApiResult.Ok(null), HejtoNotificationRepository(empty.api).markRead(listOf("u-1")))
        val odd = apiOver(loggedIn()) { respond("""{"something":"else"}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(null), HejtoNotificationRepository(odd.api).markRead(listOf("u-1")))
        val wrongType = apiOver(loggedIn()) { respond("""{"marked":"two"}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(null), HejtoNotificationRepository(wrongType.api).markRead(listOf("u-1")))
        val notAnObject = apiOver(loggedIn()) { respond("[1]", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(null), HejtoNotificationRepository(notAnObject.api).markRead(listOf("u-1")))
    }

    @Test
    fun markReadReportsHowManyTheServerMarkedIncludingZero() = runTest {
        val none = apiOver(loggedIn()) { respond("""{"marked":0}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(0), HejtoNotificationRepository(none.api).markRead(listOf("a-group-uuid")))
    }

    @Test
    fun markReadWithNothingToMarkSendsNothing() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"marked":0}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(null), HejtoNotificationRepository(h.api).markRead(emptyList()))
        assertEquals(ApiResult.Ok(null), HejtoNotificationRepository(h.api).markRead(listOf("  ")))
        assertEquals(0, h.requests.size)
    }

    @Test
    fun markReadNeedsALoginAndReportsServerFailures() = runTest {
        val guest = apiOver(FakeTokenSource(token = null)) { noContent() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoNotificationRepository(guest.api).markRead(listOf("u-1")))
        assertEquals(0, guest.requests.size)

        val broken = apiOver(loggedIn()) { respond("{}", HttpStatusCode.InternalServerError, jsonHeaders) }
        assertIs<ApiResult.Err>(HejtoNotificationRepository(broken.api).markRead(listOf("u-1")))
    }

    @Test
    fun markPostReadSendsThePostSlugWithoutAScopeByDefault() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"marked":3}""", HttpStatusCode.OK, jsonHeaders) }

        assertEquals(ApiResult.Ok(3), HejtoNotificationRepository(h.api).markPostRead("moj-wpis"))

        val request = h.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("/account/notifications/read", request.url.encodedPath)
        val body = bodyOf(request)
        assertEquals(JsonPrimitive("moj-wpis"), body["post"])
        assertEquals(setOf("post"), body.keys)
    }

    @Test
    fun markPostReadCanNarrowItToTheNotificationsAboutThePostItself() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        HejtoNotificationRepository(h.api).markPostRead("moj-wpis", scopePostOnly = true)
        val body = bodyOf(h.requests.single())
        assertEquals(JsonPrimitive("post"), body["scope"])
    }

    @Test
    fun markPostReadRejectsABlankSlugWithoutARequest() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        assertIs<ApiResult.Err>(HejtoNotificationRepository(h.api).markPostRead("  "))
        assertEquals(0, h.requests.size)
    }

    private val postPage = """
        {"page":1,"limit":20,"pages":1,"total":2,"_embedded":{"items":[
          {"uuid":"n1","comment_uuid":"c-1","type":"post_comment","resource_name":"comment","resource_action":"create","excerpt":"hej","created_at":"2026-10-01T14:22:14+02:00","sender":{"username":"bob"},"future":1},
          {"uuid":"n2","type":"post_like","created_at":"2026-10-01T14:23:14+02:00"}]}}
    """.trimIndent()

    @Test
    fun forPostAsksForTheNewNotificationsOfOnePostWithTheBearerAndReadsTheFlatCommentUuid() = runTest {
        val h = apiOver(loggedIn()) { respond(postPage, HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoNotificationRepository(h.api).forPost("moj-wpis")

        val items = assertIs<ApiResult.Ok<Page<PostNotification>>>(result).value.items
        assertEquals(listOf("c-1", null), items.map { it.commentUuid })
        assertEquals(listOf("n1", "n2"), items.map { it.uuid })
        assertEquals("post_comment", items.first().type)
        assertEquals("hej", items.first().excerpt)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/account/notifications/posts/moj-wpis", request.url.encodedPath)
        assertEquals("status=new&page=1&limit=20", request.url.encodedQuery)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun forPostCanAskForTheReadOnesAndSnapsThePageSize() = runTest {
        val h = apiOver(loggedIn()) { respond(postPage, HttpStatusCode.OK, jsonHeaders) }
        HejtoNotificationRepository(h.api).forPost("moj-wpis", status = "read", page = 3, pageSize = 7)
        assertEquals("status=read&page=3&limit=10", h.requests.single().url.encodedQuery)
    }

    @Test
    fun forPostEncodesTheSlugAsOnePathSegmentAndRejectsABlankOne() = runTest {
        val h = apiOver(loggedIn()) { respond(postPage, HttpStatusCode.OK, jsonHeaders) }
        HejtoNotificationRepository(h.api).forPost("a/b")
        assertEquals("/account/notifications/posts/a%2Fb", h.requests.single().url.encodedPath)

        val blank = apiOver(loggedIn()) { respond(postPage, HttpStatusCode.OK, jsonHeaders) }
        assertIs<ApiResult.Err>(HejtoNotificationRepository(blank.api).forPost("  "))
        assertEquals(0, blank.requests.size)
    }

    @Test
    fun forPostWithoutALoginIsUnauthorizedAndSendsNothing() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { respond(postPage, HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoNotificationRepository(h.api).forPost("moj-wpis"))
        assertEquals(0, h.requests.size)
    }

    @Test
    fun forPostKeepsAnItemWithoutATypeOrATimestampSoOneOddItemDoesNotFailThePage() = runTest {

        val h = apiOver(loggedIn()) {
            respond(
                """{"page":1,"limit":20,"pages":1,"total":3,"_embedded":{"items":[
                  {"uuid":"n1","comment_uuid":"c-1"},
                  {"uuid":"n2","type":"post_comment","created_at":"not a date","comment_uuid":"c-2"},
                  {"uuid":"n3","type":7,"created_at":"2026-10-01T14:22:14+02:00"}]}}""",
                HttpStatusCode.OK, jsonHeaders,
            )
        }
        val items = assertIs<ApiResult.Ok<Page<PostNotification>>>(HejtoNotificationRepository(h.api).forPost("p")).value.items
        assertEquals(listOf("c-1", "c-2", null), items.map { it.commentUuid })

        assertEquals(listOf(null, "post_comment", "7"), items.map { it.type })
        assertEquals(listOf(false, false, true), items.map { it.createdAt != null })
    }

    @Test
    fun forPostToleratesAWrongTypedCommentUuid() = runTest {
        val h = apiOver(loggedIn()) {
            respond(
                """{"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":[{"uuid":"n1","type":"x","created_at":"2026-10-01T14:22:14+02:00","comment_uuid":{"a":1}}]}}""",
                HttpStatusCode.OK, jsonHeaders,
            )
        }
        val items = assertIs<ApiResult.Ok<Page<PostNotification>>>(HejtoNotificationRepository(h.api).forPost("p")).value.items
        assertEquals(null, items.single().commentUuid)
    }
}
