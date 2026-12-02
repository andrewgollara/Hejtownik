package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.UserBan
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.UserStatus
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.model.UserWarning
import pl.hejtownik.core.model.accountStatus
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class UserWarningsAndBansTest {

    private val warningPage = """
        {"page":1,"limit":20,"pages":1,"total":2,"_embedded":{"items":[
          {"reason":"Obraza innych","author":{"username":"moderator1"},"uuid":"11111111-2222-3333-4444-555555555555","created_at":"2026-11-01T10:00:00+01:00"},
          {"reason":"Spam","author":[],"uuid":"u2","created_at":"2026-10-01T10:00:00+02:00"}]}}
    """.trimIndent()

    @Test
    fun warningsAreOnePageOfTheAccountsWarningsAndNeedTheBearer() = runTest {
        val h = apiOver(loggedIn()) { respond(warningPage, HttpStatusCode.OK, jsonHeaders) }

        val page = (HejtoUserRepository(h.api).warnings(page = 2, pageSize = 7) as ApiResult.Ok).value

        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/account/warnings", request.url.encodedPath)
        assertEquals("2", request.url.parameters["page"])
        assertEquals("10", request.url.parameters["limit"], "7 is snapped up to a size the endpoint takes (5, 10, 20, 50)")
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals(listOf("Obraza innych", "Spam"), page.items.map { it.reason })
        assertEquals("moderator1", page.items[0].author?.username)
        assertNull(page.items[1].author, "PHP's empty object [] is no author")
        assertEquals(Instant.parse("2026-11-01T10:00:00+01:00"), page.items[0].createdAt)
    }

    @Test
    fun warningsWithoutALoginSendNothing() = runTest {
        val h = apiOver { respond(warningPage, HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiError.Unauthorized, assertIs<ApiResult.Err>(HejtoUserRepository(h.api).warnings()).error)
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun aListOfWarningsAsAnIntegerKeyedObjectAndAnEmptyOneBothRead() = runTest {
        val keyed = """{"page":1,"limit":20,"pages":1,"total":1,"_embedded":{"items":{"1":{"reason":"x","uuid":"a"}}}}"""
        val h = apiOver(loggedIn()) { respond(keyed, HttpStatusCode.OK, jsonHeaders) }
        assertEquals(listOf("x"), (HejtoUserRepository(h.api).warnings() as ApiResult.Ok).value.items.map { it.reason })
        val empty = apiOver(loggedIn()) { respond("""{"page":1,"limit":20,"pages":1,"total":0,"_embedded":{"items":[]}}""", HttpStatusCode.OK, jsonHeaders) }
        assertTrue((HejtoUserRepository(empty.api).warnings() as ApiResult.Ok).value.items.isEmpty())
    }

    @Test
    fun oneWarningByUuidAndItsErrors() = runTest {
        val body = """{"reason":"Spam","author":{"username":"mod"},"uuid":"abc-1","created_at":"2026-11-01T10:00:00+01:00"}"""
        val h = apiOver(loggedIn()) { respond(body, HttpStatusCode.OK, jsonHeaders) }

        val warning = (HejtoUserRepository(h.api).warning("abc-1") as ApiResult.Ok).value

        assertEquals("/account/warnings/abc-1", h.requests.single().url.encodedPath)
        assertEquals("Spam", warning.reason)
        assertEquals("mod", warning.author?.username)
        for ((status, error) in listOf(HttpStatusCode.NotFound to ApiError.NotFound, HttpStatusCode.Forbidden to ApiError.Forbidden)) {
            val failing = apiOver(loggedIn()) { respond("""{"message":"x"}""", status, jsonHeaders) }
            assertEquals(error, assertIs<ApiResult.Err>(HejtoUserRepository(failing.api).warning("abc-1")).error)
        }
        val blank = apiOver(loggedIn()) { respond(body, HttpStatusCode.OK, jsonHeaders) }
        assertIs<ApiResult.Err>(HejtoUserRepository(blank.api).warning(" "))
        assertTrue(blank.requests.isEmpty(), "a blank uuid sends nothing")
    }

    @Test
    fun aWarningWithOddFieldsStillReads() {
        val warning = HejtoJson.default.decodeFromString(UserWarning.serializer(), """{"reason":5,"author":"x","uuid":"u","created_at":"soon"}""")
        assertEquals("5", warning.reason, "a number is kept as text")
        assertNull(warning.author)
        assertNull(warning.createdAt)
        assertEquals("u", warning.uuid)
    }

    @Test
    fun bansAreAPublicReadAGuestCanDoAndTheRecordedAnswerIsAnEmptyList() = runTest {
        val h = apiOver { respond(readFixture("user_bans_empty.json"), HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoUserRepository(h.api).bans("hejto", page = 1, pageSize = 20)

        val page = (result as ApiResult.Ok).value
        assertTrue(page.items.isEmpty())
        assertEquals(0, page.total)
        val request = h.requests.single()
        assertEquals("/users/hejto/bans", request.url.encodedPath)
        assertEquals("20", request.url.parameters["limit"])
        assertNull(request.headers[HttpHeaders.Authorization], "public: no bearer for a guest")
    }

    @Test
    fun aBanReadsItsReasonNoteExpiryAndKnowsWhetherItIsStillOn() = runTest {
        val body = """{"page":1,"limit":20,"pages":1,"total":2,"_embedded":{"items":[
          {"reason":"Spam","note":"drugi raz","expire_at":"2026-12-01T00:00:00+01:00","uuid":"b1","created_at":"2026-11-20T00:00:00+01:00"},
          {"reason":"Trolling","uuid":"b2","created_at":"2026-05-01T00:00:00+02:00"}]}}"""
        val h = apiOver { respond(body, HttpStatusCode.OK, jsonHeaders) }

        val bans = (HejtoUserRepository(h.api).bans("alice") as ApiResult.Ok).value.items

        assertEquals(listOf("Spam", "Trolling"), bans.map { it.reason })
        assertEquals("drugi raz", bans[0].note)
        assertNull(bans[1].expireAt, "no end: a permanent ban")
        val before = Instant.parse("2026-11-25T00:00:00+01:00")
        val after = Instant.parse("2026-12-02T00:00:00+01:00")
        assertTrue(bans[0].isActiveAt(before))
        assertFalse(bans[0].isActiveAt(after), "past its end")
        assertTrue(bans[1].isActiveAt(after), "a permanent ban has no end")
    }

    @Test
    fun bansEncodeTheUsernameAndRefuseBlanks() = runTest {
        val h = apiOver { respond(readFixture("user_bans_empty.json"), HttpStatusCode.OK, jsonHeaders) }
        val repo = HejtoUserRepository(h.api)
        repo.bans("a b")
        assertEquals("/users/a%20b/bans", h.requests.single().url.encodedPath)
        assertIs<ApiResult.Err>(repo.bans(""))
        assertEquals(1, h.requests.size)
        val missing = apiOver { respond("""{"message":"x"}""", HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoUserRepository(missing.api).bans("nobody")).error)
    }

    @Test
    fun theAccountsActiveBanIsReadLeniently() {
        val json = HejtoJson.default
        val banned = json.decodeFromString(
            Account.serializer(),
            """{"username":"alice","status":"banned","active_ban":{"reason":"Spam","expire_at":"2026-12-01T00:00:00+01:00","uuid":"b1","created_at":"2026-11-20T00:00:00+01:00"}}""",
        )
        assertEquals("Spam", banned.activeBan?.reason)
        assertEquals(UserStatus.Banned, banned.accountStatus)
        for (text in listOf("""{"username":"a"}""", """{"username":"a","active_ban":[]}""", """{"username":"a","active_ban":{}}""", """{"username":"a","active_ban":null}""", """{"username":"a","active_ban":"x"}""")) {
            assertNull(json.decodeFromString(Account.serializer(), text).activeBan, text)
        }
        assertEquals(UserStatus.Normal, json.decodeFromString(Account.serializer(), """{"username":"a","status":"new"}""").accountStatus)
    }

    @Test
    fun theStatusOfAUserIsBannedLockedDeletedOrNormal() {
        val expected = listOf(
            "banned" to UserStatus.Banned, "BANNED" to UserStatus.Banned, " locked " to UserStatus.Locked, "deleted" to UserStatus.Deleted,
            "new" to UserStatus.Normal, "active" to UserStatus.Normal, "" to UserStatus.Normal, "surprise" to UserStatus.Normal,
        )
        for ((wire, status) in expected) assertEquals(status, UserStatus.fromWire(wire), wire)
        assertEquals(UserStatus.Normal, UserStatus.fromWire(null))
        assertEquals(UserStatus.Locked, UserProfile(username = "x", status = "locked").accountStatus)
        assertEquals(UserStatus.Banned, UserSummary(username = "x", status = "banned").accountStatus)
        assertEquals(UserStatus.Normal, UserSummary(username = "x").accountStatus)
    }

    @Test
    fun aBanNeverPrintsItsReasonOrNote() {
        val ban = UserBan(reason = "very private reason", note = "internal note")
        assertFalse("private" in ban.toString() || "internal" in ban.toString())
    }
}
