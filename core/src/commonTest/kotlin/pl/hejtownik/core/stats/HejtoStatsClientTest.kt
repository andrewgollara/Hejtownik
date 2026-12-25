package pl.hejtownik.core.stats

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.createHejtoHttpClient
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.core.testing.readFixture
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val UA = "Hejtownik/0.1.0 (test)"
private const val HOUR = 3_600_000L
private const val MINUTE = 60_000L

private val htmlHeaders = headersOf(HttpHeaders.ContentType, "text/html; charset=UTF-8")

private fun MockRequestHandleScope.html(body: String, status: HttpStatusCode = HttpStatusCode.OK): HttpResponseData =
    respond(body, status, htmlHeaders)

private fun MockRequestHandleScope.site(request: HttpRequestData): HttpResponseData {
    val path = request.url.encodedPath
    return when {
        path == "/stats/latest-achievements" -> html(readFixture("hejtostats_latest_achievements.html"))
        path.startsWith("/stats/user/") -> html(readFixture("hejtostats_user.html").replace("rider_one", path.removePrefix("/stats/user/")))
        path.startsWith("/stats/posts/") -> html(readFixture("hejtostats_posts.html").replace("rider_one", path.removePrefix("/stats/posts/")))
        path.endsWith("/check") -> html(readFixture("hejtostats_check.html"))
        else -> html(readFixture("hejtostats_ranking_month.html"))
    }
}

private class Rig(
    val limits: StatsLimitsStore = MemoryStatsLimitsStore(),
    val logger: CoreLogger = CoreLogger.None,
    var heldOff: Long? = null,
    handler: MockRequestHandler = { request -> site(request) },
) {
    var t = 1_800_000_000_000L
    val engine = MockEngine(handler)
    val stats = HejtoStatsClient(
        client = createHejtoHttpClient(engine),
        userAgent = UA,
        limits = limits,
        holdOff = { heldOff },
        logger = logger,
        now = { t },
    )
    val requests get() = engine.requestHistory
    val paths get() = requests.map { it.url.encodedPath }
}

class HejtoStatsClientTest {



    @Test
    fun aRankingRequestIsAPlainGuestGetWithTheAppsOwnUserAgent() = runTest {
        val rig = Rig()
        val result = rig.stats.ranking("rowerowyrownik")
        assertIs<StatsResult.Ok<RankingPage>>(result)
        val request = rig.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("https://hejtostats.pl/rowerowyrownik/month", request.url.toString())
        assertEquals(UA, request.headers[HttpHeaders.UserAgent])
        assertEquals("pl-PL", request.headers[HttpHeaders.AcceptLanguage])
        assertTrue(request.headers[HttpHeaders.Accept]!!.startsWith("text/html"))
        for (never in listOf(HttpHeaders.Cookie, HttpHeaders.Authorization, HttpHeaders.Referrer, HttpHeaders.Origin)) {
            assertNull(request.headers[never], never)
        }
    }

    @Test
    fun aSetCookieOfTheSiteIsNeverSentBack() = runTest {
        val rig = Rig(handler = { respond(readFixture("hejtostats_ranking_month.html"), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("text/html"), HttpHeaders.SetCookie to listOf("StatsByMarvin=abc; Secure"))) })
        rig.stats.ranking("rowerowyrownik")
        rig.stats.ranking("sztafeta")
        assertTrue(rig.requests.all { it.headers[HttpHeaders.Cookie] == null })
    }

    @Test
    fun routesAreBuiltFromValidatedParts() = runTest {
        val rig = Rig()
        rig.stats.ranking("rowerowyrownik", StatsPeriod.Month(2026, 11))
        rig.stats.ranking("rowerowyrownik", StatsPeriod.Month(2026, 1))
        rig.stats.ranking("rowerowyrownik", StatsPeriod.CurrentYear)
        rig.stats.ranking("rowerowyrownik", StatsPeriod.Year(2025))
        rig.stats.ranking("#RowerowyRownik", StatsPeriod.CurrentMonth, StatsComparison.SameMonthLastYear)
        rig.stats.check("rowerowyrownik")
        rig.stats.latestAchievements()
        rig.stats.user("Rider.Two")
        rig.stats.posts("@rider_one")
        assertEquals(
            listOf(
                "/rowerowyrownik/month/2026/11", "/rowerowyrownik/month/2026/01", "/rowerowyrownik/year", "/rowerowyrownik/year/2025",
                "/rowerowyrownik/month", "/rowerowyrownik/check", "/stats/latest-achievements", "/stats/user/Rider.Two", "/stats/posts/rider_one",
            ),
            rig.paths,
        )
        assertEquals("year", rig.requests[4].url.parameters["comparison"])
        assertEquals(1, rig.requests.count { it.url.parameters.contains("comparison") })
    }

    @Test
    fun theNonAsciiTagGoesOutPercentEncodedWhateverWayItWasWritten() = runTest {
        val rig = Rig()
        rig.stats.ranking("bębensmalcu")
        rig.stats.ranking("bebensmalcu", StatsPeriod.CurrentYear)
        assertEquals(listOf("/b%C4%99bensmalcu/month", "/b%C4%99bensmalcu/year"), rig.paths)
    }

    @Test
    fun anUnknownTagIsAskedForLikeAKnownOne() = runTest {
        val rig = Rig(handler = { html("""<table aria-label="Podsumowanie tagu #nowywyzwaniaznikad - 2026-12"><tbody></tbody></table>""") })
        assertIs<StatsResult.Ok<RankingPage>>(rig.stats.ranking("nowywyzwaniaznikad"))
        assertEquals(listOf("/nowywyzwaniaznikad/month"), rig.paths)
    }

    @Test
    fun badArgumentsNeverReachTheNetwork() = runTest {
        val rig = Rig()
        val badTags = listOf("", "#", "../x", "a b", "a/b", "a?b", "a%2Fb", "x".repeat(41), "ta\ng", "<script>", "\u0000")
        for (tag in badTags) assertIs<StatsError.InvalidRequest>((rig.stats.ranking(tag) as StatsResult.Err).error, tag)
        for (tag in badTags) assertIs<StatsError.InvalidRequest>((rig.stats.check(tag) as StatsResult.Err).error, tag)
        val badUsers = listOf("", "a/b", "a b", "x?y", "a%2Fb", "..", "é", "x".repeat(65), "user\r\nHost: evil")
        for (name in badUsers) {
            assertIs<StatsError.InvalidRequest>((rig.stats.user(name) as StatsResult.Err).error, name)
            assertIs<StatsError.InvalidRequest>((rig.stats.posts(name) as StatsResult.Err).error, name)
        }
        for (period in listOf(StatsPeriod.Month(2026, 0), StatsPeriod.Month(2026, 13), StatsPeriod.Month(1999, 5), StatsPeriod.Year(1999), StatsPeriod.Year(2101))) {
            assertIs<StatsError.InvalidRequest>((rig.stats.ranking("rowerowyrownik", period) as StatsResult.Err).error, period.toString())
        }
        assertEquals(emptyList(), rig.requests)
    }

    @Test
    fun onlyEverGetRequestsToTheOneHost() = runTest {
        val rig = Rig()
        rig.stats.ranking("rowerowyrownik")
        rig.stats.user("x_y")
        rig.stats.posts("x_y")
        rig.stats.latestAchievements()
        rig.stats.check("sztafeta")
        assertTrue(rig.requests.all { it.method == HttpMethod.Get && it.url.host == "hejtostats.pl" && it.url.protocol.name == "https" })
        assertTrue(rig.requests.all { it.url.fragment.isEmpty() })
    }



    @Test
    fun resultsAreParsedPages() = runTest {
        val rig = Rig()
        val ranking = (rig.stats.ranking("rowerowyrownik") as StatsResult.Ok).value
        assertEquals(4, ranking.rows.size)
        val user = (rig.stats.user("rider_one") as StatsResult.Ok).value
        assertEquals("Lider", user.badge)
        val achievements = (rig.stats.latestAchievements() as StatsResult.Ok).value
        assertEquals(3, achievements.size)
        val check = (rig.stats.check("rowerowyrownik") as StatsResult.Ok).value
        assertEquals(false, check.balanced)
        val posts = (rig.stats.posts("rider_one") as StatsResult.Ok).value
        assertEquals(2, posts.size)
    }



    @Test
    fun aHomePageAnswer200ForAnUnknownRouteIsNotFound() = runTest {
        val rig = Rig(handler = { html(readFixture("hejtostats_notfound_home.html")) })
        assertEquals(StatsError.NotFound, (rig.stats.ranking("sztafeta") as StatsResult.Err).error)
        assertEquals(StatsError.NotFound, (rig.stats.user("nobody") as StatsResult.Err).error)
        assertEquals(StatsError.NotFound, (rig.stats.posts("nobody") as StatsResult.Err).error)
        assertEquals(StatsError.NotFound, (rig.stats.latestAchievements() as StatsResult.Err).error)
        assertEquals(StatsError.NotFound, (rig.stats.check("sztafeta") as StatsResult.Err).error)
    }

    @Test
    fun aRealNotFoundStatusIsNotFoundToo() = runTest {
        val rig = Rig(handler = { html("<html>nope</html>", HttpStatusCode.NotFound) })
        assertEquals(StatsError.NotFound, (rig.stats.user("nobody") as StatsResult.Err).error)

        assertIs<StatsResult.Err>(rig.stats.user("nobody_two"))
        assertEquals(2, rig.requests.size)
    }

    @Test
    fun aBodyThatIsNotHtmlIsUnrecognised() = runTest {
        val rig = Rig(handler = { respond("""{"a":1}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) })
        assertEquals(StatsError.Unrecognised, (rig.stats.ranking("rowerowyrownik") as StatsResult.Err).error)
        val plain = Rig(handler = { respond("hello", HttpStatusCode.OK) })
        assertEquals(StatsError.Unrecognised, (plain.stats.latestAchievements() as StatsResult.Err).error)
    }

    @Test
    fun anOversizedBodyIsTooLarge() = runTest {
        val rig = Rig(handler = { html("<p>" + "x".repeat(3 * 1024 * 1024) + "</p>") })
        assertEquals(StatsError.TooLarge, (rig.stats.ranking("rowerowyrownik") as StatsResult.Err).error)
    }

    @Test
    fun aRedirectIsNeverFollowed() = runTest {
        val rig = Rig(handler = { respond("", HttpStatusCode.MovedPermanently, headersOf(HttpHeaders.Location, "https://evil.example/")) })
        assertEquals(StatsError.Unexpected(301), (rig.stats.ranking("rowerowyrownik") as StatsResult.Err).error)
        assertEquals(1, rig.requests.size)
    }



    @Test
    fun aRankingOfAnotherPeriodThanAskedForIsNotFound() = runTest {

        val rig = Rig()
        assertEquals(StatsError.NotFound, (rig.stats.ranking("rowerowyrownik", StatsPeriod.Month(2030, 1)) as StatsResult.Err).error)
        assertEquals(StatsError.NotFound, (rig.stats.ranking("rowerowyrownik", StatsPeriod.Month(2026, 11)) as StatsResult.Err).error)
        assertIs<StatsResult.Ok<RankingPage>>(rig.stats.ranking("rowerowyrownik", StatsPeriod.Month(2026, 12)))
        assertIs<StatsResult.Ok<RankingPage>>(rig.stats.ranking("rowerowyrownik", StatsPeriod.CurrentMonth))
    }

    @Test
    fun aMonthLabelWithoutLeadingZeroIsTheSameMonth() = runTest {
        val page = readFixture("hejtostats_ranking_month.html").replace("2026-12\"", "2026-1\"")
        val rig = Rig(handler = { html(page) })
        assertIs<StatsResult.Ok<RankingPage>>(rig.stats.ranking("rowerowyrownik", StatsPeriod.Month(2026, 1)))
    }

    @Test
    fun theCheckPageOfTheMeasurementChallengeIsNeverAsked() = runTest {
        val rig = Rig()
        assertEquals(StatsError.NotFound, (rig.stats.check("bębensmalcu") as StatsResult.Err).error)
        assertEquals(emptyList(), rig.requests)
    }



    private class BrokenStore(val failLoad: Boolean, val failSave: Boolean) : StatsLimitsStore {
        override suspend fun load(): StatsBudget = if (failLoad) throw IllegalStateException("corrupt") else StatsBudget()
        override suspend fun save(budget: StatsBudget) {
            if (failSave) throw IllegalStateException("disk full")
        }
    }

    @Test
    fun aStoreThatCannotBeReadDoesNotStopTheRequestsAndNothingIsThrown() = runTest {
        val rig = Rig(limits = BrokenStore(failLoad = true, failSave = false))
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("a_a"))
        assertEquals(1, rig.requests.size)
    }

    @Test
    fun theBackoffHoldsEvenWhenTheStoreCannotBeReadOrWritten() = runTest {
        val rig = Rig(limits = BrokenStore(failLoad = true, failSave = true), handler = { html("", HttpStatusCode.TooManyRequests) })
        assertIs<StatsError.BackingOff>((rig.stats.user("a_a") as StatsResult.Err).error)
        assertIs<StatsError.BackingOff>((rig.stats.user("b_b") as StatsResult.Err).error)
        assertEquals(1, rig.requests.size)
    }

    @Test
    fun aStoreThatCannotBeWrittenLosesNothingButTheRestartProofing() = runTest {
        val rig = Rig(limits = BrokenStore(failLoad = false, failSave = true))
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("a_a"))
    }

    @Test
    fun theBackoffHoldsAndEndsEvenWhenTheStoreCannotBeWritten() = runTest {
        var down = true
        val rig = Rig(limits = BrokenStore(failLoad = false, failSave = true), handler = { if (down) html("", HttpStatusCode.ServiceUnavailable) else site(it) })
        val error = (rig.stats.user("a_a") as StatsResult.Err).error as StatsError.BackingOff
        assertIs<StatsError.BackingOff>((rig.stats.user("b_b") as StatsResult.Err).error)
        assertEquals(1, rig.requests.size)
        down = false
        rig.t = error.untilMillis
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("c_c"))

        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("d_d"))
    }

    @Test
    fun aPersistedBackoffFarInTheFutureIsClampedToTheLongestWeAskFor() = runTest {
        val store = MemoryStatsLimitsStore(StatsBudget(blockedUntilMillis = Long.MAX_VALUE / 2, blockedStatus = 429))
        val rig = Rig(limits = store)
        val error = (rig.stats.user("a_a") as StatsResult.Err).error as StatsError.BackingOff
        assertTrue(error.untilMillis <= rig.t + HOUR)
    }



    @Test
    fun theSameUrlIsServedFromCacheForFiveMinutes() = runTest {
        val rig = Rig()
        val first = rig.stats.ranking("rowerowyrownik") as StatsResult.Ok
        rig.t += 5 * MINUTE - 1
        val second = rig.stats.ranking("rowerowyrownik") as StatsResult.Ok
        assertEquals(1, rig.requests.size)
        assertEquals(first.value, second.value)
        assertFalse(second.stale)
        rig.t += 1
        rig.stats.ranking("rowerowyrownik")
        assertEquals(2, rig.requests.size)
    }

    @Test
    fun cacheIsPerUrlIncludingTheQuery() = runTest {
        val rig = Rig()
        rig.stats.ranking("rowerowyrownik")
        rig.stats.ranking("rowerowyrownik", comparison = StatsComparison.SameMonthLastYear)
        rig.stats.ranking("sztafeta")
        assertEquals(3, rig.requests.size)
    }

    @Test
    fun aFailureIsNotCached() = runTest {
        var calls = 0
        val rig = Rig(handler = { if (calls++ == 0) html("", HttpStatusCode.NotFound) else site(it) })
        assertIs<StatsResult.Err>(rig.stats.user("x_y"))
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("x_y"))
    }

    @Test
    fun theCacheIsBounded() = runTest {
        val rig = Rig()
        val client = HejtoStatsClient(
            client = createHejtoHttpClient(rig.engine),
            userAgent = UA,
            limits = MemoryStatsLimitsStore(),
            holdOff = { null },
            logger = CoreLogger.None,
            now = { rig.t },
        )
        repeat(70) { client.user("u_$it") }
        assertTrue(client.cachedEntries() <= 64)
    }



    @Test
    fun concurrentCallsAreSentOneAtATime() = runTest {
        var inFlight = 0
        var maxInFlight = 0
        val rig = Rig(handler = { request ->
            inFlight++
            maxInFlight = maxOf(maxInFlight, inFlight)
            delay(20)
            inFlight--
            site(request)
        })
        val users = (1..5).map { async { rig.stats.user("u_$it") } }.awaitAll()
        assertTrue(users.all { it is StatsResult.Ok })
        assertEquals(1, maxInFlight)
        assertEquals(5, rig.requests.size)
    }

    @Test
    fun twoCallsForTheSameUrlAtOnceAskTheSiteOnce() = runTest {
        val rig = Rig(handler = { request -> delay(20); site(request) })
        val both = listOf(async { rig.stats.latestAchievements() }, async { rig.stats.latestAchievements() }).awaitAll()
        assertTrue(both.all { it is StatsResult.Ok })
        assertEquals(1, rig.requests.size)
    }



    @Test
    fun manyRequestsInARowAreAllSentWithoutAnyWait() = runTest {
        val rig = Rig()
        repeat(120) { assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("u_$it")) }
        assertEquals(120, rig.requests.size)
        assertEquals(1_800_000_000_000L, rig.t, "no spacing: the clock never had to move")
    }

    @Test
    fun noRequestTimesAreKeptInTheStore() = runTest {
        val store = MemoryStatsLimitsStore()
        val rig = Rig(limits = store)
        repeat(5) { rig.stats.user("u_$it") }
        assertEquals(StatsBudget(), store.load(), "a clean run leaves nothing to remember")
    }

    @Test
    fun aCancelledCallFreesTheDoor() = runTest {
        val gate = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        var first = true
        val rig = Rig(handler = { request ->
            if (first) {
                first = false
                entered.complete(Unit)
                gate.await()
            }
            site(request)
        })
        val call = launch(Dispatchers.Default) { rig.stats.user("a_a") }
        entered.await()
        call.cancelAndJoin()
        assertTrue(call.isCancelled)
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("b_b"))
    }

    @Test
    fun aTransportFailureOrAnUnexpectedStatusDoesNotBackOff() = runTest {
        var attempts = 0
        val down = Rig(handler = { attempts++; throw IOException("down") })
        assertIs<StatsError.Network>((down.stats.user("a_a") as StatsResult.Err).error)
        assertIs<StatsError.Network>((down.stats.user("b_b") as StatsResult.Err).error)
        assertEquals(2, attempts)
        val odd = Rig(handler = { html("", HttpStatusCode.fromValue(418)) })
        assertIs<StatsError.Unexpected>((odd.stats.user("a_a") as StatsResult.Err).error)
        assertIs<StatsError.Unexpected>((odd.stats.user("b_b") as StatsResult.Err).error)
        assertEquals(2, odd.requests.size)
    }



    @Test
    fun a429WithRetryAfterBacksOffForThatLong() = runTest {
        val rig = Rig(handler = { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "120")) })
        val error = (rig.stats.user("a_a") as StatsResult.Err).error
        assertEquals(StatsError.BackingOff(429, rig.t + 120_000), error)

        assertIs<StatsError.BackingOff>((rig.stats.latestAchievements() as StatsResult.Err).error)
        assertEquals(1, rig.requests.size)
    }

    @Test
    fun theBackoffEndsAndGrowsWithConsecutiveFailures() = runTest {
        var status = HttpStatusCode.ServiceUnavailable
        val rig = Rig(handler = { if (status == HttpStatusCode.OK) site(it) else html("", status) })
        val waits = mutableListOf<Long>()
        repeat(4) { i ->
            val before = rig.t
            val error = (rig.stats.user("u_$i") as StatsResult.Err).error as StatsError.BackingOff
            assertEquals(503, error.status)
            waits += error.untilMillis - rig.t
            rig.t = error.untilMillis
        }
        assertEquals(listOf(MINUTE, 2 * MINUTE, 4 * MINUTE, 8 * MINUTE), waits)
        status = HttpStatusCode.OK
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("good_one"))
        status = HttpStatusCode.InternalServerError
        val again = (rig.stats.user("bad_one") as StatsResult.Err).error as StatsError.BackingOff
        assertEquals(MINUTE, again.untilMillis - rig.t, "a success resets the growth")
    }

    @Test
    fun theBackoffIsCappedAndSoIsRetryAfter() = runTest {
        val rig = Rig(handler = { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "99999999")) })
        val error = (rig.stats.user("a_a") as StatsResult.Err).error as StatsError.BackingOff
        assertEquals(HOUR, error.untilMillis - rig.t)
        val rig2 = Rig(handler = { html("", HttpStatusCode.BadGateway) })
        var last = 0L
        repeat(12) { i ->
            val e = (rig2.stats.user("u_$i") as StatsResult.Err).error as StatsError.BackingOff
            last = e.untilMillis - rig2.t
            rig2.t = e.untilMillis
        }
        assertEquals(30 * MINUTE, last)
    }

    @Test
    fun a403IsTreatedAsARefusalToo() = runTest {
        val rig = Rig(handler = { html("blocked", HttpStatusCode.Forbidden) })
        assertIs<StatsError.BackingOff>((rig.stats.user("a_a") as StatsResult.Err).error)
        assertIs<StatsError.BackingOff>((rig.stats.user("b_b") as StatsResult.Err).error)
        assertEquals(1, rig.requests.size)
    }

    @Test
    fun theBackoffSurvivesANewClientOverTheSameStore() = runTest {
        val store = MemoryStatsLimitsStore()
        val first = Rig(limits = store, handler = { html("", HttpStatusCode.ServiceUnavailable) })
        first.stats.user("a_a")
        val second = Rig(limits = store).also { it.t = first.t + 1_000 }
        assertIs<StatsError.BackingOff>((second.stats.user("b_b") as StatsResult.Err).error)
        assertEquals(emptyList(), second.requests)
    }

    @Test
    fun anExpiredCacheEntryIsServedStaleDuringABackoff() = runTest {
        var down = false
        val rig = Rig(handler = { if (down) html("", HttpStatusCode.ServiceUnavailable) else site(it) })
        rig.stats.latestAchievements()
        down = true
        rig.t += 10 * MINUTE
        val stale = rig.stats.latestAchievements() as StatsResult.Ok
        assertTrue(stale.stale)
        assertIs<StatsResult.Ok<List<LatestAchievement>>>(rig.stats.latestAchievements())
        assertEquals(2, rig.requests.size)
    }



    @Test
    fun nothingIsSentWhileAnotherCooldownRuns() = runTest {
        val rig = Rig()
        rig.heldOff = rig.t + 15 * MINUTE
        val error = (rig.stats.user("a_a") as StatsResult.Err).error
        assertEquals(StatsError.HeldOff(rig.t + 15 * MINUTE), error)
        assertEquals(emptyList(), rig.requests)
        rig.heldOff = null
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("a_a"))
    }

    @Test
    fun aCooldownDoesNotHideAFreshCacheEntry() = runTest {
        val rig = Rig()
        rig.stats.user("a_a")
        rig.heldOff = rig.t + MINUTE
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("a_a"))
    }



    @Test
    fun aBlockedRouteIsItsOwnErrorAndDoesNotBackOff() = runTest {
        var blocked = true
        val state = RouteState.Blocked(RouteBlock.TunnelDown)
        val rig = Rig(handler = { if (blocked) throw RouteBlockedException(state) else site(it) })
        repeat(25) {
            assertEquals(StatsError.RouteBlocked(state), (rig.stats.user("u_$it") as StatsResult.Err).error)
        }
        blocked = false
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("finally"))
    }

    @Test
    fun aBlockedRouteWrappedByTheEngineIsStillRecognised() = runTest {
        val state = RouteState.Blocked(RouteBlock.Switching)
        val rig = Rig(handler = { throw IllegalStateException("engine", RouteBlockedException(state)) })
        assertEquals(StatsError.RouteBlocked(state), (rig.stats.user("a_a") as StatsResult.Err).error)
    }

    @Test
    fun aTransportFailureIsNetworkButDoesNotBackOff() = runTest {
        var fail = true
        val rig = Rig(handler = { if (fail) throw IOException("reset by peer, secret.example") else site(it) })
        val error = (rig.stats.user("a_a") as StatsResult.Err).error
        assertIs<StatsError.Network>(error)
        assertFalse(error.toString().contains("secret"))
        fail = false
        assertIs<StatsResult.Ok<UserStatsPage>>(rig.stats.user("a_a"))
    }



    @Test
    fun forgettingTheCacheMakesTheNextCallAskTheSiteAgain() = runTest {
        val rig = Rig()
        rig.stats.ranking("rowerowyrownik")
        rig.stats.ranking("rowerowyrownik")
        assertEquals(1, rig.requests.size, "the second call is a cache hit")
        rig.stats.clearCache()
        assertEquals(0, (rig.stats as HejtoStatsClient).cachedEntries())
        rig.stats.ranking("rowerowyrownik")
        assertEquals(2, rig.requests.size)
    }

    @Test
    fun aForgottenPageIsNotServedAsStaleWhenTheSiteCannotBeAsked() = runTest {
        val rig = Rig()
        rig.stats.user("rider_one")
        rig.t += 10 * MINUTE
        rig.heldOff = rig.t + HOUR
        assertTrue((rig.stats.user("rider_one") as StatsResult.Ok).stale, "without forgetting, an expired page is served stale")
        rig.stats.clearCache()
        assertIs<StatsError.HeldOff>((rig.stats.user("rider_one") as StatsResult.Err).error)
    }



    @Test
    fun logLinesHoldNeitherNamesNorBodies() = runTest {
        val lines = mutableListOf<String>()
        val rig = Rig(logger = { lines += it })
        rig.stats.user("Rider.Two")
        rig.stats.posts("Rider.Two")
        rig.stats.ranking("rowerowyrownik")
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.none { it.contains("Rider", ignoreCase = true) || it.contains("rider_") }, lines.toString())
        assertTrue(lines.any { it.contains("/stats/user/{name}") })
    }
}
