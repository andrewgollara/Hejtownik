package pl.hejtownik.android.profile

import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.accountStatus
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ProfileMapperTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")

    @Test
    fun theStatusOfAnotherAccountIsCarriedForTheNameLabel() {
        val statuses = mapOf("banned" to pl.hejtownik.core.model.UserStatus.Banned, "locked" to pl.hejtownik.core.model.UserStatus.Locked, "deleted" to pl.hejtownik.core.model.UserStatus.Deleted, "new" to pl.hejtownik.core.model.UserStatus.Normal)
        for ((wire, status) in statuses) assertEquals(status, testUserProfile().copy(status = wire).toHeaderUi(warsaw).status, wire)
        assertEquals(pl.hejtownik.core.model.UserStatus.Normal, testUserProfile().copy(status = null).toHeaderUi(warsaw).status)
    }

    private val deletedProfileJson = """{"username":"konto_1234","status":"deleted","description":null,"city":null,"current_rank":"Lider","current_color":"#B266FF",
        "verified":false,"sponsor":false,"ex_sponsor":false,"num_posts":120,"num_comments":3100,"created_at":"2022-03-01T12:00:00+01:00"}"""

    @Test
    fun aDeletedAccountIsRecognisedFromTheStatusOfItsProfile() {
        val profile = pl.hejtownik.core.api.HejtoJson.default.decodeFromString(pl.hejtownik.core.model.UserProfile.serializer(), deletedProfileJson)
        val ui = profile.toHeaderUi(warsaw)
        assertTrue(ui.isDeleted)
        assertEquals("konto_1234", ui.username)
        assertEquals("Lider", ui.rank, "the rest of the profile is still drawn, in grey")
    }

    @Test
    fun onlyDeletedIsDeletedBannedLockedNewActiveAndMissingAreNot() {
        for (status in listOf("banned", "locked", "new", "active", "", "removed", null)) {
            assertFalse(testUserProfile().copy(status = status).toHeaderUi(warsaw).isDeleted, "status=$status")
        }
        for (status in listOf("deleted", " Deleted ", "DELETED")) {
            assertTrue(testUserProfile().copy(status = status).toHeaderUi(warsaw).isDeleted, "status=$status")
        }
    }

    @Test
    fun anAuthorOfAPostOrACommentIsRecognisedFromTheSameStatus() {
        val author = pl.hejtownik.core.api.HejtoJson.default.decodeFromString(
            pl.hejtownik.core.model.UserSummary.serializer(),
            """{"username":"konto_1234","status":"deleted","current_rank":"Lider","current_color":"#B266FF"}""",
        )
        assertEquals(pl.hejtownik.core.model.UserStatus.Deleted, author.accountStatus)
    }

    @Test
    fun theHeaderCarriesTheNamesAndCounters() {
        val ui = testUserProfile(username = "Kasia", numPosts = 3123, numComments = 7369).toHeaderUi(warsaw)
        assertEquals("Kasia", ui.username)
        assertEquals("Lider", ui.rank)
        assertEquals("#B266FF", ui.rankColorHex)
        assertEquals("Gdańsk", ui.city)
        assertEquals("Lubię koty.", ui.description)
        assertEquals(3123, ui.postCount)
        assertEquals(7369, ui.commentCount)
        val avatar = assertNotNull(ui.avatarUrl)
        assertTrue(avatar.startsWith("https://"))
    }

    @Test
    fun theBadgesAreCarriedOver() {
        val ui = testUserProfile(verified = true, sponsor = true, exSponsor = true).toHeaderUi(warsaw)
        assertTrue(ui.verified && ui.sponsor && ui.exSponsor)
        val plain = testUserProfile().toHeaderUi(warsaw)
        assertFalse(plain.verified || plain.sponsor || plain.exSponsor)
    }

    @Test
    fun anAvatarOverPlainHttpIsDropped() {
        val insecure = ImageRef(urls = mapOf("250x250" to "http://cdn.hejto.pl/a.jpg"))
        assertNull(testUserProfile().copy(avatar = insecure).toHeaderUi(warsaw).avatarUrl)
        assertNull(testUserProfile().copy(avatar = null).toHeaderUi(warsaw).avatarUrl)
    }

    @Test
    fun aRankColourThatIsNotSixHexDigitsIsDropped() {
        for (bad in listOf("red", "#12345", "#1234567", "B266FF", "#GGGGGG", "javascript:alert(1)", "", " #B266FF")) {
            assertNull(testUserProfile(rankColor = bad).toHeaderUi(warsaw).rankColorHex, "[$bad]")
        }
        assertEquals("#b266ff", testUserProfile(rankColor = "#b266ff").toHeaderUi(warsaw).rankColorHex)
        assertNull(testUserProfile(rankColor = null).toHeaderUi(warsaw).rankColorHex)
    }

    @Test
    fun aBlankRankCityOrDescriptionIsAbsent() {
        val ui = testUserProfile(rank = "  ", city = "", description = " \n ").toHeaderUi(warsaw)
        assertNull(ui.rank)
        assertNull(ui.city)
        assertNull(ui.description)
    }

    @Test
    fun theDescriptionIsPlainTextWithEntitiesDecodedAndBounded() {
        assertEquals("Tom & Jerry", testUserProfile(description = "Tom &amp; Jerry").toHeaderUi(warsaw).description)
        val long = assertNotNull(testUserProfile(description = "a".repeat(5_000)).toHeaderUi(warsaw).description)
        assertTrue(long.length <= DESCRIPTION_MAX_CHARS + 1, "a description is bounded, got ${long.length}")
    }

    @Test
    fun memberSinceIsTheMonthAndYearTheProfileWasCreatedIn() {
        assertEquals(MemberSince(year = 2024, month = 10), testUserProfile(createdAt = Instant.parse("2024-10-04T10:00:00+02:00")).toHeaderUi(warsaw).memberSince)
        for (month in 1..12) {
            val padded = month.toString().padStart(2, '0')
            assertEquals(MemberSince(2021, month), testUserProfile(createdAt = Instant.parse("2021-$padded-15T12:00:00+01:00")).toHeaderUi(warsaw).memberSince)
        }
        assertNull(testUserProfile(createdAt = null).toHeaderUi(warsaw).memberSince)
    }

    @Test
    fun memberSinceFollowsTheViewersTimeZoneAtAMonthBoundary() {
        val instant = Instant.parse("2024-10-31T23:30:00Z")
        assertEquals(MemberSince(2024, 10), testUserProfile(createdAt = instant).toHeaderUi(ZoneId.of("UTC")).memberSince)
        assertEquals(MemberSince(2024, 11), testUserProfile(createdAt = instant).toHeaderUi(warsaw).memberSince)
    }

    @Test
    fun aRankAndACityAreClippedLikeTheDescription() {
        val ui = testUserProfile(rank = "R".repeat(500), city = "C".repeat(500)).toHeaderUi(warsaw)
        val rank = assertNotNull(ui.rank)
        val city = assertNotNull(ui.city)
        assertTrue(rank.length <= RANK_MAX_CHARS + 1 && rank.endsWith("…"), "rank ${rank.length}")
        assertTrue(city.length <= CITY_MAX_CHARS + 1 && city.endsWith("…"), "city ${city.length}")

        assertEquals("Lider", testUserProfile(rank = "Lider").toHeaderUi(warsaw).rank)
        assertEquals("Gdańsk", testUserProfile(city = "Gdańsk").toHeaderUi(warsaw).city)
    }

    @Test
    fun aGuestsProfileHasNoStatsAtAllNotZeros() {
        assertNull(testUserProfile().toHeaderUi(warsaw).stats)
    }

    @Test
    fun theStatsOfWhicheverPeriodsTheProfileCarriesAreShown() {
        val ui = testUserProfile(
            lastDayStats = testStats(posts = 1, comments = 2, postLikes = 3, commentLikes = 4),
            lastMonthStats = testStats(posts = 10, comments = 20, postLikes = 30, commentLikes = 40),
        ).toHeaderUi(warsaw)
        val stats = assertNotNull(ui.stats)
        assertEquals(ActivityUi(posts = 1, comments = 2, likesReceived = 7), stats.day)
        assertNull(stats.week, "a period the profile does not carry is not made up")
        assertEquals(ActivityUi(posts = 10, comments = 20, likesReceived = 70), stats.month)
    }
}
