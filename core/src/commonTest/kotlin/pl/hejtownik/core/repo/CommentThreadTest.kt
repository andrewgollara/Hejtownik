package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.threadSize
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class CommentThreadTest {

    private val short = readFixture("comments_replies_missing_page.json").replace("\"total\": 11", "\"total\": 150")
    private val whole = readFixture("comments_replies_whole_thread.json").replace("\"total\": 11", "\"total\": 150")

    @Test
    fun aPageThatLacksRepliesIsAskedAgainWithALimitThatHoldsTheWholeThread() = runTest {
        val limits = ArrayList<String?>()
        val h = apiOver {
            limits += it.url.parameters["limit"]
            respond(if (limits.size == 1) short else whole, HttpStatusCode.OK, jsonHeaders)
        }
        val page = assertIs<ApiResult.Ok<Page<Comment>>>(HejtoPostRepository(h.api).commentThread("s")).value

        assertEquals(listOf<String?>("100", "150"), limits)
        assertEquals(150, page.total)
        assertEquals(3, page.items.size)
        assertEquals(11, page.items.sumOf { it.threadSize() })
    }

    @Test
    fun aCompletePageIsNotAskedForTwice() = runTest {
        var requests = 0
        val h = apiOver { requests++; respond(readFixture("comments_replies_whole_thread.json"), HttpStatusCode.OK, jsonHeaders) }
        val result = HejtoPostRepository(h.api).commentThread("s")
        assertIs<ApiResult.Ok<*>>(result)
        assertEquals(1, requests)
    }

    @Test
    fun theRetryNeverAsksForMoreThanTheServerAllows() = runTest {
        val limits = ArrayList<String?>()
        val h = apiOver {
            limits += it.url.parameters["limit"]
            respond(short.replace("150", "5000"), HttpStatusCode.OK, jsonHeaders)
        }
        HejtoPostRepository(h.api).commentThread("s")
        assertEquals(listOf<String?>("100", "2000"), limits)
    }

    @Test
    fun theSecondAnswerIsTakenAsItIsEvenWhenStillShort() = runTest {
        var requests = 0
        val h = apiOver { requests++; respond(short, HttpStatusCode.OK, jsonHeaders) }
        assertIs<ApiResult.Ok<*>>(HejtoPostRepository(h.api).commentThread("s"))
        assertEquals(2, requests)
    }

    @Test
    fun aFailureOfTheFirstRequestIsReturnedAndNothingElseIsAsked() = runTest {
        var requests = 0
        val h = apiOver { requests++; respond("{}", HttpStatusCode.InternalServerError, jsonHeaders) }
        assertIs<ApiResult.Err>(HejtoPostRepository(h.api).commentThread("s"))
        assertEquals(1, requests)
    }

    @Test
    fun aFailedSecondRequestKeepsTheFirstPage() = runTest {
        var requests = 0
        val h = apiOver {
            requests++
            if (requests == 1) respond(short, HttpStatusCode.OK, jsonHeaders) else respond("{}", HttpStatusCode.InternalServerError, jsonHeaders)
        }
        val page = assertIs<ApiResult.Ok<Page<Comment>>>(HejtoPostRepository(h.api).commentThread("s")).value
        assertEquals(3, page.items.size)
    }
}
