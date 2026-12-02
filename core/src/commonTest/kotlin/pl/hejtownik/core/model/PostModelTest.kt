package pl.hejtownik.core.model

import kotlinx.serialization.SerializationException
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class PostModelTest {

    private val json = HejtoJson.default

    private fun post(text: String): Post = json.decodeFromString(Post.serializer(), text)

    @Test
    fun recordedFeedPageDecodesIntoPosts() {
        val page = json.decodeFromString(Page.serializer(Post.serializer()), readFixture("posts_page1_limit3.json"))
        assertEquals(1, page.page)
        assertEquals(3, page.items.size)
        for (post in page.items) {
            assertTrue(post.slug.isNotBlank(), "slug")
            assertTrue(post.uuid.isNotBlank(), "uuid")
            assertTrue(post.author.username.isNotBlank(), "author.username")
            assertTrue(post.type != PostType.Unknown, "type ${post.type}")
            assertTrue(post.createdAt > Instant.parse("2020-01-01T00:00:00Z"), "created_at parsed to a real instant")
            assertTrue(post.content.isNotBlank() || post.title.isNotBlank(), "some text")
        }

        assertTrue(page.items.any { it.author.avatar != null }, "at least one author avatar is decoded")
        assertTrue(page.items.any { it.community != null }, "at least one community is decoded")
        assertTrue(page.items.filter { it.author.avatar != null }.all { it.author.avatar?.smallest().orEmpty().startsWith("https://") })
    }

    @Test
    fun recordedSinglePostsDecodeWithTheirType() {
        val discussion = post(readFixture("post_discussion.json"))
        val article = post(readFixture("post_article.json"))
        val link = post(readFixture("post_link.json"))

        assertEquals(PostType.Discussion, discussion.type)
        assertEquals(PostType.Article, article.type)
        assertEquals(PostType.Link, link.type)
        for (post in listOf(discussion, article, link)) {
            assertTrue(post.slug.isNotBlank() && post.uuid.isNotBlank(), "${post.type} ids")
            assertTrue(post.author.username.isNotBlank(), "${post.type} author")
            assertTrue(post.contentPlain.isNotBlank(), "${post.type} content_plain")
        }
        val url = assertNotNull(link.link, "a link post carries its link")
        assertTrue(url.startsWith("http"), url)
        assertNull(discussion.link)
        assertNull(article.link)

        assertNotNull(discussion.author.avatar, "the discussion author has an avatar")
        assertNotNull(discussion.community, "the discussion has a community")

        val preview = link.contentLinks.single()
        assertNotNull(preview.favicon, "the link preview has a favicon")
        assertTrue(preview.favicon?.url.orEmpty().startsWith("http"), "the favicon url is read")
        assertTrue(preview.images.isNotEmpty(), "the link preview has a picture")
    }

    @Test
    fun recordedPostsExposeAvatarsAndImagesAsImageRefs() {
        val withImages = listOf("post_discussion.json", "post_article.json", "post_link.json")
            .map { post(readFixture(it)) }
            .filter { it.images.isNotEmpty() }
        assertTrue(withImages.isNotEmpty(), "the recorded posts carry images")
        for (post in withImages) {
            for (image in post.images) {
                assertTrue(image.urls.isNotEmpty(), "image urls")
                assertNotNull(image.smallest())
                assertNotNull(image.largest())
            }
        }
    }

    @Test
    fun aRealOfferPostDecodesWithItsPricesAndStoreLink() {
        val offer = post(readFixture("post_offer.json"))

        assertEquals(PostType.Offer, offer.type)
        assertEquals("180", offer.regularPrice)
        assertEquals("161", offer.salePrice)
        assertTrue(offer.couponCode.orEmpty().isNotBlank(), "coupon_code")
        assertTrue(offer.link.orEmpty().startsWith("https://"), "the store link")
        assertEquals("okazje", offer.community?.slug)
        assertTrue(offer.title.isNotBlank() && offer.contentPlain.isNotBlank())
    }

    @Test
    fun otherPostTypesHaveNoPrices() {
        val discussion = post(readFixture("post_discussion.json"))
        assertNull(discussion.regularPrice)
        assertNull(discussion.salePrice)
        assertNull(discussion.couponCode)
    }

    @Test
    fun pricesAreKeptAsTheTextTheApiSendsWhetherItIsAStringOrANumber() {
        val base = "\"slug\":\"s\",\"uuid\":\"u\",\"author\":{\"username\":\"a\"},\"created_at\":\"2026-10-01T14:22:14+02:00\""
        val strings = post("{$base,\"regular_price\":\"180\",\"sale_price\":\"161.50\"}")
        assertEquals("180", strings.regularPrice)
        assertEquals("161.50", strings.salePrice)

        val numbers = post("{$base,\"regular_price\":180,\"sale_price\":161.5}")
        assertEquals("180", numbers.regularPrice)
        assertEquals("161.5", numbers.salePrice)

        val odd = post("{$base,\"regular_price\":null,\"sale_price\":{\"amount\":1}}")
        assertNull(odd.regularPrice)
        assertNull(odd.salePrice)
    }

    @Test
    fun aLinkWhoseFaviconIsAnEmptyArrayStillDecodes() {

        val link = post(readFixture("post_link_empty_favicon.json"))

        assertEquals(PostType.Link, link.type)
        val preview = link.contentLinks.single()
        assertNull(preview.favicon)
        assertTrue(preview.url.startsWith("http"))
        assertTrue(preview.images.isNotEmpty() && preview.images.first().url.startsWith("http"))
        assertTrue(preview.title.orEmpty().isNotBlank())
    }

    @Test
    fun anEmptyArrayWhereAnObjectIsExpectedMeansAbsent() {
        val decoded = post(
            """
            {"slug":"s","uuid":"u","created_at":"2026-10-01T14:22:14+02:00",
             "community":[],
             "author":{"username":"a","avatar":[]},
             "images":[{"urls":[],"uuid":"i1"}],
             "content_links":[{"url":"https://x.example/a","favicon":[],"images":[]}]}
            """.trimIndent(),
        )
        assertNull(decoded.community)
        assertNull(decoded.author.avatar)
        assertEquals(emptyMap(), decoded.images.single().urls)
        assertEquals("i1", decoded.images.single().uuid)
        assertNull(decoded.contentLinks.single().favicon)
    }

    @Test
    fun anOptionalBlockThatDoesNotDecodeIsDroppedNotFatal() {
        val decoded = post(
            """
            {"slug":"s","uuid":"u","created_at":"2026-10-01T14:22:14+02:00",
             "community":{"name":5},
             "author":{"username":"a","avatar":{"urls":"not a map"}},
             "content_links":[{"url":"https://x.example/a","title":"kept","favicon":{"url":123}}]}
            """.trimIndent(),
        )
        assertNull(decoded.community)
        assertNull(decoded.author.avatar)
        assertEquals("a", decoded.author.username)
        assertEquals("kept", decoded.contentLinks.single().title)
        assertNull(decoded.contentLinks.single().favicon)
    }

    @Test
    fun everyFieldMapsFromItsSnakeCaseName() {
        val decoded = post(
            """
            {
              "slug":"s","uuid":"u","title":"T","content":"[\\#tag](https://www.hejto.pl/tag/tag)","content_plain":"#tag","excerpt":"E",
              "type":"offer",
              "images":[{"urls":{"250x250":"https://cdn.example/a.png"},"type":"image","uuid":"i1","position":1}],
              "content_links":[{"url":"https://x.example/a","site":"x.example","type":"rich","title":"LT","description":"LD",
                "images":[{"url":"https://x.example/i.png","safe":"https%3A%2F%2Fx.example%2Fi.png","width":10,"height":20}],
                "favicon":{"url":"https://x.example/f.png","safe":"x"},"audios":[],"videos":[]}],
              "link":"https://x.example/a",
              "community":{"name":"Polska","slug":"polska","primary_color":"#c72222"},
              "author":{"username":"alice","avatar":{"urls":{"100x100":"https://cdn.example/av.png"},"type":"image","uuid":"av"},
                "current_rank":"Sum","current_color":"#ff9034","verified":true,"sponsor":true,"ex_sponsor":true,
                "status":"active","created_at":"2023-01-17T11:55:27+01:00","roles":["ROLE_USER"]},
              "tags":[{"name":"a","num_follows":1,"num_posts":2,"_links":{"self":{"href":"/tags/a"}}}],
              "nsfw":true,"controversial":true,"explicit_language":true,"war_content":true,"masked":true,"hot":true,
              "num_likes":4,"num_comments":5,"num_favorites":6,"num_follows":7,
              "is_liked":true,"is_commented":true,"is_favorited":true,"is_followed":true,
              "comments_enabled":false,"likes_enabled":false,"favorites_enabled":false,
              "created_at":"2026-10-01T14:22:14+02:00","updated_at":"2026-10-01T14:30:00+02:00"
            }
            """.trimIndent(),
        )

        assertEquals("s", decoded.slug)
        assertEquals("u", decoded.uuid)
        assertEquals("T", decoded.title)
        assertEquals("[\\#tag](https://www.hejto.pl/tag/tag)", decoded.content)
        assertEquals("#tag", decoded.contentPlain)
        assertEquals("E", decoded.excerpt)
        assertEquals(PostType.Offer, decoded.type)
        assertEquals(ImageRef(urls = mapOf("250x250" to "https://cdn.example/a.png"), uuid = "i1", type = "image", position = 1), decoded.images.single())
        val contentLink = decoded.contentLinks.single()
        assertEquals("https://x.example/a", contentLink.url)
        assertEquals("x.example", contentLink.site)
        assertEquals("rich", contentLink.type)
        assertEquals("LT", contentLink.title)
        assertEquals("LD", contentLink.description)
        assertEquals(LinkImage("https://x.example/i.png", 10, 20), contentLink.images.single())
        assertEquals("https://x.example/f.png", contentLink.favicon?.url)
        assertEquals("https://x.example/a", decoded.link)
        assertEquals(CommunityRef(name = "Polska", slug = "polska", primaryColor = "#c72222"), decoded.community)
        assertEquals("alice", decoded.author.username)
        assertEquals("https://cdn.example/av.png", decoded.author.avatar?.smallest())
        assertEquals("Sum", decoded.author.rank)
        assertEquals("#ff9034", decoded.author.rankColor)
        assertTrue(decoded.author.verified && decoded.author.sponsor && decoded.author.exSponsor)
        assertEquals("active", decoded.author.status)
        assertEquals(Instant.parse("2023-01-17T10:55:27Z"), decoded.author.createdAt)
        assertEquals(TagRef(name = "a", numFollows = 1, numPosts = 2), decoded.tags.single())
        assertTrue(decoded.nsfw && decoded.controversial && decoded.explicitLanguage && decoded.warContent && decoded.masked && decoded.hot)
        assertEquals(listOf(4, 5, 6, 7), listOf(decoded.numLikes, decoded.numComments, decoded.numFavorites, decoded.numFollows))
        assertTrue(decoded.isLiked && decoded.isCommented && decoded.isFavorited && decoded.isFollowed)
        assertFalse(decoded.commentsEnabled || decoded.likesEnabled || decoded.favoritesEnabled)
        assertEquals(Instant.parse("2026-10-01T12:22:14Z"), decoded.createdAt)
        assertEquals(Instant.parse("2026-10-01T12:30:00Z"), decoded.updatedAt)
    }

    @Test
    fun anUnknownTypeNeverFailsDecoding() {
        val decoded = post("""{"slug":"s","uuid":"u","type":"podcast","author":{"username":"a"},"created_at":"2026-10-01T14:22:14+02:00"}""")
        assertEquals(PostType.Unknown, decoded.type)
    }

    @Test
    fun aMissingOrNullTypeIsUnknown() {
        val missing = post("""{"slug":"s","uuid":"u","author":{"username":"a"},"created_at":"2026-10-01T14:22:14+02:00"}""")
        val nulled = post("""{"slug":"s","uuid":"u","type":null,"author":{"username":"a"},"created_at":"2026-10-01T14:22:14+02:00"}""")
        assertEquals(PostType.Unknown, missing.type)
        assertEquals(PostType.Unknown, nulled.type)
    }

    @Test
    fun aPostMissingEveryOptionalFieldGetsSaneDefaults() {
        val decoded = post("""{"slug":"s","uuid":"u","author":{"username":"a"},"created_at":"2026-10-01T14:22:14+02:00"}""")

        assertEquals("", decoded.title)
        assertEquals("", decoded.content)
        assertEquals("", decoded.contentPlain)
        assertEquals("", decoded.excerpt)
        assertEquals(emptyList(), decoded.images)
        assertEquals(emptyList(), decoded.contentLinks)
        assertEquals(emptyList(), decoded.tags)
        assertNull(decoded.link)
        assertNull(decoded.community)
        assertNull(decoded.updatedAt)
        assertNull(decoded.author.avatar)
        assertNull(decoded.author.rank)
        assertNull(decoded.author.createdAt)
        assertFalse(decoded.nsfw || decoded.controversial || decoded.explicitLanguage || decoded.warContent || decoded.masked || decoded.hot)
        assertEquals(listOf(0, 0, 0, 0), listOf(decoded.numLikes, decoded.numComments, decoded.numFavorites, decoded.numFollows))
        assertFalse(decoded.isLiked || decoded.isCommented || decoded.isFavorited || decoded.isFollowed)
        assertTrue(decoded.commentsEnabled && decoded.likesEnabled && decoded.favoritesEnabled, "interactions are on unless the API says off")
    }

    @Test
    fun explicitNullsFallBackToTheDefaults() {
        val decoded = post(
            """
            {"slug":"s","uuid":"u","title":null,"content":null,"images":null,"tags":null,"num_likes":null,"is_liked":null,
             "likes_enabled":null,"community":null,"link":null,"author":{"username":"a","avatar":null,"current_rank":null},
             "created_at":"2026-10-01T14:22:14+02:00","updated_at":null}
            """.trimIndent(),
        )
        assertEquals("", decoded.title)
        assertEquals("", decoded.content)
        assertEquals(emptyList(), decoded.images)
        assertEquals(emptyList(), decoded.tags)
        assertEquals(0, decoded.numLikes)
        assertFalse(decoded.isLiked)
        assertTrue(decoded.likesEnabled)
        assertNull(decoded.community)
        assertNull(decoded.link)
        assertNull(decoded.author.avatar)
        assertNull(decoded.updatedAt)
    }

    @Test
    fun unknownFieldsAreIgnoredAtEveryLevel() {
        val decoded = post(
            """
            {"slug":"s","uuid":"u","new_root_field":{"a":[1,2,3]},"discr":"discussion","_links":{"self":{"href":"/posts/s"}},
             "author":{"username":"a","brand_new":true,"_links":{"self":{"href":"/users/a"}}},
             "tags":[{"name":"t","fresh":1}],"images":[{"urls":{"250x250":"https://cdn.example/a.png"},"extra":"x"}],
             "community":{"name":"C","slug":"c","primary_color":"#000000","icon":"x"},
             "created_at":"2026-10-01T14:22:14+02:00"}
            """.trimIndent(),
        )
        assertEquals("s", decoded.slug)
        assertEquals("a", decoded.author.username)
        assertEquals("t", decoded.tags.single().name)
        assertEquals("c", decoded.community?.slug)
        assertEquals(1, decoded.images.size)
    }

    @Test
    fun aPostWithoutItsIdentityOrTimestampIsRejected() {
        assertFailsWith<SerializationException> { post("""{"uuid":"u","author":{"username":"a"},"created_at":"2026-10-01T14:22:14+02:00"}""") }
        assertFailsWith<SerializationException> { post("""{"slug":"s","uuid":"u","created_at":"2026-10-01T14:22:14+02:00"}""") }
        assertFailsWith<SerializationException> { post("""{"slug":"s","uuid":"u","author":{"username":"a"}}""") }
        assertFailsWith<SerializationException> { post("""{"slug":"s","uuid":"u","author":{"username":"a"},"created_at":"yesterday"}""") }
    }

    @Test
    fun aMalformedOptionalTimestampIsDroppedNotFatal() {
        val decoded = post(
            """{"slug":"s","uuid":"u","author":{"username":"a","created_at":"0000-00-00"},"created_at":"2026-10-01T14:22:14+02:00","updated_at":"garbage"}""",
        )
        assertNull(decoded.updatedAt)
        assertNull(decoded.author.createdAt)
    }

    @Test
    fun postTypeDecodesTheFourKnownWireValuesAndNothingElse() {
        val decode = { wire: String -> json.decodeFromString(PostType.serializer(), "\"$wire\"") }
        assertEquals(PostType.Discussion, decode("discussion"))
        assertEquals(PostType.Article, decode("article"))
        assertEquals(PostType.Link, decode("link"))
        assertEquals(PostType.Offer, decode("offer"))
        assertEquals(PostType.Unknown, decode("poll"))
        assertEquals(PostType.Unknown, decode(""))
        assertEquals(PostType.Article, decode("Article"), "wire values are matched case-insensitively")
    }

    @Test
    fun postTypeEncodesItsWireValue() {
        assertEquals("\"link\"", json.encodeToString(PostType.serializer(), PostType.Link))
        assertEquals("discussion", PostType.Discussion.wire)
    }
}
