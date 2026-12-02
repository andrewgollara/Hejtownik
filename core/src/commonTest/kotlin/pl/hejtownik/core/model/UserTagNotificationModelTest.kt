package pl.hejtownik.core.model

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonPrimitive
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

class UserTagNotificationModelTest {

    private val json = HejtoJson.default

    @Test
    fun aRealTagDetailDecodes() {
        val tag = json.decodeFromString(Tag.serializer(), readFixture("tag_detail.json"))

        assertTrue(tag.name.isNotBlank())
        assertTrue(tag.numPosts > 0 && tag.numFollows > 0, "the counters are read, not defaulted: posts=${tag.numPosts} follows=${tag.numFollows}")
        assertFalse(tag.isFollowed || tag.isBlocked, "a guest follows and blocks nothing")
    }

    @Test
    fun aRealTagsPageDecodesAndReportsTheCappedPaging() {
        val page = json.decodeFromString(Page.serializer(Tag.serializer()), readFixture("tags_page.json"))

        assertEquals(1, page.page)
        assertEquals(3, page.items.size)
        assertTrue(page.items.all { it.name.isNotBlank() && it.numPosts > 0 })
        assertEquals(page.items.map { it.numPosts }.sortedDescending(), page.items.map { it.numPosts }, "most used first")

        assertTrue(page.hasNext)
    }

    @Test
    fun aFullTagMapsEveryField() {
        val tag = json.decodeFromString(
            Tag.serializer(),
            """
            {"name":"polityka","controversial":true,"war_content":true,"nsfw":true,"num_follows":114,"num_posts":50828,
             "is_followed":true,"is_blocked":true,"_links":{"self":{"href":"/tags/polityka"}}}
            """.trimIndent(),
        )
        assertEquals(Tag("polityka", controversial = true, warContent = true, nsfw = true, numFollows = 114, numPosts = 50828, isFollowed = true, isBlocked = true), tag)
    }

    @Test
    fun aTagWithOnlyANameGetsDefaults() {
        val tag = json.decodeFromString(Tag.serializer(), """{"name":"x"}""")
        assertEquals(Tag("x"), tag)
        assertEquals(0, tag.numPosts)
        assertFalse(tag.isFollowed)
    }

    @Test
    fun aTagsPageDecodes() {
        val page = json.decodeFromString(
            Page.serializer(Tag.serializer()),
            """
            {"page":1,"limit":20,"pages":3,"total":60,"_links":{},
             "_embedded":{"items":[{"name":"a","num_follows":1,"num_posts":2},{"name":"b","num_follows":3,"num_posts":4,"is_followed":true}]}}
            """.trimIndent(),
        )
        assertEquals(listOf("a", "b"), page.items.map { it.name })
        assertTrue(page.hasNext)
        assertTrue(page.items[1].isFollowed)
    }

    @Test
    fun aProfileMapsEveryField() {
        val user = json.decodeFromString(
            UserProfile.serializer(),
            """
            {"username":"alice","sex":"female","description":"hi there","city":"Krakow",
             "avatar":{"urls":{"100x100":"https://cdn.example/a100.png","250x250":"https://cdn.example/a250.png"},"type":"image","uuid":"av"},
             "background":{"urls":{"400x300":"https://cdn.example/b.png"},"type":"image","uuid":"bg"},
             "userbar":{"urls":{"300x50":"https://cdn.example/u.png"}},
             "status":"active","controversial":true,"current_rank":"Sum","current_color":"#ff9034",
             "verified":true,"sponsor":true,"ex_sponsor":true,
             "last_day_stats":{"period":"day","position":5,"num_posts":1,"num_comments":2},
             "last_week_stats":{"period":"week","position":4,"num_posts":3,"num_comments":4},
             "last_month_stats":{"period":"month","position":3,"num_posts":5,"num_comments":6},
             "num_follows":11,"num_posts":12,"num_comments":13,"num_community_members":14,
             "is_followed":true,"is_blocked":true,"donation_link":"https://donate.example/alice",
             "user_note":{"content":"private"},"achievements":[{"slug":"x"}],
             "created_at":"2023-01-17T11:55:27+01:00","_links":{"self":{"href":"/users/alice"}}}
            """.trimIndent(),
        )

        assertEquals("alice", user.username)
        assertEquals("female", user.sex)
        assertEquals("hi there", user.description)
        assertEquals("Krakow", user.city)
        assertEquals("https://cdn.example/a250.png", user.avatar?.largest())
        assertEquals("https://cdn.example/b.png", user.background?.smallest())
        assertEquals("active", user.status)
        assertTrue(user.controversial && user.verified && user.sponsor && user.exSponsor)
        assertEquals("Sum", user.rank)
        assertEquals("#ff9034", user.rankColor)
        assertEquals(UserStats(period = "day", position = 5, numPosts = 1, numComments = 2), user.lastDayStats)
        assertEquals(3, user.lastWeekStats?.numPosts)
        assertEquals(6, user.lastMonthStats?.numComments)
        assertEquals(listOf(11, 12, 13, 14), listOf(user.numFollows, user.numPosts, user.numComments, user.numCommunityMembers))
        assertTrue(user.isFollowed && user.isBlocked)
        assertEquals("https://donate.example/alice", user.donationLink)
        assertEquals(Instant.parse("2023-01-17T10:55:27Z"), user.createdAt)
    }

    @Test
    fun aProfileWithOnlyAUsernameGetsDefaults() {
        val user = json.decodeFromString(UserProfile.serializer(), """{"username":"alice"}""")
        assertEquals("alice", user.username)
        assertNull(user.avatar)
        assertNull(user.rank)
        assertNull(user.lastDayStats)
        assertNull(user.createdAt)
        assertEquals(0, user.numPosts)
        assertFalse(user.isFollowed || user.isBlocked || user.verified)
    }

    @Test
    fun emptyArraysWhereObjectsAreExpectedMeanAbsentOnProfilesAccountsAndNotifications() {

        val user = json.decodeFromString(
            UserProfile.serializer(),
            """{"username":"alice","avatar":[],"background":[],"last_day_stats":[],"last_week_stats":[],"last_month_stats":[]}""",
        )
        assertNull(user.avatar)
        assertNull(user.background)
        assertNull(user.lastDayStats)
        assertNull(user.lastWeekStats)
        assertNull(user.lastMonthStats)

        val account = json.decodeFromString(Account.serializer(), """{"username":"alice","avatar":[],"background":[]}""")
        assertNull(account.avatar)
        assertNull(account.background)

        val n = json.decodeFromString(
            Notification.serializer(),
            """{"uuid":"n1","type":"x","created_at":"2026-10-01T14:22:14+02:00","sender":[]}""",
        )
        assertNull(n.sender)

        val upload = json.decodeFromString(UploadedImage.serializer(), """{"uuid":"i1","urls":[]}""")
        assertEquals(emptyMap(), upload.urls)
    }

    @Test
    fun aRealProfileDecodesAndItsEmptyStatsObjectIsNoStats() {

        val user = json.decodeFromString(UserProfile.serializer(), readFixture("user_profile.json"))

        assertTrue(user.username.isNotBlank())
        assertNotNull(user.avatar, "the avatar must not be swallowed by the lenient block")
        assertTrue(user.avatar?.smallest().orEmpty().startsWith("https://"))
        assertNotNull(user.background)
        assertNotNull(user.rank)
        assertTrue(user.rankColor.orEmpty().startsWith("#"))
        assertTrue(user.numPosts > 0 && user.numComments > 0)
        assertNotNull(user.createdAt)
        assertEquals("active", user.status)
        assertFalse(user.isFollowed || user.isBlocked, "a guest has no relation to the user")
        assertNull(user.lastDayStats, "an empty stats object is not a stats block of zeros")
        assertNull(user.lastWeekStats)
    }

    @Test
    fun anEmptyObjectIsAnAbsentBlockLikeAnEmptyArray() {
        val user = json.decodeFromString(
            UserProfile.serializer(),
            """{"username":"alice","avatar":{},"background":{},"last_day_stats":{},"last_week_stats":{"num_posts":0}}""",
        )
        assertNull(user.avatar)
        assertNull(user.background)
        assertNull(user.lastDayStats)
        assertEquals(0, user.lastWeekStats?.numPosts, "a stats object with content is kept, even when it says zero")
    }

    @Test
    fun aStatsBlockThatDoesNotDecodeNeverBreaksTheProfile() {

        val user = json.decodeFromString(
            UserProfile.serializer(),
            """{"username":"alice","num_posts":4,"last_day_stats":{"num_posts":"many"},"last_week_stats":{"num_posts":2}}""",
        )
        assertEquals(4, user.numPosts)
        assertNull(user.lastDayStats)
        assertEquals(2, user.lastWeekStats?.numPosts)
    }

    @Test
    fun aProfileWithoutAUsernameIsRejected() {
        assertFailsWith<SerializationException> { json.decodeFromString(UserProfile.serializer(), """{"city":"x"}""") }
    }

    @Test
    fun statsKeepTheirNumbersAndTolerateMissingOnes() {
        val stats = json.decodeFromString(
            UserStats.serializer(),
            """
            {"period":"month","period_start":"2026-09-01T00:00:00+02:00","period_end":"2026-09-30T23:59:59+02:00",
             "position":7,"best_position":1,"worst_position":9,"avg_position":4.5,"num_posts":10,"num_comments":20,
             "num_posts_likes_received":30,"num_posts_likes_given":31,"num_comments_likes_received":40,"num_comments_likes_given":41,
             "num_follows_received":50,"num_follows_given":51,"num_tags_followed":9}
            """.trimIndent(),
        )
        assertEquals("month", stats.period)
        assertEquals(Instant.parse("2026-08-31T22:00:00Z"), stats.periodStart)
        assertEquals(Instant.parse("2026-09-30T21:59:59Z"), stats.periodEnd)
        assertEquals(listOf(7, 1, 9), listOf(stats.position, stats.bestPosition, stats.worstPosition))
        assertEquals(4.5, stats.avgPosition)
        assertEquals(listOf(10, 20, 30, 31, 40, 41, 50, 51), listOf(stats.numPosts, stats.numComments, stats.numPostsLikesReceived, stats.numPostsLikesGiven, stats.numCommentsLikesReceived, stats.numCommentsLikesGiven, stats.numFollowsReceived, stats.numFollowsGiven))

        val empty = json.decodeFromString(UserStats.serializer(), "{}")
        assertNull(empty.position)
        assertEquals(0, empty.numPosts)
    }

    @Test
    fun theAccountExposesWhatTheUiNeedsAndNotTheEmail() {
        val account = json.decodeFromString(
            Account.serializer(),
            """
            {"username":"alice","email":"scrubbed@example.invalid","birthday":"1990-01-01","avatar":{"urls":{"100x100":"https://cdn.example/a.png"}},
             "status":"active","current_rank":"Sum","current_color":"#ff9034","verified":true,"sponsor":true,"ex_sponsor":false,
             "num_follows":1,"num_posts":2,"num_comments":3,"num_unread_notifications":4,"num_unread_conversations":5,
             "show_nsfw":true,"show_controversial":false,"show_war_content":true,"blur_nsfw":false,"censor_swear_words":true,
             "automatically_run_gifs":true,"created_at":"2023-01-17T11:55:27+01:00","password_set":true}
            """.trimIndent(),
        )
        assertEquals("alice", account.username)
        assertEquals("https://cdn.example/a.png", account.avatar?.smallest())
        assertEquals("Sum", account.rank)
        assertEquals(4, account.numUnreadNotifications)
        assertEquals(5, account.numUnreadConversations)
        assertTrue(account.showNsfw)
        assertFalse(account.showControversial)
        assertTrue(account.showWarContent)
        assertFalse(account.blurNsfw)
        assertTrue(account.censorSwearWords)
        assertTrue(account.automaticallyRunGifs)
        assertEquals(Instant.parse("2023-01-17T10:55:27Z"), account.createdAt)
    }

    @Test
    fun anAccountMissingItsContentSettingsIsConservative() {
        val account = json.decodeFromString(Account.serializer(), """{"username":"alice"}""")
        assertEquals(0, account.numUnreadNotifications)
        assertFalse(account.showNsfw || account.showControversial || account.showWarContent, "sensitive content stays hidden unless the account opted in")
        assertTrue(account.blurNsfw, "nsfw stays blurred unless the account turned that off")
        assertFalse(account.automaticallyRunGifs || account.censorSwearWords)
    }

    private val notificationJson = """
        {"uuid":"n1","group_type":"post_comments","excerpt":"bob commented","status":"unread",
         "sender":{"username":"bob","avatar":{"urls":{"100x100":"https://cdn.example/bob.png"}},"current_rank":"Sum","sponsor":false,"status":"active"},
         "type":"comment","resource_name":"post","resource_action":"created","created_at":"2026-10-01T14:22:14+02:00",
         "content":"[@alice](/uzytkownik/alice) nice","read_at":"2026-10-01T15:00:00+02:00","_links":{"self":{"href":"/account/notifications/n1"}},
         "future_flag":true}
    """.trimIndent()

    @Test
    fun aNotificationMapsTheDocumentedFields() {
        val n = json.decodeFromString(Notification.serializer(), notificationJson)
        assertEquals("n1", n.uuid)
        assertEquals("comment", n.type)
        assertEquals(Instant.parse("2026-10-01T12:22:14Z"), n.createdAt)
        assertEquals("post_comments", n.groupType)
        assertEquals("bob commented", n.excerpt)
        assertEquals("unread", n.status)
        assertEquals("bob", n.sender?.username)
        assertEquals("https://cdn.example/bob.png", n.sender?.avatar?.smallest())
        assertEquals("post", n.resourceName)
        assertEquals("created", n.resourceAction)
        assertEquals("[@alice](/uzytkownik/alice) nice", n.content)
        assertEquals(Instant.parse("2026-10-01T13:00:00Z"), n.readAt)
        assertTrue(n.isRead)
        assertNull(n.raw, "plain decoding keeps no raw copy")
    }

    @Test
    fun aGroupsUnreadCountIsReadAndAMissingOrOddOneIsNull() {

        val base = """"uuid":"n1","type":"x","created_at":"2026-10-01T14:22:14+02:00""""
        assertEquals(3, json.decodeFromString(Notification.serializer(), "{$base,\"unread_count\":3}").unreadCount)
        assertEquals(0, json.decodeFromString(Notification.serializer(), "{$base,\"unread_count\":0}").unreadCount)
        assertNull(json.decodeFromString(Notification.serializer(), "{$base}").unreadCount)
        assertNull(json.decodeFromString(Notification.serializer(), "{$base,\"unread_count\":null}").unreadCount)
        assertNull(json.decodeFromString(Notification.serializer(), "{$base,\"unread_count\":\"many\"}").unreadCount, "text is not a count, and does not fail the page")
        assertNull(json.decodeFromString(Notification.serializer(), "{$base,\"unread_count\":[]}").unreadCount)
    }

    @Test
    fun aNotificationWithOnlyIdTypeAndTimestampDecodesAndIsUnread() {
        val n = json.decodeFromString(Notification.serializer(), """{"uuid":"n1","type":"x","created_at":"2026-10-01T14:22:14+02:00"}""")
        assertNull(n.sender)
        assertNull(n.excerpt)
        assertNull(n.content)
        assertNull(n.readAt)
        assertFalse(n.isRead)
    }

    @Test
    fun theRawSerializerKeepsEveryKeyIncludingTheOnesTheModelDoesNotKnow() {
        val n = json.decodeFromString(NotificationRawSerializer, notificationJson)
        assertEquals("n1", n.uuid)
        val raw = assertNotNull(n.raw)
        assertEquals(JsonPrimitive(true), raw["future_flag"])
        assertEquals(JsonPrimitive("post_comments"), raw["group_type"])
    }

    @Test
    fun aNotificationsPageDecodesThroughTheRawSerializer() {
        val page = json.decodeFromString(
            Page.serializer(NotificationRawSerializer),
            """{"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":[$notificationJson]}}""",
        )
        assertEquals("n1", page.items.single().uuid)
        assertNotNull(page.items.single().raw)
    }
}
