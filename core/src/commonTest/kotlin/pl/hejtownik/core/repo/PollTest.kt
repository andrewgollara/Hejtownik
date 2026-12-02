package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.Poll
import pl.hejtownik.core.model.PollOption
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PollTest {

    private fun post(poll: String?) = HejtoJson.default.decodeFromString(
        Post.serializer(),
        """{"slug":"s","uuid":"u","type":"discussion","author":{"username":"a"},"created_at":"2026-11-01T10:00:00+01:00"${if (poll != null) ""","poll":$poll""" else ""}}""",
    )

    private val live = """{"title":"Czy?","options":[{"title":"Tak","num":1,"num_votes":26},{"title":"Nie","num":2,"num_votes":12}],"num_votes":38,"uuid":"p-1"}"""

    @Test
    fun aPollAsTheLiveFeedSendsItIsRead() {
        val poll = assertIs<Poll>(post(live).poll)
        assertEquals("p-1", poll.uuid)
        assertEquals("Czy?", poll.title)
        assertEquals(listOf(PollOption("Tak", 1, 26), PollOption("Nie", 2, 12)), poll.options)
        assertEquals(38, poll.totalVotes)
        assertNull(poll.userVote)
        assertFalse(poll.hasVoted)
        assertFalse(poll.isClosed)
    }

    @Test
    fun theViewersOwnVoteIsTheOptionNumberTheyChose() {
        val poll = assertIs<Poll>(post(live.replace("\"uuid\":\"p-1\"", "\"uuid\":\"p-1\",\"user_vote\":2")).poll)
        assertEquals(2, poll.userVote)
        assertTrue(poll.hasVoted)
    }

    @Test
    fun noPollInAnyPhpSpellingIsNoPollAndNeverFailsThePost() {
        for (spelling in listOf(null, "null", "[]", "{}", "\"x\"", "{\"title\":\"no uuid\"}")) {
            assertNull(post(spelling).poll, "poll = $spelling")
        }
    }

    @Test
    fun oddOptionsAndCountsAreDroppedOrTolerated() {
        val poll = assertIs<Poll>(post("""{"uuid":"p","options":{"0":{"title":"A","num":1,"num_votes":2},"2":{"nonsense":true}},"num_votes":"many"}""").poll)
        assertEquals(listOf(PollOption("A", 1, 2)), poll.options)
        assertEquals(2, poll.totalVotes, "an unreadable total falls back to the sum of the options")
        assertEquals(emptyList(), assertIs<Poll>(post("""{"uuid":"p","options":[]}""").poll).options)
    }

    @Test
    fun votingChangesTheCountsOnceAndOnlyForAnExistingOption() {
        val poll = assertIs<Poll>(post(live).poll)
        val voted = poll.withVote(2)
        assertEquals(2, voted.userVote)
        assertEquals(13, voted.options[1].numVotes)
        assertEquals(26, voted.options[0].numVotes)
        assertEquals(39, voted.totalVotes)
        assertSame(voted, voted.withVote(1), "a second vote changes nothing")
        assertSame(poll, poll.withVote(9), "an option that is not there changes nothing")
    }

    @Test
    fun aVoteIsAPostWithTheOptionNumberAndABearer() = runTest {
        val h = apiOver(loggedIn()) { created() }
        assertEquals(ApiResult.Ok(Unit), HejtoPostRepository(h.api).votePoll("p-1", 2))
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/polls/p-1/votes", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals(HejtoJson.default.parseToJsonElement("""{"option":2}"""), request.bodyJson())
    }

    @Test
    fun aSecondVoteIsAConflictAndAMissingPollNotFound() = runTest {
        for ((status, error) in mapOf(HttpStatusCode.Conflict to ApiError.Conflict, HttpStatusCode.NotFound to ApiError.NotFound, HttpStatusCode.Forbidden to ApiError.Forbidden)) {
            val h = apiOver(loggedIn()) { respond("""{"message":"x"}""", status, jsonHeaders) }
            assertEquals(error, assertIs<ApiResult.Err>(HejtoPostRepository(h.api).votePoll("p", 1)).error)
            assertEquals(1, h.requests.size)
        }
    }

    @Test
    fun aGuestABlankPollOrOptionZeroSendsNothing() = runTest {
        val out = apiOver(FakeTokenSource(token = null)) { created() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoPostRepository(out.api).votePoll("p", 1))
        assertEquals(0, out.requests.size)
        val h = apiOver(loggedIn()) { created() }
        val repo = HejtoPostRepository(h.api)
        assertEquals(ApiResult.Err(ApiError.Validation("request path rejected")), repo.votePoll(" ", 1))
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(repo.votePoll("p", 0)).error)
        assertEquals(0, h.requests.size)
    }
}
