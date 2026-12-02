package pl.hejtownik.core.api

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HejtoApiLoggingTest {

    private val token = "FAKE_ACCESS_TOKEN_7f3a"
    private val replacement = "FAKE_REPLACEMENT_TOKEN_91bc"
    private val bodyMarker = "BODY_MARKER_c0ffee"
    private val queryMarker = "QUERY_MARKER_5e1"
    private val engineMarker = "ENGINE_MESSAGE_MARKER_d00d"
    private val cookieMarker = "COOKIE_MARKER_ab12"
    private val requestBodyMarker = "REQUEST_BODY_MARKER_77"

    private val forbidden = listOf(token, replacement, bodyMarker, queryMarker, engineMarker, cookieMarker, requestBodyMarker, "Bearer", "Authorization", "Cookie")

    @Serializable
    private data class Slugged(val slug: String)

    private class RecordingLogger : CoreLogger {
        val lines = mutableListOf<String>()
        override fun log(message: String) {
            lines += message
        }
    }

    private fun assertClean(logger: RecordingLogger, scenario: String) {
        assertTrue(logger.lines.isNotEmpty(), "$scenario: the control: something was logged")
        for (line in logger.lines) {
            for (secret in forbidden) {
                assertTrue(secret !in line, "$scenario: log line leaks '$secret': $line")
            }
        }
    }

    @Test
    fun successfulCallLogsMethodPathStatusAndDurationOnly() = runTest {
        val logger = RecordingLogger()
        val h = apiOver(FakeTokenSource(token = token), logger = logger) {
            respond("""{"slug":"$bodyMarker"}""", HttpStatusCode.OK, jsonHeaders)
        }
        h.api.get("/posts", query = listOf("query" to queryMarker), deserializer = Slugged.serializer())

        assertClean(logger, "success")
        val line = logger.lines.single()
        assertTrue(line.startsWith("api: GET /posts -> 200 ("), line)
        assertTrue(line.endsWith(" ms)"), line)
    }

    @Test
    fun everyKindOfOutcomeLogsCleanly() = runTest {
        val scenarios = listOf<Pair<String, suspend (RecordingLogger) -> Unit>>(
            "401 then refreshed" to { logger ->
                val tokens = FakeTokenSource(token = token, outcome = RefreshOutcome.Refreshed(replacement))
                val h = apiOver(tokens, logger = logger) { request ->
                    if (request.headers[HttpHeaders.Authorization] == "Bearer $replacement") respond("""{"slug":"$bodyMarker"}""", HttpStatusCode.OK, jsonHeaders)
                    else respond("$bodyMarker $cookieMarker", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.SetCookie, "sesscookie=$cookieMarker"))
                }
                h.api.get("/account/notifications", query = listOf("q" to queryMarker), deserializer = Slugged.serializer(), authMode = AuthMode.Required)
            },
            "401 twice" to { logger ->
                val tokens = FakeTokenSource(token = token, outcome = RefreshOutcome.Refreshed(replacement))
                val h = apiOver(tokens, logger = logger) { respond(bodyMarker, HttpStatusCode.Unauthorized) }
                h.api.get("/account/notifications", deserializer = Slugged.serializer())
            },
            "401 and the re-login fails" to { logger ->
                val tokens = FakeTokenSource(token = token, outcome = RefreshOutcome.Failed(pl.hejtownik.core.auth.LoginError.FlowChanged(bodyMarker)))
                val h = apiOver(tokens, logger = logger) { respond("", HttpStatusCode.Unauthorized) }
                h.api.get("/account/notifications", deserializer = Slugged.serializer())
            },
            "429 then ok" to { logger ->
                var calls = 0
                val h = apiOver(FakeTokenSource(token = token), logger = logger) {
                    calls++
                    if (calls == 1) respond(bodyMarker, HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "2"))
                    else respond("""{"slug":"x"}""", HttpStatusCode.OK, jsonHeaders)
                }
                h.api.get("/posts", query = listOf("q" to queryMarker), deserializer = Slugged.serializer())
            },
            "429 beyond the cap" to { logger ->
                val h = apiOver(logger = logger) { respond(bodyMarker, HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "999")) }
                h.api.get("/posts", deserializer = Slugged.serializer())
            },
            "400 with a detail" to { logger ->
                val h = apiOver(FakeTokenSource(token = token), logger = logger) { respond("""{"detail":"$bodyMarker"}""", HttpStatusCode.BadRequest, jsonHeaders) }
                h.api.call(
                    HttpMethod.Post,
                    "/posts/x/comments",
                    query = listOf("q" to queryMarker),
                    jsonBody = buildJsonObject { put("content", requestBodyMarker) },
                    deserializer = Slugged.serializer(),
                )
            },
            "500 with an html body" to { logger ->
                val h = apiOver(logger = logger) { respond("<html>$bodyMarker</html>", HttpStatusCode.InternalServerError, jsonHeaders) }
                h.api.get("/posts", deserializer = Slugged.serializer())
            },
            "decoding failure" to { logger ->
                val h = apiOver(logger = logger) { respond("<html>$bodyMarker</html>", HttpStatusCode.OK, jsonHeaders) }
                h.api.get("/posts", deserializer = Slugged.serializer())
            },
            "oversized body" to { logger ->
                val h = apiOver(logger = logger) { respond("""{"slug":"$bodyMarker","pad":"${"x".repeat(1_100_000)}"}""", HttpStatusCode.OK, jsonHeaders) }
                h.api.get("/posts", deserializer = Slugged.serializer())
            },
            "transport failure" to { logger ->
                val h = apiOver(FakeTokenSource(token = token), logger = logger) {
                    throw IOException("reset: https://api.hejto.pl/posts?q=$queryMarker $engineMarker Authorization: Bearer $token")
                }
                h.api.get("/posts", query = listOf("q" to queryMarker), deserializer = Slugged.serializer())
            },
            "rejected hostile path" to { logger ->
                val h = apiOver(FakeTokenSource(token = token), logger = logger) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
                h.api.get("https://evil.example/x?$queryMarker", deserializer = JsonObject.serializer())
            },
            "no content call" to { logger ->
                val h = apiOver(FakeTokenSource(token = token), logger = logger) { respond(bodyMarker, HttpStatusCode.OK, jsonHeaders) }
                h.api.callNoContent(HttpMethod.Delete, "/posts/x/likes")
            },
        )

        for ((name, run) in scenarios) {
            val logger = RecordingLogger()
            run(logger)
            assertClean(logger, name)
        }
    }

    @Test
    fun theLoggedPathNeverIncludesQueryValues() = runTest {
        val logger = RecordingLogger()
        val h = apiOver(logger = logger) { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        h.api.get("/search", query = listOf("query" to queryMarker, "tags[]" to "a"), deserializer = JsonObject.serializer())
        assertEquals(1, logger.lines.size)
        assertTrue("/search " in logger.lines.single(), logger.lines.single())
        assertTrue("?" !in logger.lines.single() && "tags" !in logger.lines.single(), logger.lines.single())
    }

    @Test
    fun aTransportFailureLogsTheExceptionClassNameOnly() = runTest {
        val logger = RecordingLogger()
        val h = apiOver(logger = logger) { throw IOException("$engineMarker https://api.hejto.pl/posts") }
        h.api.get("/posts", deserializer = JsonObject.serializer())
        assertEquals(listOf("api: GET /posts failed: IOException"), logger.lines)
    }

    @Test
    fun retryBookkeepingIsLogged() = runTest {
        val logger = RecordingLogger()
        val tokens = FakeTokenSource(token = token, outcome = RefreshOutcome.Refreshed(replacement))
        var calls = 0
        val h = apiOver(tokens, logger = logger) { request ->
            calls++
            when {
                request.headers[HttpHeaders.Authorization] == "Bearer $token" -> respond("", HttpStatusCode.Unauthorized)
                calls == 2 -> respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "2"))
                else -> respond("{}", HttpStatusCode.OK, jsonHeaders)
            }
        }
        h.api.get("/posts", deserializer = JsonObject.serializer())

        val text = logger.lines.joinToString("\n")
        assertTrue("401" in text && "refreshing token" in text, text)
        assertTrue("429" in text && "waiting 2s" in text, text)
        assertTrue(logger.lines.last().contains("-> 200"), text)
        assertClean(logger, "bookkeeping")
    }
}
