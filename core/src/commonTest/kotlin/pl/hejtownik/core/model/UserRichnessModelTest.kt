package pl.hejtownik.core.model

import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class UserRichnessModelTest {

    private val json = HejtoJson.default

    @Test
    fun aRealSponsorProfileCarriesItsAchievementsWithIconsAndBothDates() {
        val user = json.decodeFromString(UserProfile.serializer(), readFixture("user_profile_sponsor_achievements.json"))

        assertTrue(user.sponsor && !user.exSponsor)
        assertNotNull(user.background)
        assertNull(user.userbar, "a public profile carries no userbar")
        assertEquals(4, user.achievements.size)
        val first = user.achievements.first()
        assertEquals("zagajacz", first.achievement.slug)
        assertEquals("Zagajacz", first.achievement.name)
        assertEquals("Dodaj 50 komentarzy", first.achievement.description)
        assertTrue(first.achievement.icon?.bestFor(100).orEmpty().startsWith("https://cdn.hejto.pl/uploads/icons/"))
        assertEquals(Instant.parse("2022-10-31T00:30:06Z"), first.earnedAt, "the date the user earned it, not the badge definition's")
        assertEquals(listOf("jesienne-wyzwania", "jesienne-wyzwania"), user.achievements.map { it.achievement.slug }.filter { it.startsWith("jesienne") })
    }

    @Test
    fun aGuestProfileWithoutAchievementsHasNone() {
        val user = json.decodeFromString(UserProfile.serializer(), readFixture("user_profile.json"))
        assertEquals(emptyList(), user.achievements)
        assertNull(user.userbar)
    }

    @Test
    fun achievementsAreReadLeniently() {
        fun achievements(body: String) = json.decodeFromString(UserProfile.serializer(), """{"username":"a","achievements":$body}""").achievements

        assertEquals(emptyList(), achievements("[]"))
        assertEquals(emptyList(), achievements("{}"), "PHP: an empty list can arrive as an empty object")
        assertEquals(emptyList(), achievements("null"))

        val mixed = achievements(
            """[{"created_at":"2024-01-01T00:00:00+01:00"},{"achievement":{"slug":"x"}},
                {"achievement":{"slug":"ok","name":"Ok","icon":[]},"created_at":"not a date"},"junk"]""",
        )
        assertEquals(listOf("ok"), mixed.map { it.achievement.slug })
        assertNull(mixed.single().achievement.icon, "an empty icon array is no icon")
        assertNull(mixed.single().achievement.description)
        assertNull(mixed.single().earnedAt)
    }

    @Test
    fun aUserbarIsAnOptionalBlock() {
        val bar = """{"urls":{"400x300":"https://cdn.hejto.pl/u.png"}}"""
        assertEquals("https://cdn.hejto.pl/u.png", json.decodeFromString(UserProfile.serializer(), """{"username":"a","userbar":$bar}""").userbar?.smallest())
        assertNull(json.decodeFromString(UserProfile.serializer(), """{"username":"a","userbar":[]}""").userbar)
        assertNull(json.decodeFromString(UserProfile.serializer(), """{"username":"a","userbar":{}}""").userbar)
    }

    @Test
    fun theOwnAccountCarriesTheUserbarAndTheRankProgress() {
        val account = json.decodeFromString(Account.serializer(), readFixture("account_own_richness.json"))

        assertEquals("Specjalista", account.rank)
        assertEquals("Lider", account.nextRank)
        assertEquals("#B266FF", account.nextRankColor)
        assertEquals("42", account.rankProgress)
        assertNotNull(account.userbar)
        assertTrue(account.exSponsor && !account.sponsor)
        assertNotNull(account.background)
    }

    @Test
    fun theRankProgressIsKeptAsSentWhateverItsType() {
        fun progress(value: String) = json.decodeFromString(Account.serializer(), """{"username":"a","rank_progress":$value}""").rankProgress

        assertEquals("42", progress("\"42\""))
        assertEquals("42.5", progress("42.5"))
        assertEquals("12 %", progress("\"12 %\""))
        assertNull(progress("null"))
        assertNull(progress("[]"))
        assertNull(progress("{}"))
        assertNull(json.decodeFromString(Account.serializer(), """{"username":"a"}""").rankProgress)
    }

    @Test
    fun anAccountOfTheTopRankHasNoNextRank() {
        val account = json.decodeFromString(Account.serializer(), """{"username":"a","current_rank":"Legenda","next_rank":null,"rank_progress":null,"userbar":[]}""")
        assertNull(account.nextRank)
        assertNull(account.rankProgress)
        assertNull(account.userbar)
        assertFalse(account.verified)
    }
}
