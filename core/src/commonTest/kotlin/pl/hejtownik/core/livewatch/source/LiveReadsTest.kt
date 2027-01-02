package pl.hejtownik.core.livewatch.source

import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.model.ReportStatus
import pl.hejtownik.core.repo.BEARER
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveReadsTest {

    private val emptyPage = """{"page":1,"limit":10,"pages":3,"total":27,"_embedded":{"items":[]}}"""

    private fun reads(
        level: ModeratorLevel = ModeratorLevel.Moderator1,
        tokens: FakeTokenSource = FakeTokenSource(token = "TEST_TOKEN"),
        handler: MockRequestHandler = { respond(emptyPage, HttpStatusCode.OK, jsonHeaders) },
    ) = apiOver(tokens, handler = handler).let { it to liveReads(it.api) { level } }

    @Test
    fun belowModeratorNothingIsSentForAnyRead() = runTest {
        val (h, reads) = reads(ModeratorLevel.User)
        assertTrue(!reads.permitted)
        val answers = listOf(
            reads.newestPosts(1, 10), reads.newestComments(1, 30), reads.pendingReports(10), reads.botPendingTotal(),
            reads.decided(ReportStatus.Resolved, 20), reads.posts24hTotal(), reads.usersTotal(),
        )
        answers.forEach { assertEquals(ApiError.Forbidden, (it as ApiResult.Err).error) }
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun newestPostsAsksForTheStaffViewWithTheBlockFiltersOff() = runTest {
        val (h, reads) = reads()
        reads.newestPosts(2, 30)
        val request = h.requests.single()
        val q = request.url.parameters
        assertEquals("/posts", request.url.encodedPath)
        assertEquals("p.createdAt", q["orderBy"])
        assertEquals("desc", q["orderDir"])
        assertEquals("3h", q["period"])
        listOf("showNsfw", "showControversial", "showWarContent").forEach { assertEquals("1", q[it], it) }
        listOf("excludeBlockedUsers", "excludeBlockedTags", "excludeBlockedCommunities").forEach { assertEquals("0", q[it], it) }
        assertEquals("2", q["page"])
        assertEquals("30", q["limit"])
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun newestCommentsIsTheGlobalStream() = runTest {
        val (h, reads) = reads()
        reads.newestComments(1, 30)
        val request = h.requests.single()
        assertEquals("/post-comments", request.url.encodedPath)
        assertEquals("c.createdAt", request.url.parameters["orderBy"])
        assertEquals("desc", request.url.parameters["orderDir"])
        assertEquals("30", request.url.parameters["limit"])
        assertNull(request.url.parameters["post"])
        assertNull(request.url.parameters["author"])
    }

    @Test
    fun theReportQueriesAreTheSpecOnes() = runTest {
        val (h, reads) = reads()
        reads.pendingReports(12)
        reads.decided(ReportStatus.Resolved, 20)
        reads.decided(ReportStatus.Rejected, 20)
        val (pending, resolved, rejected) = h.requests.map { it.url.parameters }
        assertEquals("pending", pending["status"])
        assertEquals("r.createdAt", pending["orderBy"])
        assertEquals("20", pending["limit"])
        assertEquals("resolved", resolved["status"])
        assertEquals("r.decidedAt", resolved["orderBy"])
        assertEquals("desc", resolved["orderDir"])
        assertEquals("rejected", rejected["status"])
        assertTrue(h.requests.all { it.url.encodedPath == "/reports" })
    }

    @Test
    fun theCountersReadOnlyTheTotalAndNeverTheItems() = runTest {
        val garbage = """{"page":1,"limit":5,"pages":9,"total":412,"_embedded":{"items":[{"nonsense":true},"x",7]}}"""
        val (h, reads) = reads { respond(garbage, HttpStatusCode.OK, jsonHeaders) }
        assertEquals(412, (reads.botPendingTotal() as ApiResult.Ok).value)
        assertEquals(412, (reads.posts24hTotal() as ApiResult.Ok).value)
        assertEquals(412, (reads.usersTotal() as ApiResult.Ok).value)
        val (bot, posts, users) = h.requests
        assertEquals("automoderator", bot.url.parameters["source"])
        assertEquals("pending", bot.url.parameters["status"])
        assertEquals("5", bot.url.parameters["limit"])
        assertEquals("24h", posts.url.parameters["period"])
        assertEquals("/users", users.url.encodedPath)
    }

    @Test
    fun aTotalThatIsMissingOrNotACountIsADecodingError() = runTest {
        listOf("""{"page":1}""", """{"total":"many"}""", """{"total":-3}""", """[]""").forEach { body ->
            val (_, reads) = reads { respond(body, HttpStatusCode.OK, jsonHeaders) }
            assertIs<ApiError.Decoding>((reads.usersTotal() as ApiResult.Err).error, body)
        }
    }

    @Test
    fun a401IsNeverRefreshedHereAndSendsOneRequest() = runTest {
        val tokens = FakeTokenSource(token = "TEST_TOKEN", outcome = RefreshOutcome.Refreshed("NEW_TOKEN"))
        val (h, reads) = reads(tokens = tokens) { respond("", HttpStatusCode.Unauthorized) }
        assertEquals(ApiError.Unauthorized, (reads.newestComments(1, 30) as ApiResult.Err).error)
        assertEquals(ApiError.Unauthorized, (reads.usersTotal() as ApiResult.Err).error)
        assertEquals(2, h.requests.size)
        assertTrue(tokens.refreshCalls.isEmpty())
    }

    @Test
    fun a429IsHandedBackAtOnceWithoutWaitingOrRetrying() = runTest {
        val (h, reads) = reads { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1")) }
        val error = (reads.pendingReports(10) as ApiResult.Err).error
        assertIs<ApiError.RateLimited>(error)
        assertEquals(1, h.requests.size)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun aPageOfHtmlInPlaceOfJsonIsAChallenge() = runTest {
        val (_, reads) = reads { respond("<html>check</html>", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html")) }
        assertEquals(ApiError.Challenge, (reads.newestPosts(1, 10) as ApiResult.Err).error)
        assertEquals(ApiError.Challenge, (reads.usersTotal() as ApiResult.Err).error)
    }

    @Test
    fun a403IsForbidden() = runTest {
        val (_, reads) = reads { respond("""{"title":"no"}""", HttpStatusCode.Forbidden, jsonHeaders) }
        assertEquals(ApiError.Forbidden, (reads.newestComments(1, 30) as ApiResult.Err).error)
    }
}
