package pl.hejtownik.core.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecordedFixturesTest {

    private val json = HejtoJson.default

    @Test
    fun postsPageDecodesThroughTheEnvelope() {
        val page = json.decodeFromString(Page.serializer(JsonObject.serializer()), readFixture("posts_page1_limit3.json"))
        assertEquals(1, page.page)
        assertEquals(3, page.limit)
        assertEquals(3, page.items.size)
        assertTrue(page.pages >= 1 && page.total >= 3, "pages=${page.pages} total=${page.total}")
        for (item in page.items) {
            assertTrue(item["slug"]?.jsonPrimitive?.content.orEmpty().isNotBlank(), "slug")
            assertTrue(item["type"]?.jsonPrimitive?.content in setOf("article", "link", "discussion", "offer"), "type")
            assertTrue(item["author"]?.jsonObject?.get("username")?.jsonPrimitive?.content.orEmpty().isNotBlank(), "author.username")
            assertTrue(item["created_at"]?.jsonPrimitive?.content.orEmpty().contains("T"), "created_at is ISO-8601")
        }
    }

    @Test
    fun commentsPageDecodesThroughTheEnvelope() {
        val page = json.decodeFromString(Page.serializer(JsonObject.serializer()), readFixture("comments_page1_limit3.json"))
        assertEquals(1, page.page)
        assertEquals(3, page.limit)
        assertTrue(page.items.size in 1..3, "items=${page.items.size}")
        for (item in page.items) {
            assertTrue(item["uuid"]?.jsonPrimitive?.content.orEmpty().isNotBlank(), "uuid")
            assertTrue(item["post_slug"]?.jsonPrimitive?.content.orEmpty().isNotBlank(), "post_slug")
            assertTrue(item["content"] is JsonPrimitive, "content")
        }
    }

    @Test
    fun postDetailFixturesExistForEveryPostTypeTheContentModelsNeed() {
        for (type in listOf("discussion", "article", "link")) {
            val post = json.parseToJsonElement(readFixture("post_$type.json")).jsonObject
            assertEquals(type, post["type"]?.jsonPrimitive?.content, "post_$type.json type")
            assertTrue(post["slug"]?.jsonPrimitive?.content.orEmpty().isNotBlank(), "$type slug")
            assertTrue(post["author"]?.jsonObject?.get("username")?.jsonPrimitive?.content.orEmpty().isNotBlank(), "$type author.username")
            assertTrue(post["created_at"]?.jsonPrimitive?.content.orEmpty().contains("T"), "$type created_at is ISO-8601")
        }
    }

    @Test
    fun error400IsRfc7807() {
        val body = assertNotNull(ErrorBodyParser.parse(readFixture("error_400_rfc7807.json")))
        assertEquals(400, body.status)
        val detail = assertNotNull(body.detail)
        assertEquals(ApiError.Validation(detail), apiErrorFor(400, body, null))
    }

    @Test
    fun error404IsMessageShaped() {
        val body = assertNotNull(ErrorBodyParser.parse(readFixture("error_404_message.json")))
        assertNull(body.status)
        assertTrue(body.detail.orEmpty().isNotBlank())
        assertEquals(ApiError.NotFound, apiErrorFor(404, body, null))
    }

    @Test
    fun error401IsEmpty() {
        assertNull(ErrorBodyParser.parse(readFixture("error_401_empty.json")))
        assertEquals(ApiError.Unauthorized, apiErrorFor(401, null, null))
    }

    @Test
    fun manifestListsEveryFixtureWithItsStatus() {
        val manifest = json.parseToJsonElement(readFixture("manifest.json")).jsonObject
        val fixtures = manifest["fixtures"]!!.jsonArray.map { it.jsonObject }
        val byName = fixtures.associate { it["name"]!!.jsonPrimitive.content to it["status"]!!.jsonPrimitive.content.toInt() }
        assertEquals(200, byName["posts_page1_limit3.json"])
        assertEquals(200, byName["comments_page1_limit3.json"])
        assertEquals(200, byName["post_discussion.json"])
        assertEquals(200, byName["post_article.json"])
        assertEquals(200, byName["post_link.json"])
        assertEquals(400, byName["error_400_rfc7807.json"])
        assertEquals(404, byName["error_404_message.json"])
        assertEquals(401, byName["error_401_empty.json"])
    }

    @Test
    fun manifestRecordsOnlyUnauthenticatedGetsToTheApiHost() {
        val manifest = json.parseToJsonElement(readFixture("manifest.json")).jsonObject
        val fixtures = manifest["fixtures"]!!.jsonArray.map { it.jsonObject }
        assertTrue(fixtures.isNotEmpty())
        for (fixture in fixtures) {
            val url = fixture["url"]!!.jsonPrimitive.content
            assertTrue(url.startsWith("https://api.hejto.pl/"), url)
        }
    }

    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val jwt = Regex("""eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.""")
    private val bearer = Regex("""Bearer\s+[A-Za-z0-9._~+/=-]{16,}""")

    @Test
    fun noFixtureCarriesAnEmailAddressOrAnythingCredentialShaped() {
        val manifest = json.parseToJsonElement(readFixture("manifest.json")).jsonObject
        val names = manifest["fixtures"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        for (name in names) {
            val text = readFixture(name)
            val leftoverEmails = email.findAll(text).map { it.value }.filter { it != "scrubbed@example.invalid" }.toList()
            assertTrue(leftoverEmails.isEmpty(), "$name: unscrubbed e-mail-looking strings")
            assertNull(jwt.find(text), "$name: JWT-shaped string")
            assertNull(bearer.find(text), "$name: bearer-shaped string")
            assertTrue("authjs.session-token" !in text, "$name: session cookie name")
        }
    }

    @Test
    fun theFixturesCutOutOfALiveRunCarryNoEmailAddressOrAnythingCredentialShapedEither() {

        for (name in listOf("post_offer.json", "post_link_empty_favicon.json", "comment_with_reply.json", "user_profile.json", "tags_page.json", "tag_detail.json", "user_profile_sponsor_achievements.json", "account_own_richness.json")) {
            val text = readFixture(name)
            assertTrue(email.findAll(text).none { it.value != "scrubbed@example.invalid" }, "$name: e-mail-looking string")
            assertNull(jwt.find(text), "$name: JWT-shaped string")
            assertNull(bearer.find(text), "$name: bearer-shaped string")
            assertTrue("authjs.session-token" !in text, "$name: session cookie name")
        }
    }

    @Test
    fun theCredentialScannersAreNotVacuous() {
        assertNotNull(email.find("""{"content":"write to someone@example.com today"}"""))
        assertNotNull(jwt.find("eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ4In0.sig"))
        assertNotNull(bearer.find("Authorization: Bearer abcdefghijklmnop1234"))
    }
}
