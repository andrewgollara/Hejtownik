package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.NoTokenSource
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.QuestStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class QuestRepositoryTest {

    @Test
    fun listAsksForTheFirstPageOfTwentyNewestFirstWithTheBearer() = runTest {
        val h = harnessReplaying("quests_page1_hand_made.json", loggedIn())

        val result = HejtoQuestRepository(h.api).list()

        val page = assertIs<ApiResult.Ok<*>>(result).value as pl.hejtownik.core.api.Page<*>
        assertEquals(4, page.items.size)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/account/quests", request.url.encodedPath)
        assertEquals("page=1&limit=20&orderBy=createdAt&orderDir=desc", request.url.encodedQuery)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun listWithoutALoginSendsNothing() = runTest {
        val h = harnessReplaying("quests_page1_hand_made.json", NoTokenSource)

        val result = HejtoQuestRepository(h.api).list()

        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun anEmptyHistoryIsAnEmptyPage() = runTest {
        val h = harnessReplaying("quests_page_empty_hand_made.json", loggedIn())

        val page = (HejtoQuestRepository(h.api).list() as ApiResult.Ok).value

        assertTrue(page.items.isEmpty())
        assertEquals(QuestStatus.Active, QuestStatus.fromWire("ACTIVE"))
    }

    @Test
    fun startIsAPostWithoutABodyAndThe201IsSuccess() = runTest {
        val h = apiOver(loggedIn()) { created() }

        val result = HejtoQuestRepository(h.api).start()

        assertEquals(ApiResult.Ok(Unit), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/account/quests", request.url.encodedPath)
        assertEquals("", request.url.encodedQuery)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertIs<io.ktor.http.content.OutgoingContent.NoContent>(request.body)
    }

    @Test
    fun startWithoutALoginSendsNothing() = runTest {
        val h = apiOver(NoTokenSource) { created() }

        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoQuestRepository(h.api).start())
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun startErrorsKeepTheApisOwnTypes() = runTest {
        val expected = mapOf(
            HttpStatusCode.Forbidden to ApiError.Forbidden,
            HttpStatusCode.NotFound to ApiError.NotFound,
            HttpStatusCode.Conflict to ApiError.Conflict,
        )
        for ((status, error) in expected) {
            val h = apiOver(loggedIn()) { respond("""{"message":"x"}""", status, jsonHeaders) }
            assertEquals(error, assertIs<ApiResult.Err>(HejtoQuestRepository(h.api).start()).error, status.toString())
        }
        val h400 = apiOver(loggedIn()) { respond("""{"message":"Za wcześnie"}""", HttpStatusCode.BadRequest, jsonHeaders) }
        val err = assertIs<ApiResult.Err>(HejtoQuestRepository(h400.api).start())
        assertEquals("Za wcześnie", assertIs<ApiError.Validation>(err.error).detail)
    }
}
