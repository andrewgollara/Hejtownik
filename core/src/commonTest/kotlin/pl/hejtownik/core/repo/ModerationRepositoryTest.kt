package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.model.ReportSource
import pl.hejtownik.core.model.ReportStatus
import pl.hejtownik.core.model.ReportedType
import pl.hejtownik.core.model.groupedByContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModerationRepositoryTest {

    private val list = """
        {"page":1,"limit":20,"pages":2,"total":3,"_embedded":{"items":[
          {"uuid":"r1","reason":"spam-flood","author":{"username":"reporter"},"type":"post","identifier":"post-a","status":"pending","source":"user",
           "created_at":"2026-11-20T10:00:00+01:00","actions":[],"precedent":[],
           "suggestion":{"status":"done","decision":"resolved","actions":["deleted"],"reason_code":"spam","consider_ban":true,"confidence":87,"justification":"looks like spam","agreed":null},
           "resource":{"slug":"post-a","title":"Tytul","author":{"username":"poster"}}},
          {"uuid":"r2","reason":"other","other":"hmm","author":[],"type":"post","identifier":"post-a","status":"pending","source":"automoderator","suggestion":[],"snapshot":{"content_plain":"tekst"}},
          {"uuid":"r3","reason":"harassment-and-aggression","type":"post_comment","identifier":"c-1","status":"resolved","decided_at":"2026-11-21T10:00:00+01:00",
           "actions":[{"type":"resolved","actions":["deleted"],"reason_code":"harassment","author":{"username":"mod"}}],"resource":[]}
        ]}}
    """.trimIndent()

    private fun repo(level: ModeratorLevel, body: String = list, status: HttpStatusCode = HttpStatusCode.OK) =
        apiOver(loggedIn()) { respond(body, status, jsonHeaders) }.let { it to moderationRepository(it.api) { level } }

    @Test
    fun belowModeratorNothingIsSent() = runTest {
        val (h, repo) = repo(ModeratorLevel.User)
        assertEquals(ApiError.Forbidden, (repo.reports(ReportFilter()) as ApiResult.Err).error)
        assertEquals(ApiError.Forbidden, (repo.report("r1") as ApiResult.Err).error)
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun reportsSendsTheDocumentedFilters() = runTest {
        val (h, repo) = repo(ModeratorLevel.Moderator1)
        val page = (repo.reports(
            ReportFilter(
                type = ReportedType.Post, status = ReportStatus.Pending, source = ReportSource.Automoderator, suggestionAgreed = false,
                reason = "spam-flood", orderBy = ReportOrder.DecidedAt, descending = false, limit = 12,
            ),
            page = 2,
        ) as ApiResult.Ok).value
        val q = h.requests.single().url.parameters
        assertEquals(HttpMethod.Get, h.requests.single().method)
        assertEquals("/reports", h.requests.single().url.encodedPath)
        assertEquals("post", q["type"])
        assertEquals("pending", q["status"])
        assertEquals("automoderator", q["source"])
        assertEquals("0", q["suggestionAgreed"])
        assertEquals("spam-flood", q["reason"])
        assertEquals("r.decidedAt", q["orderBy"])
        assertEquals("asc", q["orderDir"])
        assertEquals("2", q["page"])
        assertEquals("20", q["limit"])
        assertEquals("Bearer TEST_TOKEN", h.requests.single().headers[HttpHeaders.Authorization])
        assertEquals(3, page.items.size)
    }

    @Test
    fun decodesSuggestionsLenientlyAndGroupsByContent() = runTest {
        val (_, repo) = repo(ModeratorLevel.Moderator)
        val items = (repo.reports(ReportFilter()) as ApiResult.Ok).value.items
        val first = items[0]
        assertEquals(87, first.suggestion?.confidencePercent)
        assertTrue(first.suggestion!!.considerBan)
        assertNull(first.suggestion!!.agreed)
        assertEquals("poster", first.reported?.authorName)
        assertNull(items[1].author, "PHP [] author")
        assertNull(items[1].suggestion, "PHP [] suggestion")
        assertEquals("tekst", items[1].reported?.excerpt, "snapshot is used when there is no resource")
        assertNull(items[2].reported, "no content is null, shown as unavailable")
        assertEquals("mod", items[2].actions.single().author?.username)

        val groups = items.groupedByContent()
        assertEquals(listOf("post:post-a", "post_comment:c-1"), groups.map { it.key })
        assertEquals(2, groups[0].reports.size)
        assertTrue(groups[0].hasAutomoderator)
        assertEquals(listOf("spam-flood" to 1, "other" to 1), groups[0].reasonCounts)
        assertEquals("Tytul", groups[0].content?.excerpt)
    }

    @Test
    fun oneReportAndPathSafety() = runTest {
        val (h, repo) = repo(ModeratorLevel.Moderator1, """{"uuid":"r9","type":"user","identifier":"x","status":"pending"}""")
        assertEquals("r9", (repo.report("r9") as ApiResult.Ok).value.uuid)
        assertEquals("/reports/r9", h.requests.single().url.encodedPath)
        assertIs<ApiResult.Err>(repo.report("  "))
        assertEquals(1, h.requests.size)
    }

    @Test
    fun forbiddenAndUnauthorizedAreUnavailableNotLogout() = runTest {
        val (_, forbidden) = repo(ModeratorLevel.Moderator1, "", HttpStatusCode.Forbidden)
        assertEquals(ApiError.Forbidden, (forbidden.reports(ReportFilter()) as ApiResult.Err).error)
        val (_, unauthorized) = repo(ModeratorLevel.Moderator1, "", HttpStatusCode.Unauthorized)
        assertEquals(ApiError.Unauthorized, (unauthorized.reports(ReportFilter()) as ApiResult.Err).error)
    }

    @Test
    fun reportToStringPrintsNoText() = runTest {
        val (_, repo) = repo(ModeratorLevel.Moderator1)
        val r = (repo.reports(ReportFilter()) as ApiResult.Ok).value.items[1]
        assertTrue("hmm" !in r.toString() && "tekst" !in r.toString())
    }
}
