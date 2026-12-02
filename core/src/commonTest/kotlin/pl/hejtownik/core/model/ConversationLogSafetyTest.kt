package pl.hejtownik.core.model

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.repo.BEARER
import pl.hejtownik.core.repo.HejtoConversationRepository
import pl.hejtownik.core.repo.loggedIn
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConversationLogSafetyTest {

    private val marker = "SECRET_MARKER_7f3a"

    private fun lines(): Pair<MutableList<String>, CoreLogger> {
        val lines = mutableListOf<String>()
        return lines to CoreLogger { lines += it }
    }

    @Test
    fun aMalformedItemFailsWithThePathOnly() = runTest {
        val (logged, logger) = lines()
        val h = apiOver(loggedIn(), logger = logger) { respond(readFixture("conversation_malformed_secret_marker.json"), HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoConversationRepository(h.api).list()

        val error = assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(result).error)
        assertFalse(marker in error.toString(), error.toString())
        assertFalse(marker in error.detail)
        assertTrue(error.detail.startsWith("unreadable JSON"), error.detail)
        assertTrue("item 0" in error.detail, error.detail)
        assertTrue(logged.isNotEmpty())
        assertTrue(logged.none { marker in it }, logged.toString())
        assertFalse(logged.any { BEARER.removePrefix("Bearer ") in it })
    }

    @Test
    fun aTruncatedBodyFailsWithoutQuotingIt() = runTest {
        val (logged, logger) = lines()
        val truncated = """{"offset":0,"limit":20,"total":1,"_embedded":{"items":[{"uuid":"m1","content":"$marker and more text"""
        val h = apiOver(loggedIn(), logger = logger) { respond(truncated, HttpStatusCode.OK, jsonHeaders) }

        val repo = HejtoConversationRepository(h.api)
        for (result in listOf(repo.list(), repo.messages("c1"), repo.details("c1", markAsRead = false))) {
            val error = assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(result).error)
            assertFalse(marker in error.toString(), error.toString())
        }
        assertTrue(logged.none { marker in it }, logged.toString())
    }

    @Test
    fun aWrongTypedFieldOfASingleConversationFailsWithoutQuotingIt() = runTest {
        val body = """{"uuid":{"leak":"$marker"},"status":"active"}"""
        val h = apiOver(loggedIn()) { respond(body, HttpStatusCode.OK, jsonHeaders) }

        val error = assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).details("c1", markAsRead = true)).error)

        assertFalse(marker in error.toString(), error.toString())
    }

    @Test
    fun aDecodedPageAndItsMessagesPrintNoText() = runTest {
        val body = """{"offset":0,"limit":20,"total":1,"_embedded":{"items":[
            {"uuid":"m1","author":{"username":"bartek_test"},"content":"$marker content","excerpt":"$marker excerpt","created_at":"2026-11-16T10:00:00+01:00"}]}}"""
        val h = apiOver(loggedIn()) { respond(body, HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoConversationRepository(h.api).messages("c1")

        val page = assertIs<ApiResult.Ok<*>>(result)
        assertFalse(marker in page.toString(), page.toString())
        assertFalse("bartek_test" in page.toString(), page.toString())
        val message = (page.value as pl.hejtownik.core.api.OffsetPage<*>).items.single() as ConversationMessage
        assertEquals("$marker content", message.content, "the text itself is still there for the UI")
        assertEquals("ConversationMessage(uuid=m1)", message.toString())
    }

    @Test
    fun theSendRequestLogsNoText() = runTest {
        val (logged, logger) = lines()
        val h = apiOver(loggedIn(), logger = logger) { respond("", HttpStatusCode.Created) }

        HejtoConversationRepository(h.api).send("c1", "$marker hello")

        assertTrue(logged.isNotEmpty())
        assertTrue(logged.none { marker in it }, logged.toString())
    }

    @Test
    fun trailingGarbageAfterAValidBodyIsSanitizedToo() = runTest {

        val details = """{"uuid":"c1","status":"active"}$marker"""
        val page = """{"offset":0,"limit":20,"total":1,"_embedded":{"items":[{"uuid":"m1"}]}}$marker"""
        val h = apiOver(loggedIn()) { request -> respond(if (request.url.encodedPath.endsWith("/messages")) page else details, HttpStatusCode.OK, jsonHeaders) }
        val repo = HejtoConversationRepository(h.api)

        for (result in listOf(repo.details("c1", markAsRead = false), repo.messages("c1"))) {
            val error = assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(result).error)
            assertTrue(error.detail.startsWith("unreadable JSON"), error.detail)
            assertFalse(marker in error.detail || marker in error.toString(), error.toString())
        }
    }

    @Test
    fun aKeyThatIsSomeonesTextIsNeverPrintedInThePath() {
        val e = kotlinx.serialization.SerializationException("element 7: Expected quotation mark at path: \$._embedded.items[3].$marker.uuid\nJSON input: $marker")

        val clean = sanitizedDecodingError(e).message.orEmpty()

        assertEquals("unreadable JSON (item 7, path \$._embedded.items[3].*.uuid)", clean)
    }

    @Test
    fun aTruncatedBodyWithAHostileKeyFailsWithoutTheKey() = runTest {
        val truncated = """{"offset":0,"_embedded":{"items":[{"$marker":"x"""
        val h = apiOver(loggedIn()) { respond(truncated, HttpStatusCode.OK, jsonHeaders) }

        val error = assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).list()).error)

        assertTrue(error.detail.startsWith("unreadable JSON"), error.detail)
        assertFalse(marker in error.detail || marker in error.toString(), error.toString())
    }

    @Test
    fun theConversationAndUserIdsAreNotInLogsOrDecodingErrors() = runTest {
        val id = "c0000000-0000-4000-8000-0000000000aa"
        val messageId = "m0000000-0000-4000-8000-0000000000bb"
        val (logged, logger) = lines()
        val h = apiOver(loggedIn(), logger = logger) { respond("not json", HttpStatusCode.OK, jsonHeaders) }
        val repo = HejtoConversationRepository(h.api)

        val decoding = assertIs<ApiError.Decoding>(assertIs<ApiResult.Err>(repo.details(id, markAsRead = false)).error)
        repo.deleteMessage(id, messageId)
        repo.send(id, "hello")
        h.api.get("/users/bartek_test", deserializer = kotlinx.serialization.json.JsonElement.serializer(), authMode = pl.hejtownik.core.api.AuthMode.IfAvailable)

        assertEquals("/conversations/{id}", decoding.path)
        val text = logged.joinToString("\n")
        assertFalse(id in text || messageId in text || "bartek_test" in text || id in decoding.toString(), text)
        assertTrue("GET /conversations/{id} -> 200" in text, text)
        assertTrue("DELETE /conversations/{id}/messages/{id} -> 200" in text, text)
        assertTrue("POST /conversations/{id}/messages -> 200" in text, text)
        assertTrue("GET /users/{name} -> 200" in text, text)
    }
}
