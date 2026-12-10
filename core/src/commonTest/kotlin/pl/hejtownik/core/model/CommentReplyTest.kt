package pl.hejtownik.core.model

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.repo.HejtoPostRepository
import pl.hejtownik.core.repo.commentThread
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommentReplyTest {

    private suspend fun thread(): List<Comment> {
        val h = apiOver { respond(readFixture("comments_thread_with_replies_to_replies.json"), HttpStatusCode.OK, jsonHeaders) }
        val result = HejtoPostRepository(h.api).commentThread("przykladowy-wpis")
        return (result as ApiResult.Ok).value.items
    }

    private fun List<Comment>.flatten(): List<Pair<Comment, Int>> {
        val out = ArrayList<Pair<Comment, Int>>()
        fun walk(comment: Comment, depth: Int) {
            out += comment to depth
            comment.replies.forEach { walk(it, depth + 1) }
        }
        forEach { walk(it, 0) }
        return out
    }

    private fun Comment.flatten(): List<Pair<Comment, Int>> = listOf(this).flatten()

    @Test
    fun theThreadHoldsEveryCommentTheApiSentAndFiveSitBelowTheSecondLevel() = runTest {
        val roots = thread()
        val all = roots.flatten()

        assertEquals(32, roots.sumOf { it.threadSize() })
        assertEquals(12, all.count { it.second == 0 })
        assertEquals(15, all.count { it.second == 1 })
        assertEquals(5, all.count { it.second == 2 })
        assertEquals(5, roots.countBelowSiteDepth())
        assertEquals(27, all.count { it.second <= SITE_COMMENT_DEPTH })
    }

    @Test
    fun theFixtureCarriesNoRealAccounts() {
        val raw = readFixture("comments_thread_with_replies_to_replies.json")
        assertTrue(Regex("\"username\": \"Autor\\d+\"").findAll(raw).count() == 32)
        assertTrue("avatar" !in raw && "hejto.pl" !in raw)
    }

    @Test
    fun placeOfFindsTheDepthAndTheTopLevelCommentOfEveryComment() = runTest {
        val roots = thread()
        val all = roots.flatten()
        for (root in roots) {
            for ((comment, depth) in root.flatten()) {
                val place = assertNotNull(roots.placeOf(comment.uuid))
                assertEquals(depth, place.depth)
                assertEquals(root.uuid, place.rootUuid)
            }
        }
        assertNull(roots.placeOf("missing"))
        assertEquals(32, all.size)
    }

    @Test
    fun aReplyToATopLevelCommentGoesUnderItWithoutAMention() = runTest {
        val roots = thread()
        val top = roots.first { it.replies.isNotEmpty() }
        val place = assertNotNull(roots.placeOf(top.uuid))

        val plan = replyPlan(top.uuid, top.author.username, place.depth, place.rootUuid)

        assertEquals(top.uuid, plan.parent)
        assertEquals("tak", plan.textFor("tak"))
    }

    @Test
    fun aReplyToAReplyGoesUnderTheTopLevelCommentWithTheMention() = runTest {
        val roots = thread()
        val top = roots.first { it.replies.isNotEmpty() }
        val reply = top.replies.first()
        val place = assertNotNull(roots.placeOf(reply.uuid))
        assertEquals(1, place.depth)

        val plan = replyPlan(reply.uuid, reply.author.username, place.depth, place.rootUuid)

        assertEquals(top.uuid, plan.parent)
        assertEquals("@${reply.author.username} tak", plan.textFor("tak"))
    }

    @Test
    fun aReplyToAReplyToAReplyGoesUnderTheTopLevelCommentToo() = runTest {
        val roots = thread()
        val (top, deep) = roots.flatMap { root -> root.flatten().filter { it.second == 2 }.map { root to it.first } }.first()
        val place = assertNotNull(roots.placeOf(deep.uuid))
        assertEquals(2, place.depth)

        val plan = replyPlan(deep.uuid, deep.author.username, place.depth, place.rootUuid)

        assertEquals(top.uuid, plan.parent)
        assertEquals("@${deep.author.username} tak", plan.textFor("tak"))
    }

    @Test
    fun aTextThatAlreadyStartsWithTheMentionIsNotPrefixedTwice() {
        val plan = replyPlan("c2", "jan_k", depth = 1, threadRootUuid = "c1")

        assertEquals("@jan_k tak", plan.textFor("@jan_k tak"))
        assertEquals("@jan_k", plan.textFor("@jan_k"))
        assertEquals("@jan_k @jan_k2 tak", plan.textFor("@jan_k2 tak"))
    }

    @Test
    fun aBlankTextGetsNoMention() {
        val plan = replyPlan("c2", "jan_k", depth = 1, threadRootUuid = "c1")

        assertEquals("", plan.textFor(""))
        assertEquals("  ", plan.textFor("  "))
    }
}
