package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PhpListQuirksRegressionTest {

    private val json = HejtoJson.default

    private val realPosts: List<JsonObject> = listOf(
        "post_link.json",
        "post_discussion.json",
        "post_article.json",
        "post_offer.json",
    ).map { json.parseToJsonElement(readFixture(it)).jsonObject }

    private fun feedBody(items: List<JsonObject>): String = JsonObject(
        mapOf(
            "page" to JsonPrimitive(1),
            "limit" to JsonPrimitive(items.size),
            "pages" to JsonPrimitive(1000),
            "total" to JsonPrimitive(1000),
            "_embedded" to JsonObject(mapOf("items" to JsonArray(items))),
        ),
    ).toString()

    private fun feedItems(count: Int): List<JsonObject> = List(count) { index ->
        val source = realPosts[index % realPosts.size]
        JsonObject(source + mapOf("slug" to JsonPrimitive("post-$index"), "uuid" to JsonPrimitive("uuid-$index")))
    }

    private fun JsonObject.with(vararg changes: Pair<String, JsonElement>): JsonObject = JsonObject(this + changes.toMap())

    private val emptyObject: JsonElement = JsonObject(emptyMap())

    private suspend fun feed(items: List<JsonObject>): ApiResult<Page<Post>> {
        val h = apiOver { respond(feedBody(items), HttpStatusCode.OK, jsonHeaders) }
        return HejtoPostRepository(h.api).feed(FeedQuery())
    }

    @Test
    fun aFeedPageWithContentLinksAsAnEmptyObjectOnItem12DecodesFully() = runTest {
        val clean = feedItems(15)
        assertTrue(clean[12].getValue("content_links").jsonArray.isNotEmpty(), "item 12 is a link post: the quirk replaces real links")
        val odd = clean.mapIndexed { index, item -> if (index == 12) item.with("content_links" to emptyObject) else item }

        val cleanPage = assertIs<ApiResult.Ok<Page<Post>>>(feed(clean)).value
        val oddPage = assertIs<ApiResult.Ok<Page<Post>>>(feed(odd)).value

        assertEquals(15, oddPage.items.size)
        assertEquals(emptyList(), oddPage.items[12].contentLinks)

        assertEquals(cleanPage.items.filterIndexed { i, _ -> i != 12 }, oddPage.items.filterIndexed { i, _ -> i != 12 })
        assertEquals(cleanPage.items[12].copy(contentLinks = emptyList()), oddPage.items[12])
        assertTrue(cleanPage.items[12].contentLinks.isNotEmpty())
    }

    @Test
    fun aFeedPageWithARealPhpGapObjectAsContentLinksOnItem12KeepsTheLink() = runTest {

        val real = json.parseToJsonElement(readFixture("post_content_links_php_gap.json")).jsonObject
        assertTrue(real.getValue("content_links") is JsonObject, "the fixture really has the object shape")
        val items = feedItems(15).mapIndexed { index, item -> if (index == 12) real.with("slug" to JsonPrimitive("post-12"), "uuid" to JsonPrimitive("uuid-12")) else item }

        val page = assertIs<ApiResult.Ok<Page<Post>>>(feed(items)).value

        assertEquals(15, page.items.size)
        val link = page.items[12].contentLinks.single()
        assertTrue(link.url.startsWith("https://www.inhort.pl/"), link.url)
        assertEquals("rich", link.type)
        assertEquals(null, link.favicon, "its favicon is the other PHP quirk, an empty array")
        assertEquals((0..14).map { "post-$it" }, page.items.map { it.slug })
    }

    @Test
    fun aFeedPageWithEveryListFieldAsAnEmptyObjectDecodesFully() = runTest {
        val clean = feedItems(15)
        val odd = clean.mapIndexed { index, item ->
            if (index == 5) item.with("content_links" to emptyObject, "images" to emptyObject, "tags" to emptyObject, "comments" to emptyObject) else item
        }

        val page = assertIs<ApiResult.Ok<Page<Post>>>(feed(odd)).value

        assertEquals(15, page.items.size)
        val post = page.items[5]
        assertEquals("post-5", post.slug)
        assertEquals(emptyList(), post.contentLinks)
        assertEquals(emptyList(), post.images)
        assertEquals(emptyList(), post.tags)
        assertTrue(post.author.username.isNotBlank(), "the rest of the post is still there")
        assertTrue(page.items.filterIndexed { i, _ -> i != 5 }.all { it.slug.isNotBlank() })
    }

    @Test
    fun aCommentsPageWithRepliesAndImagesAsEmptyObjectsDecodesFully() = runTest {
        val thread = json.parseToJsonElement(readFixture("comment_with_reply.json")).jsonObject
        val comments = listOf(
            thread,
            thread.with("uuid" to JsonPrimitive("odd-1"), "replies" to emptyObject, "images" to emptyObject, "content_links" to emptyObject),
            thread.with("uuid" to JsonPrimitive("odd-2")),
        )
        val body = JsonObject(
            mapOf(
                "page" to JsonPrimitive(1),
                "limit" to JsonPrimitive(3),
                "pages" to JsonPrimitive(1),
                "total" to JsonPrimitive(3),
                "_embedded" to JsonObject(mapOf("items" to JsonArray(comments))),
            ),
        ).toString()
        val h = apiOver { respond(body, HttpStatusCode.OK, jsonHeaders) }

        val page = assertIs<ApiResult.Ok<Page<Comment>>>(HejtoPostRepository(h.api).comments("some-slug")).value

        assertEquals(listOf(thread.getValue("uuid").jsonPrimitive.content, "odd-1", "odd-2"), page.items.map { it.uuid })
        assertTrue(page.items[0].replies.isNotEmpty(), "the real thread keeps its replies")
        assertEquals(emptyList(), page.items[1].replies)
        assertEquals(emptyList(), page.items[1].images)
        assertEquals(page.items[0].replies.size, page.items[2].replies.size)
    }
}
