package pl.hejtownik.core.livewatch.source

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiHarness
import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.VirtualClock
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.repo.fixture
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class HejtoLiveFetcherWireTest {

    private class Wire(
        val harness: ApiHarness,
        val fetcher: HejtoLiveFetcher,
        val feed: LiveFeed,
        val tokens: FakeTokenSource,
    )

    private fun wire(
        scope: TestScope,
        level: ModeratorLevel = ModeratorLevel.Moderator1,
        handler: MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): Wire {
        val tokens = FakeTokenSource(token = "TEST_TOKEN", outcome = RefreshOutcome.Refreshed("NEW_TOKEN"))
        val harness = apiOver(tokens) { request -> handler(this, request) }
        val feed = LiveFeed()
        val clock = VirtualClock(scope.testScheduler)
        val fetcher = HejtoLiveFetcher(liveReads(harness.api, clock) { level }, feed, clock, random = { 0.0 })
        return Wire(harness, fetcher, feed, tokens)
    }

    private fun MockRequestHandleScope.route(request: HttpRequestData): HttpResponseData = when (request.url.encodedPath) {
        "/posts" -> fixture("posts_page1_limit3.json")
        "/post-comments" -> fixture("user_comments_page1_limit3.json")
        "/reports" -> fixture("live_reports_pending_hand_made.json")
        "/users" -> respond("""{"page":1,"limit":5,"pages":1000,"total":1000,"_embedded":{"items":[]}}""", HttpStatusCode.OK, jsonHeaders)
        else -> respond("", HttpStatusCode.NotFound)
    }

    @Test
    fun theRecordedShapesDecodeIntoTheFeed() = runTest {
        val wire = wire(this) { route(it) }
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), wire.fetcher.fetch(LiveSource.Posts))
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), wire.fetcher.fetch(LiveSource.Comments))
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), wire.fetcher.fetch(LiveSource.Reports))
        assertEquals(3, wire.feed.posts.value.items.size)
        assertEquals(3, wire.feed.comments.value.items.size)
        assertTrue(wire.feed.comments.value.items.all { it.postSlug != null })
        val reports = wire.feed.reports.value
        assertEquals(14, reports.total)
        assertEquals(3, reports.items.size)
        assertEquals(listOf(false, true, false), reports.items.map { it.fromAutomoderator })
        assertEquals(87, reports.items.first().botConfidence)
        assertEquals("resolved", reports.items.first().botDecision)
    }

    @Test
    fun theSecondReadOfTheSameRecordedPageIsNotNews() = runTest {
        val wire = wire(this) { route(it) }
        wire.fetcher.fetch(LiveSource.Posts)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), wire.fetcher.fetch(LiveSource.Posts))
        assertEquals(3, wire.feed.posts.value.items.size)
    }

    @Test
    fun theUsersCounterIsReadAsACappedTotal() = runTest {
        val wire = wire(this) { route(it) }
        wire.fetcher.fetch(LiveSource.UsersTotal)
        val reading = wire.feed.counters.value.getValue(LiveCounter.UsersTotal)
        assertEquals(1000, reading.value)
        assertTrue(reading.capped)
    }

    @Test
    fun everyRequestIsAGetWithTheBearerAndNoSessionRefresh() = runTest {
        val wire = wire(this) { route(it) }
        listOf(LiveSource.Reports, LiveSource.Posts, LiveSource.Comments, LiveSource.ReportsBot, LiveSource.Posts24h, LiveSource.UsersTotal)
            .forEach { wire.fetcher.fetch(it) }
        assertEquals(6, wire.harness.requests.size)
        assertTrue(wire.harness.requests.all { it.method.value == "GET" })
        assertTrue(wire.harness.requests.all { it.headers[HttpHeaders.Authorization] == "Bearer TEST_TOKEN" })
        assertTrue(wire.tokens.refreshCalls.isEmpty())
    }

    @Test
    fun belowModeratorTheWireStaysSilent() = runTest {
        val wire = wire(this, ModeratorLevel.User) { route(it) }
        LiveSource.entries.forEach { assertEquals(FetchOutcome.Forbidden(requests = 0), wire.fetcher.fetch(it)) }
        assertTrue(wire.harness.requests.isEmpty())
    }

    @Test
    fun a401IsReportedToTheSchedulerOnceWithoutTheFetcherRefreshingAnything() = runTest {
        val wire = wire(this) { respond("", HttpStatusCode.Unauthorized) }
        assertEquals(FetchOutcome.Unauthorized(requests = 1), wire.fetcher.fetch(LiveSource.Comments))
        assertEquals(1, wire.harness.requests.size)
        assertTrue(wire.tokens.refreshCalls.isEmpty())
    }

    @Test
    fun a403OnTheCommentStreamIsForbiddenSoThatSourceCanHide() = runTest {
        val wire = wire(this) { respond("""{"title":"Forbidden"}""", HttpStatusCode.Forbidden, jsonHeaders) }
        assertEquals(FetchOutcome.Forbidden(requests = 1), wire.fetcher.fetch(LiveSource.Comments))
    }

    @Test
    fun a429WithRetryAfterIsHandedToTheSchedulerWithoutAnyWaitOrRetry() = runTest {
        val wire = wire(this) { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "20")) }
        val outcome = wire.fetcher.fetch(LiveSource.Posts)
        assertIs<FetchOutcome.RateLimited>(outcome)
        assertEquals(1, outcome.requests)
        assertEquals(1, wire.harness.requests.size)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun aChallengePageBacksOffInsteadOfParkingTheSource() = runTest {
        val wire = wire(this) { respond("<html>check</html>", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html")) }
        assertEquals(FetchOutcome.RateLimited(5.minutes, requests = 1), wire.fetcher.fetch(LiveSource.Reports))
    }

    @Test
    fun anUnexpectedEnvelopeIsBadShapeAndNeverACrash() = runTest {
        val pageSources = listOf(LiveSource.Reports, LiveSource.Posts, LiveSource.Comments, LiveSource.Decisions)
        val bodies = mapOf(
            "{}" to LiveSource.entries.toList(),
            "[]" to LiveSource.entries.toList(),
            """{"total":1}""" to pageSources,
            """{"_embedded":{"items":[]}}""" to LiveSource.entries.toList(),
            """{"total":"x","_embedded":{"items":[]}}""" to LiveSource.entries.toList(),
        )
        for ((body, sources) in bodies) {
            val wire = wire(this) { respond(body, HttpStatusCode.OK, jsonHeaders) }
            sources.forEach { source -> assertIs<FetchOutcome.BadShape>(wire.fetcher.fetch(source), "$source $body") }
            assertTrue(wire.feed.posts.value.items.isEmpty())
            assertTrue(wire.feed.comments.value.items.isEmpty())
            assertTrue(wire.feed.reports.value.items.isEmpty())
            assertTrue(wire.feed.decisions.value.items.isEmpty())
        }
    }

    @Test
    fun anUnreadableItemIsSkippedAndCountedAndDoesNotParkTheSource() = runTest {
        val items = """{"uuid":5},"x",{"uuid":"ok-1","slug":"s","author":{"username":"a"},"created_at":"2026-12-20T10:00:00+01:00"}"""
        val wire = wire(this) { respond("""{"page":1,"limit":10,"pages":1,"total":3,"_embedded":{"items":[$items]}}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), wire.fetcher.fetch(LiveSource.Posts))
        assertEquals(listOf("ok-1"), wire.feed.posts.value.items.map { it.uuid })
        assertEquals(2L, wire.fetcher.skippedItems)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), wire.fetcher.fetch(LiveSource.Reports))
    }

    @Test
    fun aPostWithAnUnreadableDateIsKeptDatedNow() = runTest {
        val item = """{"uuid":"u1","slug":"s","author":{"username":"a"},"created_at":"garbage"}"""
        val wire = wire(this) { respond("""{"page":1,"limit":10,"pages":1,"total":1,"_embedded":{"items":[$item]}}""", HttpStatusCode.OK, jsonHeaders) }
        wire.fetcher.fetch(LiveSource.Posts)
        assertEquals(listOf("u1"), wire.feed.posts.value.items.map { it.uuid })
        assertEquals(0L, wire.fetcher.skippedItems)
    }

    @Test
    fun aBodyNestedThousandsOfLevelsDeepIsADecodingErrorNotAStackOverflow() = runTest {
        val depth = 20_000
        val body = """{"total":1,"_embedded":{"items":[""" + "[".repeat(depth) + "]".repeat(depth) + "]}}"
        val wire = wire(this) { respond(body, HttpStatusCode.OK, jsonHeaders) }
        LiveSource.entries.forEach { assertIs<FetchOutcome.BadShape>(wire.fetcher.fetch(it), "$it") }
    }

    @Test
    fun aBracketInsideAStringIsNotNesting() = runTest {
        val text = "[".repeat(500)
        val item = """{"uuid":"u1","slug":"s","title":"$text","author":{"username":"a"},"created_at":"2026-12-20T10:00:00+01:00"}"""
        val wire = wire(this) { respond("""{"page":1,"limit":10,"pages":1,"total":1,"_embedded":{"items":[$item]}}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), wire.fetcher.fetch(LiveSource.Posts))
        assertEquals(1, wire.feed.posts.value.items.size)
    }

    @Test
    fun aServerErrorIsUnavailableNotOffline() = runTest {
        val wire = wire(this) { respond("", HttpStatusCode.BadGateway) }
        assertEquals(FetchOutcome.Unavailable(offline = false, requests = 1), wire.fetcher.fetch(LiveSource.Posts))
    }

    @Test
    fun theDecisionsReadsTheResolvedThenTheRejectedListWithTheSpacing() = runTest {
        val wire = wire(this) { respond("""{"page":1,"limit":20,"pages":1,"total":0,"_embedded":{"items":[]}}""", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 2), wire.fetcher.fetch(LiveSource.Decisions))
        assertEquals(listOf("resolved", "rejected"), wire.harness.requests.map { it.url.parameters["status"] })
        assertTrue(testScheduler.currentTime >= 600)
    }
}
