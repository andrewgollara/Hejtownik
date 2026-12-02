package pl.hejtownik.android.profile

import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.ImageRef
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ProfileRichnessMapperTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")

    @Test
    fun theBackgroundIsTheWideVariantFromHejtosCdn() {
        val ui = testUserProfile(background = testImage("backgrounds")).toHeaderUi(warsaw)
        assertEquals("https://cdn.hejto.pl/uploads/backgrounds/1200x900/x.jpg", ui.backgroundUrl)
        assertNull(testUserProfile().toHeaderUi(warsaw).backgroundUrl, "no background, no banner picture")
    }

    @Test
    fun aPictureThatIsNotOnHejtoIsNeverOffered() {
        val strangers = listOf(
            "evil.example", "cdn.hejto.pl.evil.example", "evilhejto.pl", "hejto.pl@evil.example", "127.0.0.1", "192.168.0.1", "localhost",
        )
        for (host in strangers) {
            val ui = testUserProfile(
                background = testImage("backgrounds", host = host),
                userbar = testImage("userbars", host = host),
                achievements = listOf(testAchievement(icon = testImage("icons", host = host))),
            ).toHeaderUi(warsaw)
            assertNull(ui.backgroundUrl, host)
            assertNull(ui.userbarUrl, host)
            assertNull(ui.achievements.single().iconUrl, "the achievement stays, only its picture is refused: $host")
        }

        assertNull(testUserProfile().copy(avatar = testImage("avatars", host = "evil.example")).toHeaderUi(warsaw).avatarUrl)
    }

    @Test
    fun aPictureOverPlainHttpOrWithAPortIsRefused() {
        assertNull(testUserProfile(background = testImage("backgrounds", scheme = "http")).toHeaderUi(warsaw).backgroundUrl)
        val port = ImageRef(urls = mapOf("1200x900" to "https://cdn.hejto.pl:8443/b.jpg"))
        assertNull(testUserProfile(background = port).toHeaderUi(warsaw).backgroundUrl)
        assertNull(testUserProfile(background = ImageRef(urls = emptyMap())).toHeaderUi(warsaw).backgroundUrl)
    }

    @Test
    fun theUserbarComesFromTheProfileOrFromTheOwnAccount() {
        val own = Account(username = "kasia", userbar = testImage("userbars", id = "own"))
        assertTrue(testUserProfile(userbar = testImage("userbars", id = "p")).toHeaderUi(warsaw).userbarUrl.orEmpty().endsWith("/p.jpg"))
        assertTrue(testUserProfile().toHeaderUi(warsaw, own).userbarUrl.orEmpty().endsWith("/own.jpg"), "the account has it when the profile does not")
        assertNull(testUserProfile().toHeaderUi(warsaw).userbarUrl)
    }

    @Test
    fun anAchievementCarriesItsIconNameDescriptionAndDate() {
        val ui = testUserProfile(achievements = listOf(testAchievement(earnedAt = Instant.parse("2025-12-31T23:30:00Z")))).toHeaderUi(warsaw)
        val achievement = ui.achievements.single()
        assertEquals("zagajacz", achievement.slug)
        assertEquals("Zagajacz", achievement.name)
        assertEquals("Dodaj 50 komentarzy", achievement.description)
        assertEquals("https://cdn.hejto.pl/uploads/icons/250x250/zagajacz.png", achievement.iconUrl)
        assertEquals(1, achievement.count)

        assertEquals(listOf(CalendarDate(2026, 1, 1)), achievement.earned)
    }

    @Test
    fun theSameAchievementEarnedTwiceIsShownOnceWithACountAndBothDatesNewestFirst() {
        val ui = testUserProfile(
            achievements = listOf(
                testAchievement(slug = "jesienne-wyzwania", name = "Jesienne wyzwania", earnedAt = Instant.parse("2025-11-13T22:09:57Z")),
                testAchievement(slug = "jesienne-wyzwania", name = "Jesienne wyzwania", earnedAt = Instant.parse("2025-11-14T10:18:27Z")),
            ),
        ).toHeaderUi(warsaw)
        val achievement = ui.achievements.single()
        assertEquals(2, achievement.count)
        assertEquals(listOf(CalendarDate(2025, 11, 14), CalendarDate(2025, 11, 13)), achievement.earned)
    }

    @Test
    fun achievementsAreOrderedByTheirLatestDateNewestFirstAndOnesWithoutADateComeLast() {
        val ui = testUserProfile(
            achievements = listOf(
                testAchievement(slug = "old", name = "Old", earnedAt = Instant.parse("2022-01-01T10:00:00Z")),
                testAchievement(slug = "undated", name = "Undated", earnedAt = null),
                testAchievement(slug = "new", name = "New", earnedAt = Instant.parse("2025-05-05T10:00:00Z")),
                testAchievement(slug = "old", name = "Old", earnedAt = Instant.parse("2026-02-02T10:00:00Z")),
                testAchievement(slug = "undated2", name = "Undated 2", earnedAt = null),
            ),
        ).toHeaderUi(warsaw)
        assertEquals(listOf("old", "new", "undated", "undated2"), ui.achievements.map { it.slug })
        assertEquals(2, ui.achievements.first().count)
    }

    @Test
    fun anAchievementWithoutDatesEarnedTwiceCountsTwiceAndShowsNoDates() {
        val ui = testUserProfile(achievements = List(2) { testAchievement(earnedAt = null) }).toHeaderUi(warsaw)
        assertEquals(2, ui.achievements.single().count)
        assertEquals(emptyList(), ui.achievements.single().earned)
    }

    @Test
    fun aBlankDescriptionIsAbsentAndLongTextIsCut() {
        val blank = testUserProfile(achievements = listOf(testAchievement(description = "  "))).toHeaderUi(warsaw).achievements.single()
        assertNull(blank.description)
        val long = testUserProfile(
            achievements = listOf(testAchievement(name = "N".repeat(500), description = "D".repeat(5000))),
        ).toHeaderUi(warsaw).achievements.single()
        assertTrue(long.name.length <= ACHIEVEMENT_NAME_MAX_CHARS + 1, "name ${long.name.length}")
        assertTrue(assertNotNull(long.description).length <= ACHIEVEMENT_DESCRIPTION_MAX_CHARS + 1)
    }

    @Test
    fun anAchievementWithoutAUsableNameIsDropped() {
        val ui = testUserProfile(achievements = listOf(testAchievement(name = " "), testAchievement(slug = "ok", name = "Ok"))).toHeaderUi(warsaw)
        assertEquals(listOf("ok"), ui.achievements.map { it.slug })
    }

    @Test
    fun noAchievementsIsAnEmptyList() {
        assertEquals(emptyList(), testUserProfile().toHeaderUi(warsaw).achievements)
    }

    @Test
    fun aGuestOrSomebodyElsesProfileHasNoRankProgress() {
        assertNull(testUserProfile().toHeaderUi(warsaw).rankProgress)
    }

    @Test
    fun theOwnAccountGivesTheNextRankAndTheProgress() {
        val account = Account(username = "kasia", nextRank = "Lider", nextRankColor = "#B266FF", rankProgress = "42")
        val progress = assertNotNull(testUserProfile().toHeaderUi(warsaw, account).rankProgress)
        assertEquals("Lider", progress.nextRank)
        assertEquals("#B266FF", progress.nextRankColorHex)
        assertEquals(42, progress.percent)
    }

    @Test
    fun rankProgressIsReadInEveryShapeItCouldComeIn() {
        val cases = mapOf(
            "0" to 0, "42" to 42, "42.4" to 42, "42.5" to 43, "42,5" to 43, " 42 " to 42, "42%" to 42, "42 %" to 42, "100" to 100,
            "0.42" to 42, "0,07" to 7, "1.0" to 100, "0.0" to 0,
        )
        for ((text, percent) in cases) {
            val account = Account(username = "a", nextRank = "Lider", rankProgress = text)
            val progress = assertNotNull(testUserProfile().toHeaderUi(warsaw, account).rankProgress, text)
            assertEquals(percent, progress.percent, "[$text]")
        }
    }

    @Test
    fun anUnreadableProgressKeepsTheNextRankButShowsNoBar() {
        for (text in listOf("abc", "", " ", "-5", "101", "1e9", "NaN", "Infinity", "12/100", null)) {
            val account = Account(username = "a", nextRank = "Lider", rankProgress = text)
            val progress = assertNotNull(testUserProfile().toHeaderUi(warsaw, account).rankProgress, "[$text]")
            assertEquals("Lider", progress.nextRank)
            assertNull(progress.percent, "[$text]")
        }
    }

    @Test
    fun aProgressAloneStillShowsTheBar() {
        val progress = assertNotNull(testUserProfile().toHeaderUi(warsaw, Account(username = "a", rankProgress = "30")).rankProgress)
        assertNull(progress.nextRank)
        assertEquals(30, progress.percent)
    }

    @Test
    fun theTopRankHasNeitherANextRankNorAProgress() {
        assertNull(testUserProfile().toHeaderUi(warsaw, Account(username = "a")).rankProgress)
        assertNull(testUserProfile().toHeaderUi(warsaw, Account(username = "a", nextRank = " ", rankProgress = null)).rankProgress)
    }

    @Test
    fun theNextRankColourMustBeSixHexDigits() {
        for (bad in listOf("red", "#12345", "javascript:x", "", null)) {
            val account = Account(username = "a", nextRank = "Lider", nextRankColor = bad)
            val progress = assertNotNull(testUserProfile().toHeaderUi(warsaw, account).rankProgress)
            assertNull(progress.nextRankColorHex, "[$bad]")
        }
    }

    @Test
    fun theNextRankIsCutLikeTheRank() {
        val progress = assertNotNull(testUserProfile().toHeaderUi(warsaw, Account(username = "a", nextRank = "L".repeat(500))).rankProgress)
        assertTrue(assertNotNull(progress.nextRank).length <= RANK_MAX_CHARS + 1)
    }
}
