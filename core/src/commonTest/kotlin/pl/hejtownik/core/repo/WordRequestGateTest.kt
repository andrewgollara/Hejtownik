@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.words.WordProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

class WordRequestGateTest {

    private val flags = ContentFlags()
    private val empty = envelope(1, 1, emptyList())

    private suspend fun Wired.read() = repo.latestPosts("Ktos", flags)

    @Test
    fun requestsAreSpacedAtLeastSixHundredMillisecondsPlusJitter() = runTest {
        val starts = ArrayList<Long>()
        val time = VirtualTime()
        val w = wired(time = time) {
            starts += time.millis
            json(empty)
        }
        repeat(6) { w.read() }
        val gaps = starts.zipWithNext { a, b -> b - a }
        assertEquals(5, gaps.size)
        assertTrue(gaps.all { it in 600..1000 }, gaps.toString())
        assertTrue(gaps.toSet().size > 1, "the jitter varies: $gaps")
    }

    @Test
    fun onlyOneRequestIsEverInFlight() = runTest {
        var inFlight = 0
        var most = 0
        val w = wired {
            inFlight++
            most = maxOf(most, inFlight)
            delay(50)
            inFlight--
            json(empty)
        }
        List(5) { async { w.read() } }.awaitAll()
        assertEquals(5, w.requests.size)
        assertEquals(1, most)
    }

    @Test
    fun theRunCeilingStopsAtOneHundredThirtyAndANewRunStartsAgain() = runTest {
        val w = wired { json(empty) }
        repeat(130) { assertTrue(w.read().complete) }
        val over = w.read()
        assertEquals(StopReason.RunCeiling, over.stop?.reason)
        assertEquals(130, w.requests.size)
        w.repo.beginRun()
        assertTrue(w.read().complete)
        assertEquals(131, w.requests.size)
    }

    @Test
    fun theDayCapOfFourHundredStopsTheRunAndSurvivesARestart() = runTest {
        val time = VirtualTime()
        val limits = MemoryLimitsStore()
        val first = wired(limits, time) { json(empty) }
        limits.save(RequestBudget(day = time.millis / WordMatchLimits.DAY_MILLIS, count = 399))
        assertTrue(first.read().complete)
        assertEquals(StopReason.DailyCap, first.read().stop?.reason)
        val second = wired(limits, time) { json(empty) }
        assertEquals(StopReason.DailyCap, second.read().stop?.reason)
        assertEquals(0, second.requests.size)
        time.millis += WordMatchLimits.DAY_MILLIS
        second.repo.beginRun()
        assertTrue(second.read().complete)
    }

    @Test
    fun a429IsWaitedOutThenTheRunEndsWithACooldownOfFifteenMinutes() = runTest {
        val time = VirtualTime()
        val w = wired(time = time) { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1")) }
        val read = w.read()
        assertEquals(StopReason.RateLimited, read.stop?.reason)
        val budget = w.limits.budget
        assertEquals(1, budget.strikesToday)
        assertTrue(budget.cooldownUntilMillis in time.millis + 14 * 60_000L..time.millis + 15 * 60_000L)
        assertEquals(read.stop?.untilMillis, budget.cooldownUntilMillis)
        val before = w.requests.size
        w.repo.beginRun()
        assertEquals(StopReason.Cooldown, w.read().stop?.reason)
        assertEquals(before, w.requests.size)
    }

    @Test
    fun aSecondRateLimitedEndTheSameDayCoolsDownUntilTomorrow() = runTest {
        val time = VirtualTime()
        val limits = MemoryLimitsStore()
        val w = wired(limits, time) { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1")) }
        w.read()
        time.millis += 16 * 60_000L
        w.repo.beginRun()
        val second = w.read()
        assertEquals(StopReason.RateLimited, second.stop?.reason)
        assertEquals(2, limits.budget.strikesToday)
        assertEquals((time.millis / WordMatchLimits.DAY_MILLIS + 1) * WordMatchLimits.DAY_MILLIS, limits.budget.cooldownUntilMillis)
    }

    @Test
    fun aRefusalEndsTheRunAtOnceNeverRetriedAndCoolsDownUntilTomorrow() = runTest {
        val bodies = listOf(
            HttpStatusCode.Forbidden to """{"message":"Brak dostępu"}""",
            HttpStatusCode.Forbidden to "<html>Just a moment</html>",
            HttpStatusCode.OK to "<html>Just a moment</html>",
            HttpStatusCode.ServiceUnavailable to "<html>challenge</html>",
        )
        for ((status, body) in bodies) {
            val time = VirtualTime()
            val w = wired(time = time) { respond(body, status, jsonHeaders) }
            val read = w.repo.ownWords("ja", emptySet(), flags)
            assertEquals(StopReason.Refused, read.stop?.reason, "$status $body")
            assertEquals(1, w.requests.size, "never retried")
            assertEquals((time.millis / WordMatchLimits.DAY_MILLIS + 1) * WordMatchLimits.DAY_MILLIS, w.limits.budget.cooldownUntilMillis)
            w.repo.beginRun()
            assertEquals(StopReason.Cooldown, w.repo.ownWords("ja", emptySet(), flags).stop?.reason)
            assertEquals(1, w.requests.size)
        }
    }

    @Test
    fun aStringOfForbiddenAnswersAboutSinglePeopleTripsTheBreakerWithTheSameCooldown() = runTest {
        val time = VirtualTime()
        val w = wired(time = time) { respond("""{"message":"nie"}""", HttpStatusCode.Forbidden, jsonHeaders) }
        var stop: Stop? = null
        var people = 0
        while (stop == null && people < 10) {
            stop = w.repo.refine("osoba$people", "ja", emptySet(), flags).stop
            people++
        }
        assertEquals(StopReason.RefusedSeveral, stop?.reason)
        assertTrue(w.requests.size <= WordMatchLimits.REFUSALS_IN_A_ROW, "${w.requests.size} requests")
        assertEquals((time.millis / WordMatchLimits.DAY_MILLIS + 1) * WordMatchLimits.DAY_MILLIS, w.limits.budget.cooldownUntilMillis)
        assertEquals(StopReason.RefusedSeveral, w.limits.budget.cooldownReason)
    }

    @Test
    fun theAppsOwnBadRequestsNeverStartACooldownButEndTheRun() = runTest {
        val w = wired { respond("""{"title":"Bad Request"}""", HttpStatusCode.BadRequest, jsonHeaders) }
        var stop: Stop? = null
        var people = 0
        while (stop == null && people < 2 * WordMatchLimits.REJECTIONS_IN_A_ROW) {
            stop = w.repo.refine("osoba$people", "ja", emptySet(), flags).stop
            people++
        }
        assertEquals(StopReason.Rejected, stop?.reason)
        assertTrue(w.requests.size <= WordMatchLimits.REJECTIONS_IN_A_ROW, "the run ends instead of asking on: ${w.requests.size}")
        assertEquals(0L, w.limits.budget.cooldownUntilMillis, "no cooldown for the app's own fault")
        assertNull(w.repo.cooldownUntilMillis())
    }

    @Test
    fun peopleWhoAreGoneAreNeitherARefusalNorABadRequest() = runTest {
        val w = wired { respond("""{"message":"nie"}""", HttpStatusCode.NotFound, jsonHeaders) }
        repeat(12) { assertNull(w.repo.refine("osoba$it", "ja", emptySet(), flags).stop) }
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
    }

    @Test
    fun aLimitTheServerDoesNotAcceptIsNeverSent() = runTest {
        val w = wired { json(envelope(1, 1, emptyList())) }
        val gate = WordRequestGate(w.harness.api, w.limits, w.time.now, kotlin.random.Random(1), w.time.pause)
        for (bad in listOf("15", "30", "40", "0", "100", "")) {
            val result = gate.page("/posts", listOf("limit" to bad), pl.hejtownik.core.model.Post.serializer())
            assertTrue(result is Gated.Failed && result.error is pl.hejtownik.core.api.ApiError.Validation, "limit=$bad")
        }
        assertEquals(0, w.requests.size)
        for (good in listOf("5", "10", "20", "50")) {
            assertTrue(gate.page("/posts", listOf("limit" to good), pl.hejtownik.core.model.Post.serializer()) is Gated.Ok, "limit=$good")
        }
        assertEquals(4, w.requests.size)
    }

    @Test
    fun rejectionsInARowAreResetByASuccessAndByANewRun() = runTest {
        val n = WordMatchLimits.REJECTIONS_IN_A_ROW - 1
        var answer = HttpStatusCode.BadRequest
        val w = wired { if (answer == HttpStatusCode.OK) json(empty) else respond("{}", answer, jsonHeaders) }
        fun refineMany(times: Int): Stop? {
            var stop: Stop? = null
            kotlinx.coroutines.runBlocking { repeat(times) { stop = stop ?: w.repo.refine("osoba$it", "ja", emptySet(), flags).stop } }
            return stop
        }
        assertNull(refineMany(n))
        answer = HttpStatusCode.OK
        w.repo.refine("ok", "ja", emptySet(), flags)
        answer = HttpStatusCode.BadRequest
        assertNull(refineMany(n), "a success between resets the count")
        w.repo.beginRun()
        assertNull(refineMany(n), "a new run starts from zero")
    }

    @Test
    fun afterRejectedARetryIsHeldOffForAWhileWithoutADateOrACooldown() = runTest {
        val time = VirtualTime()
        val w = wired(time = time) { respond("{}", HttpStatusCode.BadRequest, jsonHeaders) }
        var stop: Stop? = null
        var i = 0
        while (stop == null && i < 10) stop = w.repo.refine("osoba${i++}", "ja", emptySet(), flags).stop
        assertEquals(StopReason.Rejected, stop?.reason)
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
        assertNull(stop?.untilMillis, "no date is shown for it")
        val asked = w.requests.size
        w.repo.beginRun()
        val again = w.repo.refine("nowa", "ja", emptySet(), flags)
        assertEquals(StopReason.Rejected, again.stop?.reason)
        assertEquals(asked, w.requests.size, "reopening cannot retry the same requests at once")
        time.millis += WordMatchLimits.REJECTED_BACKOFF_MILLIS + 1_000
        w.repo.beginRun()
        w.repo.refine("nowa", "ja", emptySet(), flags)
        assertTrue(w.requests.size > asked, "after the pause it may ask again")
    }

    @Test
    fun aRefusedBlockListOrFollowedTagsEndsNothingAndStartsNoNextDayCooldown() = runTest {
        for (status in listOf(HttpStatusCode.Forbidden, HttpStatusCode.Unauthorized, HttpStatusCode.BadRequest)) {
            val w = wired { r ->
                val optional = r.url.encodedPath == "/users" && r.url.parameters["blocked"] == "1" || r.url.encodedPath == "/tags"
                if (optional) respond("{}", status, jsonHeaders) else json(envelope(1, 1, listOf(postJson("p1", "anna", "Gwiazdor"))))
            }
            w.repo.beginRun()
            val own = w.repo.ownWords("ja", emptySet(), flags)
            assertNull(own.stop, "$status: followed tags")
            val harvest = w.repo.harvest("ja", null, emptySet(), flags, force = true)
            assertNull(harvest.stop, "$status: block list")
            assertTrue(harvest.value.candidates.any { it.username == "anna" }, "$status: the rest of the harvest still ran")
            assertEquals(0L, w.limits.budget.cooldownUntilMillis, "$status")
        }
    }

    @Test
    fun theDirectoryFallsBackToItsDefaultOrderWhenTheOrderIsRejected() = runTest {
        val w = wired { r ->
            if (r.url.encodedPath == "/users" && r.url.parameters["orderBy"] != null) respond("{}", HttpStatusCode.BadRequest, jsonHeaders)
            else if (r.url.encodedPath == "/users" && r.url.parameters["blocked"] == null) json(envelope(1, 1, listOf(userJson("dora", "Gwiazdor"))))
            else json(envelope(1, 1, emptyList()))
        }
        val harvest = w.repo.harvest("ja", null, emptySet(), flags, force = true)
        assertNull(harvest.stop)
        assertTrue(harvest.value.candidates.any { it.username == "dora" })
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
        assertTrue(w.requests.any { it.url.encodedPath == "/users" && it.url.parameters["orderBy"] == null && it.url.parameters["blocked"] == null })
    }

    @Test
    fun aSuccessBetweenRefusalsResetsTheBreaker() = runTest {
        var n = 0
        val w = wired { if (++n % 3 == 0) json(empty) else respond("""{"message":"nie"}""", HttpStatusCode.Forbidden, jsonHeaders) }
        repeat(8) { assertNull(w.repo.refine("osoba$it", "ja", emptySet(), flags).stop) }
    }

    @Test
    fun theReasonOfACooldownIsKeptWithItAndComesBackWhenItIsMetAgain() = runTest {
        val time = VirtualTime()
        val limits = MemoryLimitsStore()
        val limited = wired(limits, time) { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1")) }
        limited.read()
        assertEquals(StopReason.RateLimited, limits.budget.cooldownReason)
        val after = wired(limits, time) { json(empty) }
        after.repo.beginRun()
        val stop = after.read().stop
        assertEquals(StopReason.Cooldown, stop?.reason)
        assertEquals(StopReason.RateLimited, stop?.startedBy)
        val challenge = MemoryLimitsStore()
        wired(challenge, VirtualTime()) { respond("<html>Just a moment</html>", HttpStatusCode.Forbidden, jsonHeaders) }.read()
        assertEquals(StopReason.Refused, challenge.budget.cooldownReason)
    }

    @Test
    fun aCooldownFromBeforeTheReasonWasKeptStaysAsItIsAndIsNeverShortenedOrReset() = runTest {
        val time = VirtualTime()
        val until = (time.millis / WordMatchLimits.DAY_MILLIS + 1) * WordMatchLimits.DAY_MILLIS
        val limits = MemoryLimitsStore(RequestBudget(day = time.millis / WordMatchLimits.DAY_MILLIS, count = 3, cooldownUntilMillis = until, strikesToday = 1))
        val w = wired(limits, time) { json(empty) }
        val stop = w.read().stop
        assertEquals(StopReason.Cooldown, stop?.reason)
        assertNull(stop?.startedBy)
        assertEquals(until, limits.budget.cooldownUntilMillis)
        assertEquals(0, w.requests.size)
    }

    @Test
    fun everyRequestOfADeckRunUsesAPageSizeTheServerAccepts() = runTest {
        val w = wired { json(envelope(1, 1, listOf(postJson("p1", "anna", "Gwiazdor"), postJson("p2", "beata", "Gwiazdor")))) }
        w.repo.beginRun()
        w.repo.ownWords("ja", emptySet(), flags)
        w.repo.harvest("ja", OwnWords(WordProfile.Empty, listOf("rower"), listOf("kuchnia"), true), emptySet(), flags, force = true)
        w.repo.refine("anna", "ja", emptySet(), flags)
        w.repo.latestPosts("anna", flags)
        assertTrue(w.requests.isNotEmpty())
        for (request in w.requests) {
            val limit = request.url.parameters["limit"]
            assertTrue(limit in setOf("5", "10", "20", "50"), "limit=$limit in ${request.describe()}")
        }
    }

    @Test
    fun reopeningTheDeckWithinThreeHoursHarvestsNothingAndAnExplicitSearchStillDoes() = runTest {
        val time = VirtualTime()
        val w = wired(time = time) { json(empty) }
        w.repo.beginRun()
        w.repo.harvest("ja", null, emptySet(), flags)
        val first = w.requests.size
        assertTrue(first > 0)
        time.millis += 60 * 60_000L
        w.repo.beginRun()
        w.repo.harvest("ja", null, emptySet(), flags)
        assertEquals(first, w.requests.size, "an hour later nothing is asked again")
        w.repo.harvest("ja", null, emptySet(), flags, force = true)
        assertTrue(w.requests.size > first, "the person's own search is never throttled")
        val afterForce = w.requests.size
        time.millis += 4 * 3_600_000L
        w.repo.beginRun()
        w.repo.harvest("ja", null, emptySet(), flags)
        assertTrue(w.requests.size > afterForce)
    }

    @Test
    fun aServerErrorOrAnOfflinePhoneEndsNothingAndSetsNoCooldown() = runTest {
        val w = wired { respond("""{"title":"x"}""", HttpStatusCode.InternalServerError, jsonHeaders) }
        val read = w.read()
        assertEquals(ApiErrorServer, read.error)
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
        assertTrue(w.read().error != null)
        assertEquals(2, w.requests.size)
    }

    @Test
    fun theCooldownPersistsAcrossARestartOfTheRepository() = runTest {
        val time = VirtualTime()
        val limits = MemoryLimitsStore()
        val before = wired(limits, time) { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1")) }
        before.read()
        val after = wired(limits, time) { json(empty) }
        assertNotNull(after.repo.cooldownUntilMillis())
        assertEquals(StopReason.Cooldown, after.read().stop?.reason)
        assertEquals(0, after.requests.size)
    }

    private companion object {
        val ApiErrorServer = pl.hejtownik.core.api.ApiError.Server(500)
    }
}
