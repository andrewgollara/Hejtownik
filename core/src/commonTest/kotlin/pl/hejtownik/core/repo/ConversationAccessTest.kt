@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.TokenSource
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.auth.CountingSecretStore
import pl.hejtownik.core.auth.FakeClock
import pl.hejtownik.core.auth.FakeLoginStrategy
import pl.hejtownik.core.auth.LoginResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.auth.SessionStore
import pl.hejtownik.core.auth.sessionExpiringAt
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.TestClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class ConversationAccessTest {

    private val account = """{"username":"anna_test","num_unread_conversations":2}"""

    @Test
    fun bothRequestsOkMeansVerifiedAndTheProbeIsTwoCheapGets() = runTest {
        val h = apiOver(loggedIn()) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders) else fixture("conversation_list.json")
        }

        val result = HejtoConversationRepository(h.api).checkAccess()

        assertEquals(ApiResult.Ok(MessagingAccess.Verified), result)
        assertEquals(listOf("/account", "/conversations"), h.requests.map { it.url.encodedPath })
        assertEquals("5", h.requests[1].url.parameters["limit"])
        assertEquals(null, h.requests[1].url.parameters["markAsRead"])
        assertEquals(BEARER, h.requests[1].headers[HttpHeaders.Authorization])
    }

    @Test
    fun aBodyThatCannotBeReadIsStillVerifiedBecauseOnlyTheStatusMatters() = runTest {
        val h = apiOver(loggedIn()) { request ->
            if (request.url.encodedPath == "/account") respond("<html>not json</html>", HttpStatusCode.OK) else respond("garbage", HttpStatusCode.OK)
        }

        assertEquals(ApiResult.Ok(MessagingAccess.Verified), HejtoConversationRepository(h.api).checkAccess())
    }

    @Test
    fun a401OnTheConversationsAfterAnOkAccountIsNoAccessAndNeverRefreshes() = runTest {
        val tokens = FakeTokenSource(token = "TEST_TOKEN", outcome = RefreshOutcome.Refreshed("OTHER"))
        val clock = TestClock()
        val h = apiOver(tokens, clock = clock) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders) else respond("", HttpStatusCode.Unauthorized)
        }

        val result = HejtoConversationRepository(h.api, clock).checkAccess()

        assertEquals(ApiResult.Ok(MessagingAccess.NoAccess(clock.now())), result)
        assertEquals(listOf("/account", "/conversations", "/account"), h.requests.map { it.url.encodedPath }, "the probe, then the confirmation of the token; no retry of the 401")
        assertEquals(emptyList(), tokens.refreshCalls, "refreshAfterUnauthorized must never be called by the probe")
    }

    @Test
    fun a403OnTheConversationsAfterAnOkAccountIsNoAccessToo() = runTest {
        val tokens = FakeTokenSource(token = "TEST_TOKEN", outcome = RefreshOutcome.Refreshed("OTHER"))
        val h = apiOver(tokens) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders)
            else respond("""{"message":"insufficient scope"}""", HttpStatusCode.Forbidden, jsonHeaders)
        }

        val result = HejtoConversationRepository(h.api).checkAccess()

        assertIs<MessagingAccess.NoAccess>(assertIs<ApiResult.Ok<MessagingAccess>>(result).value)
        assertEquals(emptyList(), tokens.refreshCalls)
    }

    @Test
    fun aFailingAccountRequestIsThatErrorAndTheConversationsAreNotAsked() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.InternalServerError) }

        assertEquals(ApiResult.Err(ApiError.Server(500)), HejtoConversationRepository(h.api).checkAccess())
        assertEquals(1, h.requests.size)
    }

    @Test
    fun anExpiredTokenIsRenewedOnTheAccountRequestAsAlways() = runTest {

        val tokens = FakeTokenSource(token = "OLD", outcome = RefreshOutcome.Refreshed("NEW"))
        val h = apiOver(tokens) { request ->
            val bearer = request.headers[HttpHeaders.Authorization]
            when {
                bearer != "Bearer NEW" -> respond("", HttpStatusCode.Unauthorized)
                request.url.encodedPath == "/account" -> respond(account, HttpStatusCode.OK, jsonHeaders)
                else -> fixture("conversation_list.json")
            }
        }

        val result = HejtoConversationRepository(h.api).checkAccess()

        assertEquals(ApiResult.Ok(MessagingAccess.Verified), result)
        assertEquals(listOf("OLD"), tokens.refreshCalls)
    }

    @Test
    fun aServerErrorOrRateLimitOnTheConversationsIsThatErrorNotNoAccess() = runTest {
        val serverError = apiOver(loggedIn()) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders) else respond("", HttpStatusCode.BadGateway)
        }
        assertEquals(ApiResult.Err(ApiError.Server(502)), HejtoConversationRepository(serverError.api).checkAccess())

        val limited = apiOver(loggedIn()) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders)
            else respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "120"))
        }
        assertIs<ApiError.RateLimited>(assertIs<ApiResult.Err>(HejtoConversationRepository(limited.api).checkAccess()).error)

        val network = apiOver(loggedIn()) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders) else throw IllegalStateException("reset")
        }
        assertIs<ApiError.Network>(assertIs<ApiResult.Err>(HejtoConversationRepository(network.api).checkAccess()).error)
    }

    @Test
    fun withoutALoginNothingIsSent() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { respond(account, HttpStatusCode.OK, jsonHeaders) }

        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoConversationRepository(h.api).checkAccess())
        assertEquals(0, h.requests.size)
    }

    private val t0 = Instant.fromEpochMilliseconds(1_700_000_000_000L)

    @Test
    fun a401OnTheConversationsAfterAnOkAccountLeavesTheSessionLoggedInAndTriesNoRelogin() = runTest {
        val clock = FakeClock(t0)
        val secrets = CountingSecretStore()
        val store = SessionStore(secrets)
        store.saveSession(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"))
        store.savePassword("stored-fake-password")
        val strategy = FakeLoginStrategy(LoginResult.Ok(sessionExpiringAt((t0 + 60.hours).toEpochMilliseconds(), "t2")))
        val manager = SessionManager(strategy, store, clock, workContext = StandardTestDispatcher(testScheduler))
        manager.restore()
        val h = apiOver(manager) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders) else respond("", HttpStatusCode.Unauthorized)
        }
        val before = manager.state.value

        val result = HejtoConversationRepository(h.api).checkAccess()

        assertIs<MessagingAccess.NoAccess>(assertIs<ApiResult.Ok<MessagingAccess>>(result).value)
        assertEquals(before, manager.state.value)
        assertIs<SessionState.LoggedIn>(manager.state.value)
        assertEquals(0, strategy.calls.size, "no relogin was attempted: the stored password was not spent")
        assertEquals("t1", store.loadSession()?.accessToken)
        assertEquals("stored-fake-password", store.loadPassword())
    }

    @Test
    fun anOrdinaryListThatIsRejectedStillTakesTheNormalRefreshPath() = runTest {

        val clock = FakeClock(t0)
        val store = SessionStore(CountingSecretStore())
        store.saveSession(sessionExpiringAt((t0 + 30.hours).toEpochMilliseconds(), "t1"))
        store.savePassword("stored-fake-password")
        val strategy = FakeLoginStrategy(LoginResult.Ok(sessionExpiringAt((t0 + 60.hours).toEpochMilliseconds(), "t2")))
        val manager = SessionManager(strategy, store, clock, workContext = StandardTestDispatcher(testScheduler))
        manager.restore()
        val h = apiOver(manager) { request ->
            if (request.headers[HttpHeaders.Authorization] == "Bearer t2") fixture("conversation_list.json") else respond("", HttpStatusCode.Unauthorized)
        }

        val result = HejtoConversationRepository(h.api).list()

        assertIs<ApiResult.Ok<*>>(result)
        assertEquals(1, strategy.calls.size)
    }

    private class ScriptedTokens(private val tokens: List<String?>) : TokenSource {
        private var next = 0
        val refreshCalls = mutableListOf<String>()

        override suspend fun accessToken(): String? = tokens[minOf(next++, tokens.lastIndex)]

        override suspend fun refreshAfterUnauthorized(rejectedToken: String): RefreshOutcome {
            refreshCalls += rejectedToken
            return RefreshOutcome.LoggedOut
        }
    }

    @Test
    fun aSessionThatEndsBetweenTheProbeAndItsConfirmationGivesNoVerdictAtAll() = runTest {

        val tokens = ScriptedTokens(listOf("T1", "T1", null))
        val h = apiOver(tokens) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders) else respond("", HttpStatusCode.Unauthorized)
        }

        val result = HejtoConversationRepository(h.api).checkAccess()

        assertEquals(ApiResult.Err(ApiError.Unauthorized), result, "must not be NoAccess: nothing proves the scope is missing")
        assertEquals(listOf("/account", "/conversations"), h.requests.map { it.url.encodedPath })
        assertEquals(emptyList(), tokens.refreshCalls)
    }

    @Test
    fun aTokenThatChangedBetweenTheCallsIsJudgedByTheOneTheProbeUsed() = runTest {

        val tokens = ScriptedTokens(listOf("T1", "T2", "T2"))
        val h = apiOver(tokens) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders) else respond("", HttpStatusCode.Unauthorized)
        }

        val result = HejtoConversationRepository(h.api).checkAccess()

        assertIs<MessagingAccess.NoAccess>(assertIs<ApiResult.Ok<MessagingAccess>>(result).value)
        assertEquals(listOf("Bearer T1", "Bearer T2", "Bearer T2"), h.requests.map { it.headers[HttpHeaders.Authorization] })
        assertEquals(emptyList(), tokens.refreshCalls)
    }

    @Test
    fun aProbeTokenThatTheAccountRefusesTooIsNotANoAccessVerdictEither() = runTest {

        val tokens = ScriptedTokens(listOf("T1", "T2", "T2"))
        val h = apiOver(tokens) { request ->
            if (request.url.encodedPath == "/account" && request.headers[HttpHeaders.Authorization] == "Bearer T1") respond(account, HttpStatusCode.OK, jsonHeaders)
            else respond("", HttpStatusCode.Unauthorized)
        }

        val result = HejtoConversationRepository(h.api).checkAccess()

        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(listOf("T2"), tokens.refreshCalls, "only the ordinary confirmation request refreshes, never the probe")
    }

    @Test
    fun aForbiddenProbeIsConfirmedTheSameWay() = runTest {
        val tokens = ScriptedTokens(listOf("T1", "T1", null))
        val h = apiOver(tokens) { request ->
            if (request.url.encodedPath == "/account") respond(account, HttpStatusCode.OK, jsonHeaders) else respond("", HttpStatusCode.Forbidden)
        }

        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoConversationRepository(h.api).checkAccess())
    }
}
