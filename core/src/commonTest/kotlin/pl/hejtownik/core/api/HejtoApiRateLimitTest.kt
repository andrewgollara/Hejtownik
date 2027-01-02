@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.TestClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class HejtoApiRateLimitTest {

    @Test
    fun retryAfterSecondsIsWaitedWithVirtualTimeThenRetried() = runTest {
        var calls = 0
        val h = apiOver { _ ->
            calls++
            if (calls == 1) respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "3"))
            else respond("{}", HttpStatusCode.OK, jsonHeaders)
        }
        val start = currentTime
        val result = h.api.get("/posts", deserializer = JsonObject.serializer())
        assertIs<ApiResult.Ok<JsonObject>>(result)
        assertEquals(2, calls)
        assertEquals(3_000L, currentTime - start, "waited exactly Retry-After")
    }

    @Test
    fun retryAfterHttpDateIsComputedAgainstTheInjectedClock() = runTest {

        val clock = TestClock(Instant.fromEpochMilliseconds(1_790_751_775_000L))
        var calls = 0
        val h = apiOver(clock = clock) { _ ->
            calls++
            if (calls == 1) respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "Wed, 30 Sep 2026 07:03:05 GMT"))
            else respond("{}", HttpStatusCode.OK, jsonHeaders)
        }
        val start = currentTime
        assertIs<ApiResult.Ok<JsonObject>>(h.api.get("/posts", deserializer = JsonObject.serializer()))
        assertEquals(10_000L, currentTime - start)
    }

    @Test
    fun withoutRetryAfterBackoffIsExponentialAndGivesUpAfterTwoRetries() = runTest {
        var calls = 0
        val h = apiOver { _ ->
            calls++
            respond("", HttpStatusCode.TooManyRequests)
        }
        val start = currentTime
        val result = h.api.get("/posts", deserializer = JsonObject.serializer())
        assertEquals(ApiResult.Err(ApiError.RateLimited(null)), result)
        assertEquals(3, calls, "initial + 2 retries")
        assertEquals(1_000L + 2_000L, currentTime - start, "1 s then 2 s")
    }

    @Test
    fun retryAfterBeyondCapReturnsImmediately() = runTest {

        var calls = 0
        val h = apiOver { _ ->
            calls++
            respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "120"))
        }
        val start = currentTime
        val result = h.api.get("/posts", deserializer = JsonObject.serializer())
        assertEquals(ApiResult.Err(ApiError.RateLimited(120.seconds)), result)
        assertEquals(1, calls)
        assertEquals(0L, currentTime - start, "no sleeping for a wait the user would not tolerate")
    }

    @Test
    fun rateLimitedAfterRetriesKeepsTheLastRetryAfterHint() = runTest {
        var calls = 0
        val h = apiOver { _ ->
            calls++
            respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1"))
        }
        val result = h.api.get("/posts", deserializer = JsonObject.serializer())
        assertEquals(ApiResult.Err(ApiError.RateLimited(1.seconds)), result)
        assertEquals(3, calls)
    }

    @Test
    fun aRateLimitRetryKeepsTheBearerTokenOnTheApiHost() = runTest {
        val tokens = FakeTokenSource(token = "T1")
        var calls = 0
        val h = apiOver(tokens) { _ ->
            calls++
            if (calls == 1) respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1"))
            else respond("{}", HttpStatusCode.OK, jsonHeaders)
        }
        assertIs<ApiResult.Ok<JsonObject>>(h.api.get("/posts", deserializer = JsonObject.serializer()))
        assertEquals(listOf("Bearer T1", "Bearer T1"), h.requests.map { it.headers[HttpHeaders.Authorization] })
        assertEquals(1, tokens.accessTokenCalls, "the token is read once per call, not per attempt")
    }

    @Test
    fun aCallThatAsksForNoRetriesGetsTheRateLimitAtOnceWithoutWaiting() = runTest {
        var calls = 0
        val h = apiOver { _ ->
            calls++
            respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "2"))
        }
        val start = currentTime
        val result = h.api.get("/posts", deserializer = JsonObject.serializer(), rateLimitRetries = 0)
        assertEquals(ApiResult.Err(ApiError.RateLimited(2.seconds)), result)
        assertEquals(1, calls)
        assertEquals(0L, currentTime - start)
    }

    @Test
    fun aCallCanLowerTheRetriesButNeverRaiseThemAboveTheClients() = runTest {
        var calls = 0
        val h = apiOver { _ ->
            calls++
            respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1"))
        }
        h.api.get("/posts", deserializer = JsonObject.serializer(), rateLimitRetries = 1)
        assertEquals(2, calls)
        calls = 0
        h.api.get("/posts", deserializer = JsonObject.serializer(), rateLimitRetries = 9)
        assertEquals(3, calls)
    }
}
