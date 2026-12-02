package pl.hejtownik.core.model

import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class CommentModelTest {

    private val json = HejtoJson.default

    private fun comment(text: String): Comment = json.decodeFromString(Comment.serializer(), text)

    @Test
    fun recordedCommentsPageDecodes() {
        val page = json.decodeFromString(Page.serializer(Comment.serializer()), readFixture("comments_page1_limit3.json"))
        assertEquals(1, page.page)
        assertEquals(3, page.limit)
        assertTrue(page.items.size in 1..3, "items=${page.items.size}")
        for (comment in page.items) {
            assertTrue(comment.uuid.isNotBlank(), "uuid")
            assertTrue(comment.postSlug.orEmpty().isNotBlank(), "post_slug")
            assertTrue(comment.author.username.isNotBlank(), "author.username")
            assertTrue(comment.createdAt > Instant.parse("2020-01-01T00:00:00Z"), "created_at")
            assertTrue(comment.contentPlain.isNotBlank(), "content_plain")
            assertNull(comment.parent, "the recorded top-level comments have no parent")
        }
    }

    @Test
    fun aRealThreadWithAReplyDecodesAndTheReplyCarriesNoParent() {

        val thread = comment(readFixture("comment_with_reply.json"))

        assertNull(thread.parent)
        assertTrue(thread.replies.isNotEmpty(), "the recorded thread has replies")
        for (reply in thread.replies) {
            assertTrue(reply.uuid.isNotBlank() && reply.author.username.isNotBlank())
            assertTrue(reply.contentPlain.isNotBlank())
            assertNull(reply.parent, "as received; PostRepository.comments fills it in from the nesting")
            assertTrue(reply.createdAt >= thread.createdAt, "a reply is not older than its thread")
        }
    }

    @Test
    fun everyFieldMapsFromItsSnakeCaseName() {
        val decoded = comment(
            """
            {
              "uuid":"c1","content":"[@bob](/uzytkownik/bob) hi","content_plain":"@bob hi",
              "images":[{"urls":{"250x250":"https://cdn.example/c.png"},"type":"image","uuid":"i1","position":1}],
              "content_links":[],"post_slug":"the-post","status":"published","explicit_language":true,
              "post":{"title":"ignored","slug":"the-post"},
              "author":{"username":"alice","current_rank":"Sum","current_color":"#ff9034","sponsor":true},
              "num_likes":19,"num_reports":0,"is_liked":true,"is_reported":false,"replies":[],"likes_enabled":false,
              "created_at":"2026-09-29T07:03:42+02:00","updated_at":"2026-09-29T08:00:00+02:00"
            }
            """.trimIndent(),
        )

        assertEquals("c1", decoded.uuid)
        assertEquals("[@bob](/uzytkownik/bob) hi", decoded.content)
        assertEquals("@bob hi", decoded.contentPlain)
        assertEquals("i1", decoded.images.single().uuid)
        assertEquals("alice", decoded.author.username)
        assertEquals("Sum", decoded.author.rank)
        assertTrue(decoded.author.sponsor)
        assertEquals(Instant.parse("2026-09-29T05:03:42Z"), decoded.createdAt)
        assertEquals(Instant.parse("2026-09-29T06:00:00Z"), decoded.updatedAt)
        assertNull(decoded.parent)
        assertEquals(19, decoded.numLikes)
        assertTrue(decoded.isLiked)
        assertEquals("the-post", decoded.postSlug)
        assertEquals("published", decoded.status)
        assertFalse(decoded.likesEnabled)
        assertTrue(decoded.explicitLanguage)
        assertEquals(emptyList(), decoded.replies)
    }

    @Test
    fun aReplyCarriesItsParentWhetherTheApiSendsAUuidOrTheParentObject() {
        val top = comment(
            """
            {"uuid":"c1","content":"top","post_slug":"p","author":{"username":"a"},"created_at":"2026-09-29T07:00:00+02:00",
             "replies":[
               {"uuid":"c2","content":"as object","post_slug":"p","author":{"username":"b"},"created_at":"2026-09-29T08:00:00+02:00",
                "parent":{"uuid":"c1","content":"top","author":{"username":"a"}}},
               {"uuid":"c3","content":"as string","post_slug":"p","author":{"username":"c"},"created_at":"2026-09-29T09:00:00+02:00","parent":"c1"}
             ]}
            """.trimIndent(),
        )

        assertNull(top.parent)
        assertEquals(listOf("c2", "c3"), top.replies.map { it.uuid })
        assertEquals(listOf("c1", "c1"), top.replies.map { it.parent })
    }

    @Test
    fun repliesNestToAnyDepth() {
        val top = comment(
            """
            {"uuid":"c1","author":{"username":"a"},"created_at":"2026-09-29T07:00:00+02:00","replies":[
              {"uuid":"c2","author":{"username":"b"},"created_at":"2026-09-29T08:00:00+02:00","parent":"c1","replies":[
                {"uuid":"c3","author":{"username":"c"},"created_at":"2026-09-29T09:00:00+02:00","parent":"c2"}]}]}
            """.trimIndent(),
        )
        assertEquals("c3", top.replies.single().replies.single().uuid)
        assertEquals("c2", top.replies.single().replies.single().parent)
    }

    @Test
    fun anExplicitNullOrEmptyParentIsNoParent() {
        val base = "\"uuid\":\"c1\",\"author\":{\"username\":\"a\"},\"created_at\":\"2026-09-29T07:00:00+02:00\""
        assertNull(comment("{$base,\"parent\":null}").parent)
        assertNull(comment("{$base,\"parent\":{}}").parent)
        assertNull(comment("{$base}").parent)
    }

    @Test
    fun aCommentMissingEveryOptionalFieldGetsDefaults() {
        val decoded = comment("""{"uuid":"c1","author":{"username":"a"},"created_at":"2026-09-29T07:00:00+02:00"}""")
        assertEquals("", decoded.content)
        assertEquals("", decoded.contentPlain)
        assertEquals(emptyList(), decoded.images)
        assertEquals(emptyList(), decoded.replies)
        assertEquals(0, decoded.numLikes)
        assertFalse(decoded.isLiked)
        assertNull(decoded.postSlug)
        assertNull(decoded.status)
        assertNull(decoded.updatedAt)
        assertTrue(decoded.likesEnabled)
        assertFalse(decoded.explicitLanguage)
    }
}
