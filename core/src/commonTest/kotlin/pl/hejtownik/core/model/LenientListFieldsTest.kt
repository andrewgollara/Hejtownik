package pl.hejtownik.core.model

import kotlinx.serialization.SerializationException
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LenientListFieldsTest {

    private val json = HejtoJson.default

    private val author = """{"username":"alice"}"""
    private val createdAt = """"created_at":"2026-10-01T14:22:14+02:00""""
    private val image = """{"urls":{"250x250":"https://cdn.example/a.png"},"type":"image","uuid":"i1","position":1}"""

    private fun post(extra: String = ""): Post = json.decodeFromString(
        Post.serializer(),
        """{"slug":"s","uuid":"u","author":$author,$createdAt${if (extra.isEmpty()) "" else ",$extra"}}""",
    )

    private fun comment(extra: String = ""): Comment = json.decodeFromString(
        Comment.serializer(),
        """{"uuid":"c1","author":$author,$createdAt${if (extra.isEmpty()) "" else ",$extra"}}""",
    )

    @Test
    fun postContentLinksAsEmptyObjectIsAnEmptyList() {
        assertEquals(emptyList(), post(""""content_links":{}""").contentLinks)
    }

    @Test
    fun postImagesAsEmptyObjectIsAnEmptyList() {
        assertEquals(emptyList(), post(""""images":{}""").images)
    }

    @Test
    fun postTagsAsEmptyObjectIsAnEmptyList() {
        assertEquals(emptyList(), post(""""tags":{}""").tags)
    }

    @Test
    fun contentLinkImagesAsEmptyObjectIsAnEmptyList() {
        val links = post(""""content_links":[{"url":"https://example.com","images":{},"favicon":[]}]""").contentLinks
        assertEquals(1, links.size)
        assertEquals("https://example.com", links.single().url)
        assertEquals(emptyList(), links.single().images)
    }

    @Test
    fun everyListFieldOfAPostAsEmptyObjectAtOnce() {
        val decoded = post(""""images":{},"content_links":{},"tags":{},"title":"still here"""")
        assertEquals("still here", decoded.title)
        assertEquals(emptyList(), decoded.images)
        assertEquals(emptyList(), decoded.contentLinks)
        assertEquals(emptyList(), decoded.tags)
    }

    @Test
    fun aRealPostWhoseContentLinksCameAsAnObjectKeyedByTheGapIndexKeepsItsLink() {

        val decoded = json.decodeFromString(Post.serializer(), readFixture("post_content_links_php_gap.json"))
        val link = decoded.contentLinks.single()
        assertEquals("https://www.inhort.pl/files/program_wieloletni/PW_2015_2020_IO_IHAR/publikacje/DEANS%27_CODLIN.pdf", link.url)
        assertEquals("rich", link.type)
        assertEquals(emptyList(), link.images)
        assertEquals(null, link.favicon)

        assertEquals(1, decoded.images.size)
        assertEquals(6, decoded.tags.size)
        assertEquals("stare-odmiany", decoded.community?.slug)
    }

    @Test
    fun postListFieldsAsNullOrMissingAreEmptyLists() {
        for (decoded in listOf(post(), post(""""images":null,"content_links":null,"tags":null"""))) {
            assertEquals(emptyList(), decoded.images)
            assertEquals(emptyList(), decoded.contentLinks)
            assertEquals(emptyList(), decoded.tags)
        }
    }

    @Test
    fun realArraysOfAPostDecodeUnchanged() {
        val decoded = post(
            """
            "images":[$image,$image],
            "content_links":[{"url":"https://example.com","site":"Example","images":[{"url":"https://example.com/og.png","width":1200,"height":630}]}],
            "tags":[{"name":"a","num_follows":3,"num_posts":4},{"name":"b"}]
            """.trimIndent(),
        )
        assertEquals(2, decoded.images.size)
        assertEquals("i1", decoded.images.first().uuid)
        assertEquals("https://example.com", decoded.contentLinks.single().url)
        assertEquals(1200, decoded.contentLinks.single().images.single().width)
        assertEquals(listOf("a", "b"), decoded.tags.map { it.name })
        assertEquals(3, decoded.tags.first().numFollows)
    }

    @Test
    fun aBrokenElementOfAPresentationalListIsDroppedAndTheRestKept() {
        val decoded = post(
            """
            "images":[$image,[],"x"],
            "content_links":[{"no_url":true},{"url":"https://example.com"},[]],
            "tags":[{"num_posts":1},{"name":"b"},null]
            """.trimIndent(),
        )
        assertEquals(1, decoded.images.size)
        assertEquals(listOf("https://example.com"), decoded.contentLinks.map { it.url })
        assertEquals(listOf("b"), decoded.tags.map { it.name })
    }

    @Test
    fun commentImagesAsEmptyObjectIsAnEmptyList() {
        assertEquals(emptyList(), comment(""""images":{}""").images)
    }

    @Test
    fun commentRepliesAsEmptyObjectIsAnEmptyList() {
        assertEquals(emptyList(), comment(""""replies":{}""").replies)
    }

    @Test
    fun commentListFieldsAsNullOrMissingAreEmptyLists() {
        for (decoded in listOf(comment(), comment(""""images":null,"replies":null"""))) {
            assertEquals(emptyList(), decoded.images)
            assertEquals(emptyList(), decoded.replies)
        }
    }

    @Test
    fun repliesAreLenientAtEveryNestingLevel() {
        val reply = """{"uuid":"r1","author":$author,$createdAt,"images":{},"replies":{}}"""
        val decoded = comment(""""replies":[$reply]""")
        assertEquals("r1", decoded.replies.single().uuid)
        assertEquals(emptyList(), decoded.replies.single().images)
        assertEquals(emptyList(), decoded.replies.single().replies)
    }

    @Test
    fun aBrokenReplyIsDroppedAndItsSiblingsKept() {
        val good = """{"uuid":"r2","author":$author,$createdAt}"""
        val noAuthor = """{"uuid":"r1",$createdAt}"""
        val decoded = comment(""""replies":[$noAuthor,$good]""")
        assertEquals(listOf("r2"), decoded.replies.map { it.uuid })
    }

    @Test
    fun pageItemsAsEmptyObjectIsAnEmptyPage() {
        val page = json.decodeFromString(
            Page.serializer(Tag.serializer()),
            """{"page":3,"limit":10,"pages":3,"total":25,"_embedded":{"items":{}}}""",
        )
        assertTrue(page.items.isEmpty())
    }

    @Test
    fun pageWithoutItemsIsAnEmptyPage() {
        val page = json.decodeFromString(
            Page.serializer(Tag.serializer()),
            """{"page":3,"limit":10,"pages":3,"total":25,"_embedded":{}}""",
        )
        assertTrue(page.items.isEmpty())
    }

    @Test
    fun aBrokenItemFailsThePageBecauseItemsAreNotPresentational() {

        val error = assertFailsWith<SerializationException> {
            json.decodeFromString(
                Page.serializer(Tag.serializer()),
                """{"page":1,"limit":10,"pages":1,"total":2,"_embedded":{"items":[{"name":"ok"},{"num_posts":1}]}}""",
            )
        }
        assertTrue(error.message.orEmpty().contains("element 1"), error.message)
    }
}
