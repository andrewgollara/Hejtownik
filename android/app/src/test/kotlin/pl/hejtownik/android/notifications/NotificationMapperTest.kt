package pl.hejtownik.android.notifications

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class NotificationMapperTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")

    private fun item(n: pl.hejtownik.core.model.Notification) = n.toItem(NotificationNow, warsaw, TestNotificationStrings)

    @Test
    fun theTypeDecidesTheKindByKeyword() {
        val expected = mapOf(
            "post_comment" to NotificationKind.Comment,
            "comment_reply" to NotificationKind.Comment,
            "POST_COMMENT_ADDED" to NotificationKind.Comment,
            "comment_like" to NotificationKind.Like,
            "post_like" to NotificationKind.Like,
            "user_follow" to NotificationKind.Follow,
            "new_follower" to NotificationKind.Follow,
            "post_mention" to NotificationKind.Mention,
            "comment_mention" to NotificationKind.Mention,
            "something_new" to NotificationKind.Other,
            "" to NotificationKind.Other,
        )
        for ((type, kind) in expected) assertEquals(kind, item(testNotification(type = type)).kind, "type [$type]")
    }

    @Test
    fun aTypeThatMerelyMentionsFollowingIsStillACommentOrALike() {

        val expected = mapOf(
            "followed_post_comment" to NotificationKind.Comment,
            "followed_post_comment_reply" to NotificationKind.Comment,
            "FOLLOWED_POST_COMMENT" to NotificationKind.Comment,
            "followed_post_like" to NotificationKind.Like,
            "followed_comment_like" to NotificationKind.Like,
            "followed_thread_reaction" to NotificationKind.Like,
            "followed_post_mention" to NotificationKind.Mention,
        )
        for ((type, kind) in expected) assertEquals(kind, item(testNotification(type = type)).kind, "type [$type]")
    }

    @Test
    fun aPlainFollowIsStillANewFollower() {
        for (type in listOf("follow", "followed_you", "user_followed", "user_follow", "new_follower", "FOLLOW")) {
            assertEquals(NotificationKind.Follow, item(testNotification(type = type)).kind, "type [$type]")
        }
    }

    @Test
    fun aTypeThatSaysNothingFallsBackToTheOtherFieldsThatMight() {
        assertEquals(NotificationKind.Comment, item(testNotification(type = "x", resourceName = "comment")).kind)
        assertEquals(NotificationKind.Like, item(testNotification(type = "x", resourceAction = "like")).kind)
        assertEquals(NotificationKind.Follow, item(testNotification(type = "x", groupType = "follows")).kind)
    }

    @Test
    fun theTitleNamesTheSenderWhenThereIsOne() {
        assertEquals("Comment:kasia", item(testNotification(type = "post_comment", sender = "kasia")).title)
        assertEquals("Follow:", item(testNotification(type = "user_follow", sender = null)).title)
    }

    @Test
    fun aSenderNameIsCleanedAndBounded() {
        assertEquals("Comment:", item(testNotification(type = "post_comment", sender = "   ")).title)
        val long = item(testNotification(type = "post_comment", sender = "x".repeat(500))).title
        assertTrue(long.length < 100, "got ${long.length}")
    }

    @Test
    fun theExcerptIsPlainTextWithTagsStrippedAndEntitiesDecoded() {
        assertEquals("Tom & Jerry", item(testNotification(excerpt = "<p>Tom &amp; <b>Jerry</b></p>")).excerpt)
        assertEquals("a b c", item(testNotification(excerpt = "a \n\n  b\t c")).excerpt)
    }

    @Test
    fun theContentStandsInForAMissingExcerpt() {
        assertEquals("treść", item(testNotification(excerpt = null, content = "<i>treść</i>")).excerpt)
        assertEquals("excerpt", item(testNotification(excerpt = "excerpt", content = "content")).excerpt)
    }

    @Test
    fun aBlankExcerptIsAbsent() {
        assertNull(item(testNotification(excerpt = "  <p> </p> ", content = null)).excerpt)
        assertNull(item(testNotification(excerpt = null, content = null)).excerpt)
    }

    @Test
    fun aHugeExcerptIsClippedWithoutReadingItAll() {
        val shown = assertNotNull(item(testNotification(excerpt = "ab ".repeat(500_000))).excerpt)
        assertTrue(shown.length <= EXCERPT_LIMIT + 1, "got ${shown.length}")
        assertTrue(shown.endsWith("…"))
    }

    @Test
    fun markupThatNeverClosesIsNotRepairedIntoSomethingElse() {
        assertEquals("a", item(testNotification(excerpt = "a <script src=x")).excerpt)
        assertEquals("1 < 2", item(testNotification(excerpt = "1 < 2")).excerpt)
    }

    @Test
    fun theTimeIsRelativeToNow() {
        assertEquals("1 godz. temu", item(testNotification(createdAt = Instant.parse("2026-10-04T11:00:00+02:00"))).timeLabel)
    }

    @Test
    fun aNotificationIsUnreadUnlessSomethingSaysItWasRead() {
        assertTrue(item(testNotification()).unread)
        assertFalse(item(testNotification(readAt = Instant.parse("2026-10-04T11:30:00+02:00"))).unread)
        assertFalse(item(testNotification(status = "read")).unread)
        assertFalse(item(testNotification(status = "SEEN")).unread)
        assertTrue(item(testNotification(status = "unread")).unread)
        assertTrue(item(testNotification(status = "new")).unread)
    }

    private fun specGroup(status: String?, readAt: String?, unreadCount: Int = 1): pl.hejtownik.core.model.Notification {
        val json = buildJsonObject {
            put("uuid", "4f7c3c1e-0000-4000-8000-000000000001")
            put("group_type", "post")
            put("type", "post_comment")
            put("resource_name", "comment")
            put("resource_action", "create")
            put("created_at", "2026-10-04T11:00:00+02:00")
            put("excerpt", "Fajny wpis")
            put("unread_count", unreadCount)
            putJsonObject("sender") { put("username", "kasia") }
            putJsonObject("_links") { putJsonObject("self") { put("href", "/account/notifications/4f7c3c1e") } }
            if (status != null) put("status", status)
            if (readAt != null) put("read_at", readAt)
        }
        return kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromJsonElement(pl.hejtownik.core.model.Notification.serializer(), json)
    }

    @Test
    fun aSpecShapedGroupIsReadWhenReadAtIsSetOrTheStatusSaysSoAndUnreadOtherwise() {

        assertTrue(item(specGroup(status = "new", readAt = null)).unread)
        assertTrue(item(specGroup(status = null, readAt = null)).unread)
        assertTrue(item(specGroup(status = "unread", readAt = null, unreadCount = 3)).unread)
        assertFalse(item(specGroup(status = "new", readAt = "2026-10-04T11:30:00+02:00", unreadCount = 0)).unread, "read_at wins")
        assertFalse(item(specGroup(status = null, readAt = "2026-10-04T11:30:00+02:00", unreadCount = 0)).unread)
        assertFalse(item(specGroup(status = "read", readAt = null, unreadCount = 0)).unread)
    }

    @Test
    fun aGroupWithUnreadMembersIsUnreadWhateverItsReadAtOrStatusSays() {

        val group = item(specGroup(status = "read", readAt = "2026-10-04T11:30:00+02:00", unreadCount = 4))
        assertTrue(group.unread)
        assertEquals(4, group.groupCount)
        assertTrue(item(testNotification(status = "seen", unreadCount = 2, raw = buildJsonObject { put("is_read", true) })).unread)
        assertFalse(item(testNotification(readAt = Instant.parse("2026-10-04T11:30:00+02:00"), unreadCount = 0)).unread)
    }

    @Test
    fun aLinkedNameLeavesNoGapBeforeTheComma() {
        val html = """Użytkownicy <a href="/u/Callow">Callow</a>, <a href="/u/superralf">superralf</a> i 2 innych docenili Twój komentarz"""
        assertEquals("Użytkownicy Callow, superralf i 2 innych docenili Twój komentarz", item(testNotification(content = html, excerpt = null)).excerpt)
        assertEquals("Użytkownicy Callow, superralf", item(testNotification(excerpt = "Użytkownicy Callow , superralf")).excerpt)
        assertEquals("Tom & Jerry", item(testNotification(excerpt = "<p>Tom &amp; <b>Jerry</b></p>")).excerpt)
        assertEquals("a b", item(testNotification(excerpt = "a<br>b")).excerpt)
    }

    @Test
    fun theRawObjectCanSayItWasReadToo() {
        for (key in listOf("is_read", "read", "isRead", "seen")) {
            assertFalse(item(testNotification(raw = buildJsonObject { put(key, true) })).unread, key)
            assertTrue(item(testNotification(raw = buildJsonObject { put(key, false) })).unread, key)
        }
        assertFalse(item(testNotification(raw = buildJsonObject { put("status", "read") })).unread)

        assertTrue(item(testNotification(raw = buildJsonObject { put("is_read", "yes") })).unread)
    }

    private fun targetOf(raw: JsonObject?, type: String = "post_comment", sender: String? = "kasia") =
        item(testNotification(type = type, sender = sender, raw = raw)).target

    @Test
    fun aPostSlugInATypicalPlaceOpensThePost() {
        val shapes = listOf(
            buildJsonObject { putJsonObject("post") { put("slug", "moj-wpis") } },
            buildJsonObject { putJsonObject("resource") { put("slug", "moj-wpis") } },
            buildJsonObject { putJsonObject("subject") { put("slug", "moj-wpis") } },
            buildJsonObject { put("post_slug", "moj-wpis") },
            buildJsonObject { put("postSlug", "moj-wpis") },
            buildJsonObject { putJsonObject("data") { putJsonObject("post") { put("slug", "moj-wpis") } } },
        )
        for (raw in shapes) assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(raw), raw.toString())
    }

    @Test
    fun aLinkToAPostOpensThePost() {
        val links = listOf("/wpis/moj-wpis", "https://www.hejto.pl/wpis/moj-wpis", "https://hejto.pl/wpis/moj-wpis?x=1#komentarz", "/posts/moj-wpis", "https://api.hejto.pl/posts/moj-wpis")
        for (key in listOf("url", "link", "href", "uri", "path")) {
            for (link in links) {
                assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(buildJsonObject { put(key, link) }), "$key=$link")
            }
        }

        assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(buildJsonObject { put("url", "/posts/moj-wpis/comments/abc") }))
    }

    @Test
    fun aLinkInsideALinksObjectIsFoundToo() {
        val raw = buildJsonObject { putJsonObject("_links") { putJsonObject("post") { put("href", "/posts/moj-wpis") } } }
        assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(raw))
    }

    @Test
    fun theNotificationsOwnLinkIsReadWhenItNamesAPost() {

        val raw = buildJsonObject { putJsonObject("_links") { putJsonObject("self") { put("href", "/posts/moj-wpis/comments/c-1") } } }
        assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(raw))
    }

    @Test
    fun theNotificationsOwnAddressIsNotATarget() {
        val raw = buildJsonObject { putJsonObject("_links") { putJsonObject("self") { put("href", "/account/notifications/abc") } } }
        assertNull(targetOf(raw, type = "post_comment", sender = null))
    }

    @Test
    fun aLinkToAProfileOpensTheProfileOnlyForAFollow() {
        assertEquals(NotificationTarget.Profile("jan"), targetOf(buildJsonObject { put("url", "/uzytkownik/jan") }, type = "user_follow", sender = null))
        assertEquals(NotificationTarget.Profile("jan"), targetOf(buildJsonObject { put("href", "/users/jan") }, type = "new_follower", sender = null))

        for (type in listOf("post_mention", "post_comment", "post_like", "x")) {
            assertNull(targetOf(buildJsonObject { put("url", "/uzytkownik/jan") }, type = type, sender = null), type)
        }
    }

    private val freeTextKeys = listOf(
        "excerpt", "content", "content_plain", "contentPlain", "text", "body", "message", "description", "title", "html", "summary",
        "comment", "EXCERPT", "Content",
    )

    @Test
    fun aLinkInsideTheTextOfTheNotificationNeverBeatsTheStructuredPost() {

        for (key in freeTextKeys) {
            val byPostSlug = buildJsonObject {
                put(key, "https://hejto.pl/wpis/other-post")
                put("post_slug", "real-post")
            }
            assertEquals(NotificationTarget.Post("real-post"), targetOf(byPostSlug), "$key beside post_slug")
            val byNestedSlug = buildJsonObject {
                put(key, "/posts/other-post/comments/abc")
                putJsonObject("post") { put("slug", "real-post") }
            }
            assertEquals(NotificationTarget.Post("real-post"), targetOf(byNestedSlug), "$key beside post.slug")
            val byUrl = buildJsonObject {
                put(key, "/wpis/other-post")
                put("url", "/wpis/real-post")
            }
            assertEquals(NotificationTarget.Post("real-post"), targetOf(byUrl), "$key beside url")
        }
    }

    @Test
    fun aLinkThatIsOnlyInTheTextLeadsNowhere() {
        for (key in freeTextKeys) {
            for (link in listOf("https://hejto.pl/wpis/other-post", "/wpis/other-post", "/posts/other-post", "https://api.hejto.pl/posts/other-post/comments/x")) {
                assertNull(targetOf(buildJsonObject { put(key, link) }, sender = null), "$key = $link")
            }
        }
    }

    @Test
    fun aProfileLinkInTheTextIsNotAProfileTargetEither() {
        for (key in freeTextKeys) {
            assertNull(targetOf(buildJsonObject { put(key, "/uzytkownik/jan") }, sender = null), key)

            assertEquals(NotificationTarget.Profile("kasia"), targetOf(buildJsonObject { put(key, "/uzytkownik/jan") }, type = "user_follow", sender = "kasia"), key)
        }
    }

    @Test
    fun textHiddenInsideAnObjectOrListUnderATextKeyIsNotScannedEither() {
        val nested = buildJsonObject {
            putJsonObject("content") { put("rendered", "/wpis/other-post"); put("url", "/wpis/other-post") }
            put("body", buildJsonArray { add(JsonPrimitive("/wpis/other-post")) })
        }
        assertNull(targetOf(nested, sender = null))
    }

    @Test
    fun aStructuredAddressStillWorksNextToText() {
        val raw = buildJsonObject {
            put("excerpt", "wow, /wpis/other-post")
            put("link", "https://www.hejto.pl/wpis/real-post")
        }
        assertEquals(NotificationTarget.Post("real-post"), targetOf(raw))
        assertEquals(NotificationTarget.Post("real-post"), targetOf(buildJsonObject { put("url", "/wpis/real-post") }))
    }

    @Test
    fun aPostBeatsAProfileWhenBothAreThere() {
        val raw = buildJsonObject {
            put("author_url", "/uzytkownik/jan")
            put("url", "/wpis/moj-wpis")
        }
        assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(raw))
    }

    @Test
    fun aFollowOpensTheSendersProfile() {
        assertEquals(NotificationTarget.Profile("kasia"), targetOf(buildJsonObject {}, type = "user_follow", sender = "kasia"))
        assertEquals(NotificationTarget.Profile("kasia"), targetOf(null, type = "user_follow", sender = "kasia"))
    }

    @Test
    fun aCommentWithNoPostInItOpensNothingRatherThanTheWrongPage() {
        assertNull(targetOf(buildJsonObject {}, type = "post_comment", sender = "kasia"))
        assertNull(targetOf(null, type = "post_like", sender = "kasia"))
    }

    @Test
    fun aMentionWithNoPostOpensNothingRatherThanTheSendersProfile() {

        assertNull(targetOf(buildJsonObject {}, type = "post_mention", sender = "kasia"))
        assertNull(targetOf(null, type = "comment_mention", sender = "kasia"))
    }

    @Test
    fun aMentionWithAPostOpensThePost() {
        assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(buildJsonObject { put("post_slug", "moj-wpis") }, type = "post_mention", sender = "kasia"))
    }

    @Test
    fun anAddressThatIsNotAPlainSlugOrNameIsNeverATarget() {
        val hostile = listOf(
            "/wpis/..", "/wpis/a%2Fb", "/posts/..", "/posts/%2e%2e", "/wpis/a b", "/posts/", "/wpis/", "javascript:alert(1)",
            "https://evil.example/wpis/moj-wpis", "https://www.hejto.pl.evil.example/wpis/moj-wpis", "//evil.example/wpis/x",
            "intent:#Intent;end", "file:///sdcard/x", "data:text/html,x", "https://www.hejto.pl@evil.example/wpis/x",
        )
        for (link in hostile) {
            assertNull(targetOf(buildJsonObject { put("url", link) }, type = "post_comment", sender = null), link)
        }
        for (slug in listOf("..", ".", "a/b", "a b", "a?b", "a#b", "a%2Fb", "", "x".repeat(300))) {
            assertNull(targetOf(buildJsonObject { putJsonObject("post") { put("slug", slug) } }, sender = null), "slug [$slug]")
        }
    }

    @Test
    fun aSenderWhoseNameIsNotAPlainUsernameIsNeverAProfileTarget() {
        for (name in listOf("a/b", "..", "a b", "x".repeat(100))) {
            assertNull(targetOf(buildJsonObject {}, type = "user_follow", sender = name), "sender [$name]")
        }
    }

    @Test
    fun anyShapeOfRawYieldsAnItemAndNeverThrows() {
        val deep = (1..200).fold<Int, kotlinx.serialization.json.JsonElement>(buildJsonObject { put("slug", "deep") }) { inner, _ ->
            buildJsonObject { put("post", inner) }
        }
        val odd = listOf(
            null,
            buildJsonObject {},
            buildJsonObject { put("slug", 123) },
            buildJsonObject { put("slug", JsonNull) },
            buildJsonObject { put("post", "x") },
            buildJsonObject { put("post", JsonArray(listOf(JsonPrimitive(1), JsonNull))) },
            buildJsonObject { put("url", buildJsonArray { add(JsonPrimitive("/wpis/a")) }) },
            buildJsonObject { put("sender", JsonNull); put("type", 5); put("created_at", true) },
            buildJsonObject { put("html", "<script>alert(1)</script>".repeat(10_000)) },
            buildJsonObject { put("blob", "x".repeat(2_000_000)) },
            deep as JsonObject,
            buildJsonObject { for (i in 0 until 5_000) put("k$i", "v$i") },
        )
        for (raw in odd) {
            val result = item(testNotification(raw = raw))
            assertEquals("n-1", result.id)
            assertTrue(result.title.isNotEmpty())
        }
    }

    @Test
    fun aHugeObjectIsOnlyScannedUpToALimit() {

        val raw = buildJsonObject {
            for (i in 0 until 10_000) put("k$i", "v$i")
            put("url", "/wpis/late")
        }
        assertNull(targetOf(raw, sender = null))
    }

    @Test
    fun theRawJsonIsNeverPartOfWhatIsShown() {
        val shown = item(testNotification(excerpt = null, content = null, raw = buildJsonObject { put("secret_field", "TOPSECRET-VALUE") }))
        assertFalse("TOPSECRET" in shown.title)
        assertNull(shown.excerpt)
    }

    @Test
    fun theIdIsTheUuid() {
        assertEquals("abc-123", item(testNotification(uuid = "abc-123")).id)
    }

    private fun specGroup(
        type: String,
        resourceName: String,
        resourceAction: String,
        sender: String = "kasia",
        extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {},
    ): JsonObject = buildJsonObject {
        put("uuid", "n-1")
        put("group_type", "post")
        put("type", type)
        put("resource_name", resourceName)
        put("resource_action", resourceAction)
        put("status", "new")
        put("unread_count", 1)
        put("created_at", "2026-10-04T11:00:00+02:00")
        put("excerpt", "Fajny wpis")
        putJsonObject("sender") {
            put("username", sender)
            putJsonObject("_links") { putJsonObject("self") { put("href", "/users/$sender") } }
        }
        putJsonObject("_links") { putJsonObject("self") { put("href", "/account/notifications/n-1") } }
        extra()
    }

    @Test
    fun regressionTheSendersProfileLinkIsNeverWhereACommentOrALikeLeads() {

        assertNull(targetOf(specGroup("post_comment", "comment", "create"), "post_comment"))
        assertNull(targetOf(specGroup("post_like", "post", "like"), "post_like"))
        assertNull(targetOf(specGroup("comment_like", "comment", "like"), "comment_like"))
        assertNull(targetOf(specGroup("post_mention", "post", "mention"), "post_mention"))
        assertNull(targetOf(specGroup("x", "y", "z"), "x"))
    }

    @Test
    fun aCommentGroupWithItsPostInResourceParamsOpensThePost() {
        val raw = specGroup("post_comment", "comment", "create") {
            putJsonObject("resource_params") { put("slug", "moj-wpis"); put("comment_uuid", "c-1") }
        }
        assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(raw, "post_comment"))
    }

    @Test
    fun theParamsObjectsAreAPlaceToLookForThePost() {
        for (key in listOf("resource_params", "resourceParams", "params", "RESOURCE_PARAMS")) {
            val bySlug = specGroup("post_like", "post", "like") { putJsonObject(key) { put("slug", "moj-wpis") } }
            assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(bySlug, "post_like"), "$key.slug")
            val byPostSlug = specGroup("post_like", "post", "like") { putJsonObject(key) { put("post_slug", "moj-wpis") } }
            assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(byPostSlug, "post_like"), "$key.post_slug")
            val byPostText = specGroup("post_like", "post", "like") { putJsonObject(key) { put("post", "moj-wpis") } }
            assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(byPostText, "post_like"), "$key.post as text")
            val byPostObject = specGroup("post_like", "post", "like") { putJsonObject(key) { putJsonObject("post") { put("slug", "moj-wpis") } } }
            assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(byPostObject, "post_like"), "$key.post.slug")
        }
    }

    @Test
    fun aBadSlugInTheParamsIsNotATarget() {
        for (slug in listOf("..", "a/b", "a b", "")) {
            val raw = specGroup("post_like", "post", "like") { putJsonObject("resource_params") { put("slug", slug); put("post", slug) } }
            assertNull(targetOf(raw, "post_like"), "slug [$slug]")
        }
    }

    @Test
    fun aSlugKeyOutsideTheParamsAndPostLikeParentsIsNotAPost() {

        assertNull(targetOf(specGroup("post_like", "post", "like") { put("slug", "x") }, "post_like"))
    }

    @Test
    fun aSenderIsNeverATargetWhateverItCarries() {

        val raw = specGroup("post_comment", "comment", "create") {
            putJsonObject("sender") {
                put("username", "kasia")
                put("post_slug", "from-sender")
                putJsonObject("post") { put("slug", "from-sender") }
                putJsonObject("_links") { putJsonObject("self") { put("href", "/posts/from-sender") } }
            }
        }
        assertNull(targetOf(raw, "post_comment"))
        val withRealPost = specGroup("post_comment", "comment", "create") {
            putJsonObject("sender") { put("post_slug", "from-sender") }
            put("post_slug", "real-post")
        }
        assertEquals(NotificationTarget.Post("real-post"), targetOf(withRealPost, "post_comment"))

        val upper = specGroup("post_comment", "comment", "create") { putJsonObject("Sender") { put("post_slug", "from-sender") } }
        assertNull(targetOf(upper, "post_comment"))
    }

    @Test
    fun aFollowOpensTheFollowersProfileFromTheSender() {
        assertEquals(NotificationTarget.Profile("kasia"), targetOf(specGroup("user_follow", "user", "follow"), "user_follow"))
    }

    @Test
    fun aFollowWithoutAReadableSenderOpensNothing() {

        val raw = specGroup("user_follow", "user", "follow") { put("excerpt", "/uzytkownik/jan") }
        assertNull(targetOf(raw, type = "user_follow", sender = null))
    }

    @Test
    fun aLikeOfACommentWithItsPostInTheNotificationsOwnLinkOpensThePost() {
        val raw = specGroup("comment_like", "comment", "like") {
            putJsonObject("_links") { putJsonObject("self") { put("href", "https://api.hejto.pl/posts/moj-wpis/comments/c-1") } }
        }
        assertEquals(NotificationTarget.Post("moj-wpis"), targetOf(raw, "comment_like"))
    }

    @Test
    fun theOriginalEightFieldsStillBuildARow() {

        val row = NotificationItem("id", NotificationKind.Comment, "t", null, true, "5 min temu", NotificationNow, null)
        assertNull(row.senderName)
        assertNull(row.senderAvatarUrl)
        assertEquals(1, row.groupCount)
        assertEquals(NotificationDay.Earlier, row.day)
    }

    @Test
    fun theActorsNameAndPictureComeFromTheSender() {
        val avatar = pl.hejtownik.core.model.ImageRef(urls = mapOf("50x50" to "https://cdn.example/a50.jpg", "250x250" to "https://cdn.example/a250.jpg"))
        val row = item(testNotification(sender = "kasia", senderAvatar = avatar))
        assertEquals("kasia", row.senderName)
        assertEquals("https://cdn.example/a250.jpg", row.senderAvatarUrl, "the first variant wide enough for a 40 dp avatar")
    }

    @Test
    fun aPictureThatIsNotHttpsIsNotLoaded() {
        val avatar = pl.hejtownik.core.model.ImageRef(urls = mapOf("250x250" to "http://cdn.example/a.jpg"))
        assertNull(item(testNotification(sender = "kasia", senderAvatar = avatar)).senderAvatarUrl)
    }

    @Test
    fun aNotificationWithoutASenderHasNoActor() {
        val row = item(testNotification(type = "user_warning", sender = null))
        assertNull(row.senderName)
        assertNull(row.senderAvatarUrl)
        assertEquals(NotificationKind.Warning, row.kind, "a user_warning is a Warning (backlog 62)")
    }

    private fun json(text: String) = kotlinx.serialization.json.Json.parseToJsonElement(text) as JsonObject

    @Test
    fun theResourceNamesOfTheSiteGetTheirOwnKinds() {
        val byResource = mapOf(
            "user_warning" to NotificationKind.Warning,
            "community" to NotificationKind.Community,
            "user_achievement" to NotificationKind.Achievement,
        )
        for ((resource, kind) in byResource) {
            assertEquals(kind, item(testNotification(type = "x", resourceName = resource)).kind, resource)
            assertEquals(kind, item(testNotification(type = resource, resourceName = null)).kind, "type $resource")
        }
        assertEquals(NotificationKind.System, item(testNotification(type = "system", resourceName = null)).kind)
        assertEquals(NotificationKind.System, item(testNotification(type = "SYSTEM", resourceName = "whatever")).kind, "a system type wins over the resource")
        assertEquals(NotificationKind.Comment, item(testNotification(type = "post_comment", resourceName = "post")).kind, "the old rules are untouched")
        assertEquals(NotificationKind.Post, item(testNotification(type = "followed_community_post")).kind, "a post in a followed community is a new post")
    }

    @Test
    fun aNewPostOfAFollowedUserIsANewPostAndNotANewFollower() {
        val shapes = listOf(
            testNotification(type = "followed_user_post"),
            testNotification(type = "user_followed_post"),
            testNotification(type = "followed_post", resourceName = "post", resourceAction = "create"),
            testNotification(type = "post_followed_user", resourceName = "post", resourceAction = "create"),
            testNotification(type = "user_follow", resourceName = "post", resourceAction = "create"),
            testNotification(type = "new_post"),
            testNotification(type = "post_created", resourceName = "post", resourceAction = "create"),
            testNotification(type = "x", resourceName = "post", resourceAction = "create"),
            testNotification(type = "x", groupType = "followed_user_post"),
        )
        for (n in shapes) assertEquals(NotificationKind.Post, item(n).kind, "${n.type}/${n.resourceName}/${n.resourceAction}/${n.groupType}")
        assertEquals(NotificationKind.Follow, item(testNotification(type = "user_follow", resourceName = "user_follow", resourceAction = "create")).kind, "a real follower stays")
        assertEquals(NotificationKind.Comment, item(testNotification(type = "post_comment", resourceName = "post", resourceAction = "create")).kind)
        assertEquals(NotificationKind.Like, item(testNotification(type = "post_like", resourceName = "post", resourceAction = "create")).kind)
    }

    @Test
    fun aNewPostOfAFollowedUserOpensThePostNotTheProfile() {
        val raw = specGroup("followed_user_post", "post", "create") {
            putJsonObject("resource_params") { put("slug", "nowy-wpis") }
        }
        assertEquals(NotificationTarget.Post("nowy-wpis"), targetOf(raw, "followed_user_post"))
        assertNull(targetOf(specGroup("followed_user_post", "post", "create"), "followed_user_post"), "no post found: no profile either")
    }

    @Test
    fun aWarningNotificationLeadsToItsWarningByTheUuidItsResourceCarries() {
        val shapes = listOf(
            """{"resource_params":{"uuid":"11111111-2222-3333-4444-555555555555"}}""",
            """{"warning_uuid":"11111111-2222-3333-4444-555555555555"}""",
            """{"resource":{"uuid":"11111111-2222-3333-4444-555555555555"}}""",
            """{"resource_uuid":"11111111-2222-3333-4444-555555555555"}""",
        )
        for (shape in shapes) {
            val row = item(testNotification(type = "user_warning", resourceName = "user_warning", sender = "mod", raw = json(shape)))
            assertEquals(NotificationTarget.Warning("11111111-2222-3333-4444-555555555555"), row.target, shape)
        }

        val own = item(testNotification(uuid = "99999999-2222-3333-4444-555555555555", type = "user_warning", raw = json("""{"uuid":"99999999-2222-3333-4444-555555555555"}""")))
        assertEquals(NotificationTarget.Warning(null), own.target, "no warning uuid known: the list of warnings opens")
        assertEquals(NotificationTarget.Warning(null), item(testNotification(type = "user_warning", raw = null)).target)
        assertEquals(NotificationTarget.Warning(null), item(testNotification(type = "user_warning", raw = json("""{"resource_params":{"uuid":"../../x"}}"""))).target, "an odd id is not used")
    }

    @Test
    fun aCommunityNotificationLeadsToTheCommunity() {
        val shapes = listOf(
            """{"resource_params":{"slug":"hydepark"}}""",
            """{"community_slug":"hydepark"}""",
            """{"community":{"slug":"hydepark"}}""",
            """{"_links":{"self":{"href":"/communities/hydepark"}}}""",
        )
        for (shape in shapes) {
            val row = item(testNotification(type = "x", resourceName = "community", raw = json(shape)))
            assertEquals(NotificationTarget.Community("hydepark"), row.target, shape)
        }
        assertNull(item(testNotification(type = "x", resourceName = "community", raw = json("""{"resource_params":{"slug":"../x"}}"""))).target)
        assertNull(item(testNotification(type = "x", resourceName = "community", raw = json("{}"))).target, "nothing to open")
    }

    @Test
    fun anAchievementOpensTheOwnProfileAndASystemNotificationTheList() {
        assertEquals(NotificationTarget.OwnProfile, item(testNotification(type = "x", resourceName = "user_achievement", sender = null)).target)
        assertEquals(NotificationTarget.NotificationsList, item(testNotification(type = "system", sender = null)).target)
    }

    @Test
    fun theTitlesOfTheNewKindsAreTheirOwn() {
        val titles = listOf(NotificationKind.Warning, NotificationKind.Community, NotificationKind.Achievement, NotificationKind.System).map { TestNotificationStrings.title(it, null) }
        assertEquals(4, titles.toSet().size)
    }

    @Test
    fun aBlankSenderIsNotAnActor() {
        assertNull(item(testNotification(sender = "   ")).senderName)
    }

    @Test
    fun aGroupStandsForItsUnreadCountButNeverForLessThanOne() {
        assertEquals(3, item(testNotification(unreadCount = 3)).groupCount)
        assertEquals(1, item(testNotification(unreadCount = null)).groupCount)
        assertEquals(1, item(testNotification(unreadCount = 0)).groupCount)
        assertEquals(1, item(testNotification(unreadCount = -4)).groupCount)
    }

    @Test
    fun theDayIsDecidedByTheViewersCalendarNotByHoursAgo() {

        fun day(at: String) = notificationDayOf(Instant.parse(at), NotificationNow, warsaw)
        assertEquals(NotificationDay.Today, day("2026-10-04T00:00:01+02:00"))
        assertEquals(NotificationDay.Today, day("2026-10-04T11:59:00+02:00"))
        assertEquals(NotificationDay.Yesterday, day("2026-10-03T23:59:59+02:00"))
        assertEquals(NotificationDay.Yesterday, day("2026-10-03T00:00:00+02:00"))
        assertEquals(NotificationDay.Earlier, day("2026-10-02T23:59:59+02:00"))
        assertEquals(NotificationDay.Earlier, day("2025-01-01T00:00:00+01:00"))
    }

    @Test
    fun theSameInstantCanBeTodayInOneZoneAndYesterdayInAnother() {
        val at = Instant.parse("2026-10-03T23:30:00Z")
        assertEquals(NotificationDay.Today, notificationDayOf(at, NotificationNow, warsaw))
        assertEquals(NotificationDay.Yesterday, notificationDayOf(at, NotificationNow, ZoneId.of("UTC")))
    }

    @Test
    fun aNotificationFromTheFutureIsToday() {

        assertEquals(NotificationDay.Today, notificationDayOf(Instant.parse("2026-10-04T12:10:00+02:00"), NotificationNow, warsaw))
        assertEquals(NotificationDay.Today, notificationDayOf(Instant.parse("2026-10-09T12:00:00+02:00"), NotificationNow, warsaw))
    }

    @Test
    fun theRowCarriesItsDay() {
        assertEquals(NotificationDay.Today, item(testNotification(createdAt = Instant.parse("2026-10-04T11:00:00+02:00"))).day)
        assertEquals(NotificationDay.Yesterday, item(testNotification(createdAt = Instant.parse("2026-10-03T08:00:00+02:00"))).day)
        assertEquals(NotificationDay.Earlier, item(testNotification(createdAt = Instant.parse("2026-09-20T08:00:00+02:00"))).day)
    }

    private fun row(id: String, day: NotificationDay) =
        NotificationItem(id, NotificationKind.Like, "t", null, false, "", NotificationNow, null, day = day)

    @Test
    fun rowsAreGroupedUnderTodayYesterdayAndEarlierInThatOrderKeepingTheirOrderInside() {
        val rows = listOf(
            row("a", NotificationDay.Earlier), row("b", NotificationDay.Today), row("c", NotificationDay.Yesterday),
            row("d", NotificationDay.Today), row("e", NotificationDay.Earlier),
        )
        val groups = groupByDay(rows)
        assertEquals(listOf(NotificationDay.Today, NotificationDay.Yesterday, NotificationDay.Earlier), groups.map { it.day })
        assertEquals(listOf(listOf("b", "d"), listOf("c"), listOf("a", "e")), groups.map { g -> g.items.map { it.id } })
    }

    @Test
    fun aDayWithNoRowsHasNoHeader() {
        assertEquals(listOf(NotificationDay.Earlier), groupByDay(listOf(row("a", NotificationDay.Earlier))).map { it.day })
        assertEquals(emptyList(), groupByDay(emptyList()))
    }
}
