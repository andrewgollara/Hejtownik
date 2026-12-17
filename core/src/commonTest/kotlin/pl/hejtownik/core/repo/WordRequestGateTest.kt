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
    fun aStringOfRefusalsOfSinglePeopleTripsTheBreakerWithTheSameCooldown() = runTest {
        for (status in listOf(HttpStatusCode.Forbidden, HttpStatusCode.NotFound, HttpStatusCode.BadRequest)) {
            val time = VirtualTime()
            val w = wired(time = time) { respond("""{"message":"nie"}""", status, jsonHeaders) }
            var stop: Stop? = null
            var people = 0
            while (stop == null && people < 10) {
                stop = w.repo.refine("osoba$people", "ja", emptySet(), flags).stop
                people++
            }
            assertEquals(StopReason.Refused, stop?.reason, "$status")
            assertTrue(w.requests.size <= WordMatchLimits.REFUSALS_IN_A_ROW, "$status: ${w.requests.size} requests")
            assertEquals((time.millis / WordMatchLimits.DAY_MILLIS + 1) * WordMatchLimits.DAY_MILLIS, w.limits.budget.cooldownUntilMillis)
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
    fun aSuccessBetweenRefusalsResetsTheBreaker() = runTest {
        var n = 0
        val w = wired { if (++n % 3 == 0) json(empty) else respond("""{"message":"nie"}""", HttpStatusCode.NotFound, jsonHeaders) }
        repeat(8) { assertNull(w.repo.refine("osoba$it", "ja", emptySet(), flags).stop) }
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
