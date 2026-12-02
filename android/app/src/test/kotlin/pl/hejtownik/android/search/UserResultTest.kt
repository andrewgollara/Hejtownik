package pl.hejtownik.android.search

import pl.hejtownik.android.feed.avatarImage
import pl.hejtownik.android.profile.testUserProfile
import pl.hejtownik.core.model.ImageRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UserResultTest {

    @Test
    fun aProfileBecomesARowWithItsOwnNumbersAndMarks() {
        val row = testUserProfile(username = "kasia", rank = "Lider", rankColor = "#B266FF", verified = true, sponsor = true, numPosts = 31).toUserResult()
        assertEquals("kasia", row.username)
        assertEquals("Lider", row.rank)
        assertEquals("#B266FF", row.rankColorHex)
        assertEquals(true, row.verified)
        assertEquals(true, row.sponsor)
        assertEquals(31, row.postCount)
        assertEquals("https://cdn.hejto.pl/uploads/users/images/avatars/250x250/kasia.jpg", row.avatarUrl)
    }

    @Test
    fun aRankColourThatIsNotSixHexDigitsAndABlankRankAreDropped() {
        val row = testUserProfile(rank = "  ", rankColor = "red").toUserResult()
        assertNull(row.rank)
        assertNull(row.rankColorHex)
    }

    @Test
    fun anAvatarOffHejtoOrOverPlainHttpIsDropped() {
        val foreign = ImageRef(urls = mapOf("250x250" to "https://evil.example/a.jpg"))
        val plain = avatarImage(id = "u", scheme = "http")
        assertNull(testUserProfile().copy(avatar = foreign).toUserResult().avatarUrl)
        assertNull(testUserProfile().copy(avatar = plain).toUserResult().avatarUrl)
        assertNull(testUserProfile().copy(avatar = null).toUserResult().avatarUrl)
    }

    @Test
    fun theDescriptionIsCleanedAndClipped() {
        assertEquals("Koty & psy", testUserProfile(description = "Koty &amp; psy").toUserResult().description)
        assertNull(testUserProfile(description = "   ").toUserResult().description)
        val clipped = testUserProfile(description = "słowo ".repeat(100)).toUserResult().description!!
        assertEquals(RESULT_DESCRIPTION_MAX_CHARS, clipped.length)
        assertEquals('…', clipped.last())
    }
}
