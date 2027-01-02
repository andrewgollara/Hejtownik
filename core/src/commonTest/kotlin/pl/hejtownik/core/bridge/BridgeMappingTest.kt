package pl.hejtownik.core.bridge

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.auth.LoginResult
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.Notification
import pl.hejtownik.core.model.Poll
import pl.hejtownik.core.model.PollOption
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.UserSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class BridgeMappingTest {

    private val now = Instant.parse("2026-10-04T12:00:00Z")
    private val kasia = UserSummary(username = "kasia")

    private fun post(slug: String) = Post(slug = slug, uuid = "uuid-$slug", author = kasia, createdAt = now)

    private fun comment(uuid: String) = Comment(uuid = uuid, author = kasia, createdAt = now)

    private fun <T> page(items: List<T>, page: Int = 1, pages: Int = 1000, total: Int = 1000) =
        Page(page = page, limit = 20, pages = pages, total = total, embedded = Embedded(items))



    @Test
    fun theThreeSessionStatesMapToTheirKinds() {
        assertEquals(BridgeSessionKind.Unknown, SessionState.Unknown.toBridge().kind)
        val out = SessionState.LoggedOut(null).toBridge()
        assertEquals(BridgeSessionKind.LoggedOut, out.kind)
        assertNull(out.username)
        assertNull(out.logoutReason)
        val inn = SessionState.LoggedIn("kasia", now).toBridge()
        assertEquals(BridgeSessionKind.LoggedIn, inn.kind)
        assertEquals("kasia", inn.username)
        assertNull(inn.logoutReason)
    }

    @Test
    fun anInvoluntaryLogoutKeepsItsTypedReason() {
        assertEquals(BridgeLoginFailure.InvalidCredentials, SessionState.LoggedOut(LoginError.InvalidCredentials).toBridge().logoutReason)
        assertEquals(BridgeLoginFailure.FlowChanged, SessionState.LoggedOut(LoginError.FlowChanged("detail")).toBridge().logoutReason)
        assertEquals(BridgeLoginFailure.BotProtection, SessionState.LoggedOut(LoginError.BotProtection).toBridge().logoutReason)
        assertEquals(BridgeLoginFailure.RateLimited, SessionState.LoggedOut(LoginError.RateLimited(30.seconds)).toBridge().logoutReason)
        assertEquals(BridgeLoginFailure.Network, SessionState.LoggedOut(LoginError.Network(RuntimeException("x"))).toBridge().logoutReason)
    }

    @Test
    fun loginResultsMap() {
        val session = Session(accessToken = "t", expiresAtEpochMillis = 4_102_444_800_000L, username = "kasia")
        val ok = LoginResult.Ok(session).toBridge()
        assertTrue(ok.ok)
        assertNull(ok.failure)
        val err = LoginResult.Err(LoginError.InvalidCredentials).toBridge()
        assertFalse(err.ok)
        assertEquals(BridgeLoginFailure.InvalidCredentials, err.failure)
    }



    @Test
    fun everyApiErrorHasAKind() {
        assertEquals(BridgeErrorKind.Unauthorized, ApiError.Unauthorized.toBridge().kind)
        assertEquals(BridgeErrorKind.Forbidden, ApiError.Forbidden.toBridge().kind)
        assertEquals(BridgeErrorKind.NotFound, ApiError.NotFound.toBridge().kind)
        assertEquals(BridgeErrorKind.Conflict, ApiError.Conflict.toBridge().kind)
        assertEquals(BridgeErrorKind.Locked, ApiError.Locked.toBridge().kind)
        assertEquals(BridgeErrorKind.RateLimited, ApiError.RateLimited(null).toBridge().kind)
        assertEquals(BridgeErrorKind.Validation, ApiError.Validation("x").toBridge().kind)
        assertEquals(BridgeErrorKind.Server, ApiError.Server(503).toBridge().kind)
        assertEquals(BridgeErrorKind.Network, ApiError.Network(RuntimeException()).toBridge().kind)
        assertEquals(BridgeErrorKind.LoginFailed, ApiError.LoginFailed(LoginError.BotProtection).toBridge().kind)
        assertEquals(BridgeErrorKind.Decoding, ApiError.Decoding("/posts", "d").toBridge().kind)
    }

    @Test
    fun networkFailuresCarryNoDetail() {

        val secret = "https://kasia:haslo123@www.hejto.pl/api/auth/callback"
        assertNull(ApiError.Network(RuntimeException(secret)).toBridge().detail)
        assertNull(ApiError.Unauthorized.toBridge().detail)
        assertNull(ApiError.RateLimited(5.seconds).toBridge().detail)
        assertEquals(BridgeLoginFailure.Network, LoginError.Network(RuntimeException(secret)).toBridge())
    }

    @Test
    fun theDetailThatIsSafeToKeepIsKept() {
        assertEquals("orderBy is not a field", ApiError.Validation("orderBy is not a field").toBridge().detail)
        assertEquals("HTTP 503", ApiError.Server(503).toBridge().detail)
        assertEquals("/posts/x", ApiError.Decoding("/posts/x", "Unexpected JSON token").toBridge().detail)
        assertEquals("BotProtection", ApiError.LoginFailed(LoginError.BotProtection).toBridge().detail)
    }



    @Test
    fun aFeedPageKeepsItemsPageNumberAndTheServersHasNext() {
        val result: ApiResult<Page<Post>> = ApiResult.Ok(page(listOf(post("a"), post("b")), page = 3))
        val bridged = result.toFeedResult()
        assertNull(bridged.error)
        val feedPage = assertNotNull(bridged.page)
        assertEquals(listOf("a", "b"), feedPage.items.map { it.slug })
        assertEquals(3, feedPage.page)
        assertTrue(feedPage.hasNext, "page 3 of 1000 says there is more; the UI also stops on an empty page")
    }

    @Test
    fun aFailedFeedHasAnErrorAndNoPage() {
        val result: ApiResult<Page<Post>> = ApiResult.Err(ApiError.Server(500))
        val bridged = result.toFeedResult()
        assertNull(bridged.page)
        assertEquals(BridgeErrorKind.Server, assertNotNull(bridged.error).kind)
    }

    @Test
    fun aPostAndItsCommentsMap() {
        val post: ApiResult<Post> = ApiResult.Ok(post("a"))
        assertEquals("a", assertNotNull(post.toPostResult().post).slug)
        val missing: ApiResult<Post> = ApiResult.Err(ApiError.NotFound)
        assertNull(missing.toPostResult().post)
        assertEquals(BridgeErrorKind.NotFound, assertNotNull(missing.toPostResult().error).kind)

        val comments: ApiResult<Page<Comment>> = ApiResult.Ok(page(listOf(comment("c1")), page = 1, pages = 1, total = 12))
        val bridged = assertNotNull(comments.toCommentsResult().page)
        assertEquals(listOf("c1"), bridged.items.map { it.uuid })
        assertEquals(12, bridged.total, "total counts replies too (verified live, the task)")
        assertFalse(bridged.hasNext)
    }

    @Test
    fun writesSayOkOrCarryTheError() {
        val ok: ApiResult<Unit> = ApiResult.Ok(Unit)
        assertTrue(ok.toWriteResult().ok)
        assertNull(ok.toWriteResult().error)
        val conflict: ApiResult<Unit> = ApiResult.Err(ApiError.Conflict)
        assertFalse(conflict.toWriteResult().ok)
        assertEquals(BridgeErrorKind.Conflict, assertNotNull(conflict.toWriteResult().error).kind)
    }

    @Test
    fun communitiesKeepSlugAndName() {
        val result: ApiResult<Page<Community>> = ApiResult.Ok(page(listOf(Community(name = "Ogólna", slug = "ogolna")), pages = 1))
        val bridged = result.toCommunitiesResult()
        assertEquals(listOf("ogolna" to "Ogólna"), bridged.items.map { it.slug to it.name })
        assertFalse(bridged.hasNext)
        assertNull(bridged.error)
        val failed: ApiResult<Page<Community>> = ApiResult.Err(ApiError.Forbidden)
        assertEquals(BridgeErrorKind.Forbidden, assertNotNull(failed.toCommunitiesResult().error).kind)
    }

    @Test
    fun aNotificationKeepsItsFlatFields() {
        val read = Notification(uuid = "n1", type = "mention", createdAt = now, excerpt = null, sender = kasia, readAt = now)
        val unread = Notification(uuid = "n2", type = "like", createdAt = now)
        val result: ApiResult<Page<Notification>> = ApiResult.Ok(page(listOf(read, unread), pages = 1))
        val bridged = result.toNotificationsResult()
        assertEquals(listOf("n1", "n2"), bridged.items.map { it.uuid })
        assertEquals(listOf(true, false), bridged.items.map { it.isRead })
        assertEquals("", bridged.items[0].excerpt)
        assertEquals("kasia", bridged.items[0].senderName)
        assertNull(bridged.items[1].senderName)
        assertEquals(now.toEpochMilliseconds(), bridged.items[0].createdAtMillis)
        val failed: ApiResult<Page<Notification>> = ApiResult.Err(ApiError.Unauthorized)
        assertEquals(BridgeErrorKind.Unauthorized, assertNotNull(failed.toNotificationsResult().error).kind)
    }

    @Test
    fun aProfileDropsBlankTextAndKeepsTheViewerFlags() {
        val profile = UserProfile(username = "marek_k", description = "  ", city = "Łódź", isFollowed = true, isBlocked = false, numPosts = 7)
        val result: ApiResult<UserProfile> = ApiResult.Ok(profile)
        val bridged = assertNotNull(result.toProfileResult().profile)
        assertEquals("marek_k", bridged.username)
        assertNull(bridged.about)
        assertEquals("Łódź", bridged.city)
        assertTrue(bridged.isFollowed)
        assertFalse(bridged.isBlocked)
        assertEquals(7, bridged.numPosts)
        assertEquals(0L, bridged.memberSinceMillis)
        val missing: ApiResult<UserProfile> = ApiResult.Err(ApiError.NotFound)
        assertEquals(BridgeErrorKind.NotFound, assertNotNull(missing.toProfileResult().error).kind)
    }

    @Test
    fun usersAndTagsMapToFlatLists() {
        val users: ApiResult<Page<UserProfile>> = ApiResult.Ok(page(listOf(UserProfile(username = "a"), UserProfile(username = "b")), pages = 1))
        assertEquals(listOf("a", "b"), users.toUsersResult().items.map { it.username })
        val tags: ApiResult<Page<Tag>> = ApiResult.Ok(page(listOf(Tag(name = "kotlin", numPosts = 3, isFollowed = true)), pages = 1))
        val tag = tags.toTagsResult().items.single()
        assertEquals("kotlin", tag.name)
        assertEquals(3, tag.numPosts)
        assertTrue(tag.isFollowed)
    }

    private fun notificationWith(raw: String): Notification =
        Notification(uuid = "n", type = "comment", createdAt = now, raw = Json.parseToJsonElement(raw).jsonObject)

    @Test
    fun aNotificationNamesItsPostFromAnAddressOrAParameter() {
        assertEquals("abc-1", notificationWith("""{"_links":{"self":{"href":"/posts/abc-1/comments/u1"}}}""").postSlug())
        assertEquals("abc-2", notificationWith("""{"resource_params":{"post":"abc-2"}}""").postSlug())
        assertEquals("abc-3", notificationWith("""{"post_slug":"abc-3"}""").postSlug())
        assertEquals("abc-4", notificationWith("""{"resource":{"slug":"abc-4"}}""").postSlug())
        assertEquals("first", notificationWith("""{"post_slug":"second","url":"https://www.hejto.pl/wpis/first"}""").postSlug())
    }

    @Test
    fun aNotificationNeverTakesItsPostFromTheWordsOfSomebodyOrTheSender() {
        assertNull(notificationWith("""{"excerpt":"https://www.hejto.pl/wpis/planted","sender":{"_links":{"self":{"href":"/posts/x"}}}}""").postSlug())
        assertNull(notificationWith("""{"resource_params":{"post":"../secret"}}""").postSlug())
        assertNull(notificationWith("""{"url":"https://example.com/wpis/other"}""").postSlug())
        assertNull(Notification(uuid = "n", type = "follow", createdAt = now).postSlug())
    }

    @Test
    fun aPollKeepsItsOptionsAndTheViewersVote() {
        val poll = Poll(uuid = "p1", title = "Q", options = listOf(PollOption("A", 1, 2), PollOption("B", 2, 1)), numVotes = 3, userVote = 2)
        val bridged = poll.toBridge()
        assertEquals(listOf("A" to 2, "B" to 1), bridged.options.map { it.title to it.numVotes })
        assertEquals(3, bridged.totalVotes)
        assertEquals(2, bridged.userVote)
        assertEquals(0, Poll(uuid = "p2", options = listOf(PollOption("A", 1))).toBridge().userVote)
    }

    @Test
    fun aCommunityKeepsItsPageFields() {
        val result: ApiResult<Community> = ApiResult.Ok(Community(name = "Ogólna", slug = "ogolna", description = " ", numMembers = 5, isMember = true))
        val info = assertNotNull(result.toCommunityResult().community)
        assertEquals("ogolna", info.slug)
        assertNull(info.about)
        assertEquals(5, info.numMembers)
        assertTrue(info.isMember)
    }
}
