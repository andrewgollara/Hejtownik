package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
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

class EngagedPeopleTest {

    private val all = EngagedGroup.entries.toSet()

    private fun envelope(page: Int, pages: Int, items: String) =
        """{"page":$page,"limit":20,"pages":$pages,"total":0,"_embedded":{"items":[$items]}}"""

    private fun comment(uuid: String, author: String, likes: Int = 0, replies: String = "", status: String = "published") =
        """{"uuid":"$uuid","author":{"username":"$author"},"created_at":"2026-01-01T10:00:00+00:00","num_likes":$likes,"status":"$status","replies":[$replies]}"""

    private fun likes(page: Int, pages: Int, vararg names: String) =
        envelope(page, pages, names.joinToString(",") { """{"author":{"username":"$it"}}""" })

    private fun MockRequestHandleScope.json(body: String) = respond(body, HttpStatusCode.OK, jsonHeaders)

    private fun repo(maxRequests: Int = 200, handler: MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        apiOver { handler(it) }.let { h -> h to HejtoEngagedPeopleRepository(HejtoPostRepository(h.api), HejtoReactionRepository(h.api), maxRequests) }

    private fun path(r: HttpRequestData) = r.url.encodedPath + "?" + r.url.encodedQuery

    private fun MockRequestHandleScope.thread(r: HttpRequestData) = when {
        r.url.encodedPath == "/posts/p/comments" && r.url.parameters["page"] == "1" ->
            json(envelope(1, 2, comment("c1", "ala_ma-kota", likes = 1) + "," + comment("c2", "Ola", replies = comment("c3", "ela.x"))))
        r.url.encodedPath == "/posts/p/comments" -> json(envelope(2, 2, comment("c4", "OLA") + "," + comment("c5", "autor") + "," + comment("c6", "ja")))
        r.url.encodedPath == "/posts/p/likes" && r.url.parameters["page"] == "1" -> json(likes(1, 2, "ela.x", "lajk1", "autor"))
        r.url.encodedPath == "/posts/p/likes" -> json(likes(2, 2, "lajk2", "ja"))
        r.url.encodedPath == "/posts/p/comments/c1/likes" -> json(likes(1, 1, "lajk2", "clajk"))
        else -> respond("", HttpStatusCode.NotFound)
    }

    @Test
    fun collectsCommentersThenPostLikersThenCommentLikersDedupedWithoutTheExcluded() = runTest {
        val (_, repo) = repo { thread(it) }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", listOf("Autor", "ja"), all)).value
        assertEquals(listOf("ala_ma-kota", "Ola", "ela.x", "lajk1", "lajk2", "clajk"), result.names)
        assertNull(result.partial)
    }

    @Test
    fun onlyTheChosenGroupsAreRead() = runTest {
        val (h, repo) = repo { thread(it) }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), setOf(EngagedGroup.PostLikers))).value
        assertEquals(listOf("ela.x", "lajk1", "autor", "lajk2", "ja"), result.names)
        assertTrue(h.requests.all { it.url.encodedPath == "/posts/p/likes" })
        assertTrue(h.requests.all { it.method == HttpMethod.Get })
    }

    @Test
    fun commentLikersAloneStillWalkTheCommentsButNameOnlyTheLikers() = runTest {
        val (_, repo) = repo { thread(it) }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), setOf(EngagedGroup.CommentLikers))).value
        assertEquals(listOf("lajk2", "clajk"), result.names)
    }

    @Test
    fun deletedCommentsNameNobodyAndAreNotAskedForLikes() = runTest {
        val (h, repo) = repo {
            if (it.url.encodedPath.endsWith("/comments")) json(envelope(1, 1, comment("d1", "gone", likes = 3, status = "deleted") + "," + comment("c1", "here")))
            else respond("", HttpStatusCode.NotFound)
        }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), all.minus(EngagedGroup.PostLikers))).value
        assertEquals(listOf("here"), result.names)
        assertEquals(1, h.requests.size)
    }

    @Test
    fun aPostNobodyEngagedWithIsAnEmptyOkNotAnError() = runTest {
        val (_, repo) = repo { json(envelope(1, 0, "")) }
        assertEquals(EngagedResult(emptyList()), assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), all)).value)
    }

    @Test
    fun theRequestCapStopsTheRunWithAPartialResult() = runTest {
        val (h, repo) = repo(maxRequests = 2) { thread(it) }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), all)).value
        assertEquals(EngagedPartial.RequestCap, result.partial)
        assertEquals(listOf("ala_ma-kota", "Ola", "ela.x", "autor", "ja"), result.names)
        assertEquals(2, h.requests.size)
    }

    @Test
    fun aNeverEndingListStillStopsAtTheCap() = runTest {
        val (h, repo) = repo(maxRequests = 7) { json(likes(1, 99999, "same")) }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), setOf(EngagedGroup.PostLikers))).value
        assertEquals(EngagedPartial.RequestCap, result.partial)
        assertEquals(7, h.requests.size)
        assertEquals(listOf("same"), result.names)
    }

    @Test
    fun aRateLimitInTheMiddleKeepsWhatWasFoundAndSaysSo() = runTest {
        val (_, repo) = repo {
            if (it.url.encodedPath == "/posts/p/likes") respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1"))
            else thread(it)
        }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), all)).value
        assertEquals(EngagedPartial.RateLimited, result.partial)
        assertEquals(listOf("ala_ma-kota", "Ola", "ela.x", "autor", "ja"), result.names)
    }

    @Test
    fun aSingle429IsWaitedOutAndTheRunGoesOn() = runTest {
        var failedOnce = false
        val (_, repo) = repo {
            if (!failedOnce) {
                failedOnce = true
                respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1"))
            } else json(likes(1, 1, "x"))
        }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), setOf(EngagedGroup.PostLikers))).value
        assertEquals(listOf("x"), result.names)
        assertNull(result.partial)
    }

    @Test
    fun anErrorBeforeAnythingWasReadIsAnErrAndALaterOneIsPartial() = runTest {
        val (_, first) = repo { respond("", HttpStatusCode.InternalServerError) }
        assertIs<ApiResult.Err>(first.collect("p", emptyList(), all))
        val (_, later) = repo { if (it.url.encodedPath.endsWith("/likes")) respond("", HttpStatusCode.InternalServerError) else thread(it) }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(later.collect("p", emptyList(), all)).value
        assertEquals(EngagedPartial.Failed, result.partial)
        assertEquals(5, result.names.size)
    }

    @Test
    fun progressReportsTheRequestCountAndNoNameLeavesThroughIt() = runTest {
        val (_, repo) = repo { thread(it) }
        val seen = mutableListOf<Int>()
        repo.collect("p", emptyList(), all) { seen += it }
        assertEquals((1..seen.size).toList(), seen)
    }

    @Test
    fun hostileUsernamesAreSkippedAndGoodOnesKept() = runTest {

        val bad = listOf("a b", "a\nb", "evil\u202Ename", "zw\u200Bsp", "<script>", "x]", "", "a".repeat(65))
        val (_, repo) = repo { json(likes(1, 1, *(bad + "ok_name-1.x").toTypedArray())) }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), setOf(EngagedGroup.PostLikers))).value
        assertEquals(listOf("ok_name-1.x"), result.names)
    }

    @Test
    fun anAuthorWhoIsAlsoTheViewerIsLeftOutOnce() = runTest {
        val (_, repo) = repo { thread(it) }
        val result = assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", listOf("autor", "AUTOR"), all)).value
        assertTrue(result.names.none { it.equals("autor", ignoreCase = true) })
    }

    @Test
    fun hasNextWithAnEmptyPageEndsTheListInsteadOfLooping() = runTest {
        val (h, repo) = repo { json(envelope(1, 5, "")) }
        assertIs<ApiResult.Ok<EngagedResult>>(repo.collect("p", emptyList(), all))
        assertEquals(2, h.requests.size)
    }

    @Test
    fun cancellingDuringTheBackoffMakesNoFurtherRequests() = runTest {
        val (h, repo) = repo { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "100")) }
        val job = launch { repo.collect("p", emptyList(), all) }

        withContext(Dispatchers.Default) { withTimeout(10_000) { while (h.requests.isEmpty()) delay(1) } }
        runCurrent()
        val before = h.requests.size
        job.cancel()
        advanceUntilIdle()
        assertEquals(before, h.requests.size)
        assertTrue(before >= 1, "the first request was made, and none after the cancel")
    }

    @Test
    fun mentionsKeepTheNamesAsWrittenAndAreChunked() {
        assertEquals(listOf("@a_b @c-d @e.f"), mentionStrings(listOf("a_b", "c-d", "e.f")))
        assertEquals(listOf("@a @b", "@c"), mentionStrings(listOf("a", "b", "c"), limit = 2))
        assertEquals(emptyList(), mentionStrings(emptyList()))
        assertEquals(2, mentionStrings(List(31) { "n$it" }).size)
    }
}
