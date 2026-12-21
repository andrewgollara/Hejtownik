@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.words.WordProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

class WordTopCommentsTest {

    private val flags = ContentFlags()

    private fun HttpRequestData.globalComments() = url.encodedPath == "/post-comments" && url.parameters["author"] == null

    private fun MockRequestHandleScope.denied(): HttpResponseData = respond("""{"message":"Access Denied."}""", HttpStatusCode.Forbidden, jsonHeaders)

    private fun MockRequestHandleScope.guestServer(r: HttpRequestData, refused: (HttpRequestData) -> Boolean = { it.globalComments() }): HttpResponseData = when {
        refused(r) -> denied()
        r.url.encodedPath == "/users" && r.url.parameters["blocked"] == null -> json(envelope(1, 1, listOf(userJson("dora", "Gwiazdor"))))
        r.url.encodedPath == "/posts" -> json(envelope(1, 1, listOf(postJson("p1", "anna", "Gwiazdor"))))
        else -> json(envelope(1, 1, emptyList()))
    }

    @Test
    fun aRefusedGlobalCommentListIsDroppedTheDeckStillComesFromPostsAndUsersWithNoCooldown() = runTest {
        val w = wired { guestServer(it) }
        w.repo.beginRun()
        val harvest = w.repo.harvest("ja", null, emptySet(), flags, force = true)
        assertNull(harvest.stop)
        assertNull(harvest.error)
        val names = harvest.value.candidates.map { it.username }
        assertTrue("anna" in names && "dora" in names, "$names")
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
        assertNull(w.repo.cooldownUntilMillis())
    }

    @Test
    fun theRefusalIsRememberedForAWeekAndTheListIsAskedAgainAfterwards() = runTest {
        val time = VirtualTime()
        val w = wired(time = time) { guestServer(it) }
        w.repo.beginRun()
        w.repo.harvest("ja", null, emptySet(), flags, force = true)
        assertEquals(1, w.requests.count { it.globalComments() })
        time.millis += 4 * 3_600_000L
        w.repo.beginRun()
        w.repo.harvest("ja", null, emptySet(), flags, force = true)
        assertEquals(1, w.requests.count { it.globalComments() }, "not asked again within the week")
        time.millis += 7 * WordMatchLimits.DAY_MILLIS
        w.repo.beginRun()
        w.repo.harvest("ja", null, emptySet(), flags, force = true)
        assertEquals(2, w.requests.count { it.globalComments() })
    }

    @Test
    fun theRememberedRefusalSurvivesARestartOfTheRepository() = runTest {
        val time = VirtualTime()
        val limits = MemoryLimitsStore()
        wired(limits, time) { guestServer(it) }.repo.harvest("ja", null, emptySet(), flags, force = true)
        val again = wired(limits, time) { guestServer(it) }
        again.repo.harvest("ja", null, emptySet(), flags, force = true)
        assertEquals(0, again.requests.count { it.globalComments() })
    }

    @Test
    fun aStringOfRefusedOptionalSourcesNeverStartsACooldown() = runTest {
        val own = OwnWords(WordProfile.Empty, listOf("rower", "kuchnia", "kot"), listOf("a", "b"), true)
        val w = wired { r -> guestServer(r) { it.globalComments() || it.url.parameters["tags[]"] != null || it.url.parameters["community"] != null } }
        w.repo.beginRun()
        val harvest = w.repo.harvest("ja", own, emptySet(), flags, force = true)
        assertNull(harvest.stop)
        assertTrue(harvest.value.candidates.any { it.username == "dora" })
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
        assertEquals(0L, w.limits.budget.strikesToday.toLong())
    }

    private suspend fun ownWordsWith(refused: (HttpRequestData) -> Boolean): Pair<Wired, WordRead<OwnWords>> {
        val w = wired { r -> if (refused(r)) denied() else json(envelope(1, 1, emptyList())) }
        w.repo.beginRun()
        return w to w.repo.ownWords("ja", emptySet(), flags)
    }

    @Test
    fun refusedLikedPostsLeaveTheOwnProfileWithoutACooldown() = runTest {
        val (w, own) = ownWordsWith { it.url.parameters["likedBy"] != null }
        assertTrue(w.requests.any { it.url.parameters["likedBy"] != null })
        assertNull(own.stop)
        assertNull(own.error)
        assertTrue(own.value.coldStart)
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
    }

    @Test
    fun refusedFollowedTagsLeaveTheOwnProfileWithoutACooldownAndLikedPostsStillRead() = runTest {
        val (w, own) = ownWordsWith { it.url.encodedPath == "/tags" }
        assertTrue(w.requests.any { it.url.encodedPath == "/tags" })
        assertTrue(w.requests.any { it.url.parameters["likedBy"] != null })
        assertNull(own.stop)
        assertNull(own.error)
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
    }

    @Test
    fun aRefusedBlockListEndsNothingAndTheHarvestStillGetsCandidates() = runTest {
        for (status in listOf(HttpStatusCode.Forbidden, HttpStatusCode.NotFound)) {
            val w = wired { r ->
                if (r.url.parameters["blocked"] == "1") respond("{}", status, jsonHeaders) else guestServer(r, refused = { false })
            }
            w.repo.beginRun()
            val harvest = w.repo.harvest("ja", null, emptySet(), flags, force = true)
            assertTrue(w.requests.any { it.url.parameters["blocked"] == "1" })
            assertNull(harvest.stop, "$status")
            assertTrue(harvest.value.candidates.any { it.username == "dora" }, "$status")
            assertEquals(0L, w.limits.budget.cooldownUntilMillis, "$status")
        }
    }

    @Test
    fun refusedTagPostsAreDroppedAndTheHarvestGoesOn() = runTest {
        val own = OwnWords(WordProfile.Empty, listOf("rower", "kuchnia"), emptyList(), true)
        val w = wired { r -> guestServer(r) { it.globalComments() || it.url.parameters["tags[]"] != null } }
        w.repo.beginRun()
        val harvest = w.repo.harvest("ja", own, emptySet(), flags, force = true)
        assertEquals(2, w.requests.count { it.url.parameters["tags[]"] != null })
        assertNull(harvest.stop)
        assertTrue(harvest.value.candidates.any { it.username == "dora" })
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
    }

    @Test
    fun refusedCommunityPostsAreDroppedAndTheHarvestGoesOn() = runTest {
        val own = OwnWords(WordProfile.Empty, emptyList(), listOf("a", "b"), true)
        val w = wired { r -> guestServer(r) { it.globalComments() || it.url.parameters["community"] != null } }
        w.repo.beginRun()
        val harvest = w.repo.harvest("ja", own, emptySet(), flags, force = true)
        assertEquals(2, w.requests.count { it.url.parameters["community"] != null })
        assertNull(harvest.stop)
        assertTrue(harvest.value.candidates.any { it.username == "dora" })
        assertEquals(0L, w.limits.budget.cooldownUntilMillis)
    }

    @Test
    fun aNotFoundOrRejectedTopCommentListIsSkippedForTheRunButNotRemembered() = runTest {
        for (status in listOf(HttpStatusCode.NotFound, HttpStatusCode.BadRequest)) {
            val w = wired { r -> if (r.globalComments()) respond("{}", status, jsonHeaders) else guestServer(r, refused = { false }) }
            w.repo.beginRun()
            val harvest = w.repo.harvest("ja", null, emptySet(), flags, force = true)
            assertNull(harvest.stop, "$status")
            assertTrue(harvest.value.candidates.any { it.username == "dora" }, "$status")
            assertEquals(0L, w.limits.budget.topCommentsSkipUntilMillis, "$status")
        }
    }

    @Test
    fun theRememberedRefusalOutlastsADayRollover() = runTest {
        val time = VirtualTime()
        val w = wired(time = time) { guestServer(it) }
        w.repo.beginRun()
        w.repo.harvest("ja", null, emptySet(), flags, force = true)
        time.millis += 2 * WordMatchLimits.DAY_MILLIS
        w.repo.beginRun()
        w.repo.harvest("ja", null, emptySet(), flags, force = true)
        assertEquals(1, w.requests.count { it.globalComments() })
    }

    @Test
    fun aCooldownKeepsTheEndpointPathAndStatusWithoutQueryOrNames() = runTest {
        val w = wired { r -> if (r.url.encodedPath == "/posts") denied() else json(envelope(1, 1, emptyList())) }
        w.repo.beginRun()
        val read = w.repo.ownWords("ja", emptySet(), flags)
        assertEquals(StopReason.Refused, read.stop?.reason)
        val cause = w.repo.cooldownCause()
        assertEquals(RefusalCause("/posts", 403), cause)
        assertEquals("/posts", w.limits.budget.causePath)
        assertEquals(403, w.limits.budget.causeStatus)
    }

    @Test
    fun theBreakerOfSeveralRefusalsNamesTheEndpointOfTheLastOne() = runTest {
        val w = wired { denied() }
        w.repo.beginRun()
        repeat(WordMatchLimits.REFUSALS_IN_A_ROW) { w.repo.refine("osoba$it", "ja", emptySet(), flags) }
        assertEquals(StopReason.RefusedSeveral, w.limits.budget.cooldownReason)
        assertEquals(RefusalCause("/posts", 403), w.repo.cooldownCause())
    }

    @Test
    fun aRateLimitCooldownNamesTheEndpointToo() = runTest {
        val w = wired { respond("", HttpStatusCode.TooManyRequests, io.ktor.http.headersOf(io.ktor.http.HttpHeaders.RetryAfter, "1")) }
        w.repo.beginRun()
        w.repo.latestPosts("anna", flags)
        assertEquals(RefusalCause("/posts", 429), w.repo.cooldownCause())
    }

    @Test
    fun noCauseIsShownWhenNoCooldownRuns() = runTest {
        val time = VirtualTime()
        val w = wired(time = time) { denied() }
        w.repo.beginRun()
        repeat(WordMatchLimits.REFUSALS_IN_A_ROW) { w.repo.refine("osoba$it", "ja", emptySet(), flags) }
        time.millis += 2 * WordMatchLimits.DAY_MILLIS
        assertNull(w.repo.cooldownCause())
    }
}
