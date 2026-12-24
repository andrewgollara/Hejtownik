package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class QuestProblemTest {
    @Test
    fun everyStatusHasItsOwnReading() {
        assertEquals(QuestProblem.SignedOut, ApiError.Unauthorized.toQuestProblem())
        assertEquals(QuestProblem.NotAllowed(), ApiError.Forbidden.toQuestProblem())
        assertEquals(QuestProblem.NotAvailable, ApiError.NotFound.toQuestProblem())
        assertEquals(QuestProblem.NotNow(null), ApiError.Conflict.toQuestProblem())
        assertEquals(QuestProblem.TooManyRequests(30.seconds), ApiError.RateLimited(30.seconds).toQuestProblem())
        assertEquals(QuestProblem.Server, ApiError.Server(503).toQuestProblem())
    }

    @Test
    fun aValidationAnswerKeepsItsTextShortenedAndSingleLine() {
        val p = assertIs<QuestProblem.Refused>(ApiError.Validation("Za wcześnie\n" + "x".repeat(500)).toQuestProblem())
        val detail = assertIs<String>(p.detail)
        assertTrue(detail.length <= QuestServerText.MAX_LENGTH, "capped: ${detail.length}")
        assertEquals(false, detail.contains('\n'))
        assertTrue(detail.startsWith("Za wcześnie x"))
    }

    @Test
    fun aTransportFailureIsOffline() {
        assertEquals(QuestProblem.Offline, ApiError.Network(RuntimeException("secret url")).toQuestProblem())
        assertEquals(QuestProblem.Unexpected, ApiError.Decoding("/account/quests", "x").toQuestProblem())
    }



    @Test
    fun theServersWordsRideAlongWithEachRefusal() {
        assertEquals(QuestProblem.NotAllowed("Konto zablokowane"), ApiResult.Err(ApiError.Forbidden, "Konto zablokowane").toQuestProblem())
        assertEquals(QuestProblem.NotNow("Za wcześnie"), ApiResult.Err(ApiError.Conflict, "Za wcześnie").toQuestProblem())
        assertEquals(QuestProblem.TooManyRequests(null, "Zwolnij"), ApiResult.Err(ApiError.RateLimited(null), "Zwolnij").toQuestProblem())
        assertEquals(QuestProblem.Refused("Zły"), ApiResult.Err(ApiError.Validation("Zły")).toQuestProblem())
    }

    @Test
    fun withoutAnyWordsTheProblemIsTheBareOne() {
        assertEquals(QuestProblem.NotNow(null), ApiResult.Err(ApiError.Conflict, null).toQuestProblem())
        assertEquals(QuestProblem.NotNow(null), ApiResult.Err(ApiError.Conflict, "   ").toQuestProblem())
        assertEquals(QuestProblem.Refused(null), ApiResult.Err(ApiError.Validation("HTTP 400")).toQuestProblem(), "the status fallback is not the server's words")
    }

    @Test
    fun theTextCanOnlyBeReadAsOneShortLineOfPlainWords() {
        assertEquals("Za wcześnie na kolejne wyzwanie", QuestServerText.clean("  Za\twcześnie \n\r na   kolejne\u0000 wyzwanie  "))
        assertNull(QuestServerText.clean(null))
        assertNull(QuestServerText.clean(" \n\t "))
        assertEquals("abc", QuestServerText.clean("a‮b​c⁦"), "direction and zero width characters are dropped")
        val long = QuestServerText.clean("słowo ".repeat(100))
        assertNotNullAndShort(long)
        assertTrue(long!!.endsWith("…"), "a cut text says so")
    }

    private fun assertNotNullAndShort(text: String?) {
        assertTrue(text != null && text.length <= QuestServerText.MAX_LENGTH, "length ${text?.length}")
    }

    @Test
    fun rawJsonOrHtmlIsNeverShown() {
        assertNull(QuestServerText.clean("""{"message":"Za wcześnie","code":409}"""))
        assertNull(QuestServerText.clean("""[1,2]"""))
        assertNull(QuestServerText.clean("<html><body>Bad gateway</body></html>"))
        assertNull(QuestServerText.clean("  <!doctype html>"))
        assertEquals("Wartość {x} jest zła", QuestServerText.clean("Wartość {x} jest zła"), "braces inside plain words are fine")
    }

    @Test
    fun aCutNeverEndsInHalfASurrogatePair() {
        val text = "a".repeat(QuestServerText.MAX_LENGTH - 2) + "😀😀"
        val cleaned = assertIs<String>(QuestServerText.clean(text))
        assertTrue(cleaned.length <= QuestServerText.MAX_LENGTH)
        assertTrue(
            cleaned.indices.none { i ->
                (cleaned[i].isHighSurrogate() && !(cleaned.getOrNull(i + 1)?.isLowSurrogate() ?: false)) ||
                    (cleaned[i].isLowSurrogate() && !(cleaned.getOrNull(i - 1)?.isHighSurrogate() ?: false))
            },
            "a surrogate was cut in half: $cleaned",
        )
    }

    @Test
    fun invisibleTagCharactersAndLoneSurrogatesAreDropped() {
        val tag = "\uDB40\uDC41"
        assertEquals("Masz wyzwanie", QuestServerText.clean("Masz$tag wyzwanie\uD83D"))
        assertEquals("a😀b", QuestServerText.clean("a😀\uDC00b"))
    }



    private suspend fun refusal(status: HttpStatusCode, body: String, headers: io.ktor.http.Headers = jsonHeaders): QuestProblem {
        val h = apiOver(loggedIn()) { respond(body, status, headers) }
        val result = HejtoQuestRepository(h.api).start()
        return assertIs<ApiResult.Err>(result).toQuestProblem()
    }

    @Test
    fun a409BodyReachesTheScreenAsPlainText() = runTest {
        assertEquals(
            QuestProblem.NotNow("Masz już aktywne wyzwanie."),
            refusal(HttpStatusCode.Conflict, """{"message":"Masz już aktywne wyzwanie."}"""),
        )
        assertEquals(QuestProblem.NotNow("Zbyt wcześnie"), refusal(HttpStatusCode.Conflict, """{"title":"Conflict","detail":"Zbyt wcześnie"}"""))
    }

    @Test
    fun a403And400BodiesReachTheScreenToo() = runTest {
        assertEquals(QuestProblem.NotAllowed("Wyzwania są wyłączone"), refusal(HttpStatusCode.Forbidden, """{"message":"Wyzwania są wyłączone"}"""))
        assertEquals(QuestProblem.Refused("Zły"), refusal(HttpStatusCode.BadRequest, """{"message":"Zły"}"""))
    }

    @Test
    fun a429BodyReachesTheScreenWithItsRetryAfter() = runTest {
        val problem = refusal(
            HttpStatusCode.TooManyRequests,
            """{"message":"Za dużo prób"}""",
            headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.RetryAfter to listOf("3600")),
        )
        assertEquals(QuestProblem.TooManyRequests(3600.seconds, "Za dużo prób"), problem)
    }

    @Test
    fun aRateLimitedStartIsNeverSentAgainByItself() = runTest {
        val h = apiOver(loggedIn()) {
            respond("""{"message":"Chwila"}""", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.RetryAfter to listOf("1")))
        }
        val result = HejtoQuestRepository(h.api).start()
        assertEquals(QuestProblem.TooManyRequests(1.seconds, "Chwila"), assertIs<ApiResult.Err>(result).toQuestProblem())
        assertEquals(1, h.requests.size, "the person taps again, the client does not")
    }

    @Test
    fun aBodyThatIsNotWordsIsDroppedNotShown() = runTest {
        assertEquals(QuestProblem.NotNow(null), refusal(HttpStatusCode.Conflict, "<html>409</html>"))
        assertEquals(QuestProblem.NotNow(null), refusal(HttpStatusCode.Conflict, ""))
        assertEquals(QuestProblem.NotNow(null), refusal(HttpStatusCode.Conflict, """{"unrelated":true}"""))
        assertEquals(QuestProblem.NotNow(null), refusal(HttpStatusCode.Conflict, "{not json at all"), "a broken JSON is raw JSON")
        assertEquals(QuestProblem.NotAllowed(null), refusal(HttpStatusCode.Forbidden, "[1,2,3]"))
    }

    @Test
    fun aHostileBodyIsCleanedAndCapped() = runTest {
        val problem = refusal(HttpStatusCode.Conflict, """{"message":"Linia 1\n‮Drugi\u0007 wiersz ${"x".repeat(900)}"}""")
        val detail = assertIs<String>(assertIs<QuestProblem.NotNow>(problem).detail)
        assertTrue(detail.length <= QuestServerText.MAX_LENGTH)
        assertTrue(detail.none { it.isISOControl() || it == '‮' })
        assertTrue(detail.startsWith("Linia 1 Drugi wiersz"))
    }
}
