package pl.hejtownik.core.moderation

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.repo.BEARER
import pl.hejtownik.core.repo.bodyText
import pl.hejtownik.core.repo.loggedIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HejtoModerationWritesTest {
    private fun writes(level: ModeratorLevel, status: HttpStatusCode = HttpStatusCode.NoContent, body: String = "") =
        apiOver(loggedIn()) { respond(body, status, jsonHeaders) }.let { it to HejtoModerationWrites(it.api) { level } }

    private fun decision(draft: ReportDecisionDraft, target: DecisionTarget = DecisionTarget.Post, level: ModeratorLevel = ModeratorLevel.Admin) =
        checkNotNull(ReportDecision.createOrNull(draft, target, level))

    @Test
    fun decisionBodyIsTheWebClientsSerializeDecision() = runTest {
        val (h, w) = writes(ModeratorLevel.Admin)
        val draft = ReportDecisionDraft(
            type = DecisionType.Resolved,
            actions = linkedSetOf(ModerationAction.Deleted, ModerationAction.Warning, ModerationAction.Ban, ModerationAction.AccountObserved),
            comment = "  powod ",
            deleteReason = DeleteReason.Spam,
            textForAuthor = " reklama ",
            warning = " uwaga ",
            ban = BanDraft(BanDuration.Days7, " reason ", " "),
        )
        assertIs<ApiResult.Ok<Unit>>(w.decide("r-1", decision(draft)))
        val req = h.requests.single()
        assertEquals(HttpMethod.Post, req.method)
        assertEquals("/reports/r-1/actions", req.url.encodedPath)
        assertEquals(BEARER, req.headers[HttpHeaders.Authorization])
        assertEquals(
            """{"type":"resolved","comment":"powod","actions":["deleted","warning","ban","account-observed"],"reasonCode":"spam","deletedReason":"reklama","warning":"uwaga","ban":{"duration":"7d","reason":"reason"},"applyToSameResource":true}""",
            req.bodyText(),
        )
    }

    @Test
    fun postEditActionsCarryTheirParts() = runTest {
        val (h, w) = writes(ModeratorLevel.Moderator1)
        val draft = ReportDecisionDraft(
            type = DecisionType.Resolved,
            actions = linkedSetOf(ModerationAction.TagsFixed, ModerationAction.Flagged, ModerationAction.CommunityChanged, ModerationAction.ModeratorNote),
            tags = listOf("ok_tag", "inny"),
            flags = listOf(ContentFlag.Nsfw, ContentFlag.WarContent),
            community = "kuchnia",
            moderatorNote = "nota",
            applyToSameResource = false,
        )
        w.decide("r-2", decision(draft, level = ModeratorLevel.Moderator1))
        assertEquals(
            """{"type":"resolved","actions":["tags-fixed","flagged","community-changed","moderator-note"],"tags":["ok_tag","inny"],"flags":["nsfw","war_content"],"community":"kuchnia","moderatorNote":"nota","applyToSameResource":false}""",
            h.requests.single().bodyText(),
        )
    }

    @Test
    fun aRejectionOnlyObserves() = runTest {
        val (h, w) = writes(ModeratorLevel.Moderator1)
        w.decide("r-3", decision(ReportDecisionDraft(DecisionType.Rejected, setOf(ModerationAction.AccountObserved)), DecisionTarget.User, ModeratorLevel.Moderator1))
        assertEquals("""{"type":"rejected","actions":["account-observed"],"applyToSameResource":true}""", h.requests.single().bodyText())
    }

    @Test
    fun aDecisionAboveTheCurrentLevelIsNotSent() = runTest {
        val (h, w) = writes(ModeratorLevel.Moderator1)
        val admin = decision(ReportDecisionDraft(DecisionType.Resolved, setOf(ModerationAction.Warning), warning = "uwaga"))
        assertEquals(ApiResult.Err(ApiError.Forbidden), w.decide("r", admin))
        val (h2, user) = writes(ModeratorLevel.User)
        assertEquals(ApiResult.Err(ApiError.Forbidden), user.decide("r", decision(ReportDecisionDraft(DecisionType.Resolved, setOf(ModerationAction.AccountObserved)))))
        assertTrue(h.requests.isEmpty() && h2.requests.isEmpty())
    }

    @Test
    fun deletePostAndCommentSendTheReasonBody() = runTest {
        val (h, w) = writes(ModeratorLevel.Moderator1)
        w.deleteContent(DecisionTarget.Post, "moj-wpis", null, DeleteReason.Spam, " ")
        w.deleteContent(DecisionTarget.Comment, "c-uuid", "moj-wpis", DeleteReason.Harassment, " tekst dla autora ")
        val (post, comment) = h.requests
        assertEquals(HttpMethod.Delete, post.method)
        assertEquals("/posts/moj-wpis", post.url.encodedPath)
        assertEquals("""{"reason":"Spam"}""", post.bodyText())
        assertEquals("/posts/moj-wpis/comments/c-uuid", comment.url.encodedPath)
        assertEquals("""{"reason":"tekst dla autora"}""", comment.bodyText())
        assertEquals(null, post.url.parameters["hard"])
    }

    @Test
    fun aCommentDeleteWithoutItsPostIsRejectedBeforeSending() = runTest {
        val (h, w) = writes(ModeratorLevel.Moderator1)
        assertIs<ApiResult.Err>(w.deleteContent(DecisionTarget.Comment, "c", null, DeleteReason.Spam, null))
        assertIs<ApiResult.Err>(w.deleteContent(DecisionTarget.User, "u", null, DeleteReason.Spam, null))
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun restoreIsAPatchOfStatusAndNeedsTheSeniorRole() = runTest {
        val (h, w) = writes(ModeratorLevel.Moderator)
        assertIs<ApiResult.Ok<Unit>>(w.restorePost("moj-wpis"))
        val req = h.requests.single()
        assertEquals(HttpMethod.Patch, req.method)
        assertEquals("/posts/moj-wpis", req.url.encodedPath)
        assertEquals("""{"status":"published"}""", req.bodyText())
        val (h2, junior) = writes(ModeratorLevel.Moderator1)
        assertEquals(ApiResult.Err(ApiError.Forbidden), junior.restorePost("x"))
        assertTrue(h2.requests.isEmpty())
    }

    @Test
    fun flagsAreOnePatchPerFieldWithZeroOneBooleans() = runTest {
        val (h, w) = writes(ModeratorLevel.Moderator1)
        assertIs<ApiResult.Ok<Unit>>(w.setPostFlags("s", nsfw = true, community = " kuchnia ", moderatorNote = ""))
        assertEquals(listOf("""{"nsfw":1}""", """{"community":"kuchnia"}""", """{"moderator_note":""}"""), h.requests.map { it.bodyText() })
        assertTrue(h.requests.all { it.method == HttpMethod.Patch && it.url.encodedPath == "/posts/s" })
        w.setPostFlags("s", nsfw = false, community = null, moderatorNote = null)
        assertEquals("""{"nsfw":0}""", h.requests.last().bodyText())
    }

    @Test
    fun flagsStopAtTheFirstRefusalAndRejectNothingToDo() = runTest {
        val (h, w) = writes(ModeratorLevel.Moderator1, HttpStatusCode.Forbidden, """{"detail":"no"}""")
        assertEquals(ApiError.Forbidden, (w.setPostFlags("s", true, "c", "n") as ApiResult.Err).error)
        assertEquals(1, h.requests.size)
        val (h2, w2) = writes(ModeratorLevel.Moderator1)
        assertIs<ApiResult.Err>(w2.setPostFlags("s", null, null, null))
        assertIs<ApiResult.Err>(w2.setPostFlags("s", null, "  ", null))
        assertTrue(h2.requests.isEmpty())
    }

    @Test
    fun warnPostsTheReasonAndValidatesItsLength() = runTest {
        val (h, w) = writes(ModeratorLevel.Moderator, HttpStatusCode.Created)
        assertIs<ApiResult.Ok<Unit>>(w.warnUser("jan", " prosze sie uspokoic "))
        val req = h.requests.single()
        assertEquals(HttpMethod.Post, req.method)
        assertEquals("/users/jan/warnings", req.url.encodedPath)
        assertEquals("""{"reason":"prosze sie uspokoic"}""", req.bodyText())
        assertIs<ApiResult.Err>(w.warnUser("jan", "ab"))
        assertIs<ApiResult.Err>(w.warnUser("jan", "x".repeat(1001)))
        assertEquals(1, h.requests.size)
        val (h2, junior) = writes(ModeratorLevel.Moderator1)
        assertEquals(ApiResult.Err(ApiError.Forbidden), junior.warnUser("jan", "abc"))
        assertTrue(h2.requests.isEmpty())
    }

    @Test
    fun serverAnswersAreTypedAndNeverEndTheSession() = runTest {
        suspend fun answer(status: HttpStatusCode, body: String = ""): Pair<ApiError, Int> {
            val (h, w) = writes(ModeratorLevel.Admin, status, body)
            val result = w.restorePost("s") as ApiResult.Err
            return result.error to h.requests.size
        }
        assertEquals(ApiError.Forbidden to 1, answer(HttpStatusCode.Forbidden))
        assertEquals(ApiError.NotFound to 1, answer(HttpStatusCode.NotFound))

        assertEquals(ApiError.Unauthorized to 1, answer(HttpStatusCode.Unauthorized))
        val (error, count) = answer(HttpStatusCode.BadRequest, """{"errors":{"children":{}}}""")
        assertIs<ApiError.Validation>(error)
        assertEquals(1, count)
    }

    @Test
    fun decisionBodyIsAJsonObject() {
        val body = HejtoModerationWrites.decisionBody(ReportDecisionDraft(DecisionType.Resolved, setOf(ModerationAction.AccountObserved)))
        assertIs<JsonObject>(body)
        assertEquals(setOf("type", "actions", "applyToSameResource"), body.keys)
    }
}
