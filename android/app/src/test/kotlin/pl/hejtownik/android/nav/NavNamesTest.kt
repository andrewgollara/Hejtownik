package pl.hejtownik.android.nav

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NavNamesTest {

    @Test
    fun aUsernameIsKeptAsWrittenIncludingItsCase() {
        assertEquals("Fox", cleanUsernameOrNull("Fox"))
        assertEquals("jan.kowalski_2-b", cleanUsernameOrNull("jan.kowalski_2-b"))
    }

    @Test
    fun aMentionsLeadingAtAndSurroundingBlanksAreDropped() {
        assertEquals("kasia", cleanUsernameOrNull("@kasia"))
        assertEquals("kasia", cleanUsernameOrNull("  @kasia  "))
    }

    @Test
    fun aUsernameThatCouldWalkOrBreakAnApiPathIsRefused() {
        val hostile = listOf(
            "", "  ", "@", ".", "..", "...", "a/b", "a\\b", "a b", "a?b", "a#b", "a%2Fb", "a:b", "@@x", "a" + Char(0) + "b",
            "ka" + Char(10) + "sia", Char(8238).toString() + "kasia", "łukasz", "a".repeat(65), "<b>x</b>", "x;y", "x&users[]=y",
        )
        for (name in hostile) assertNull(cleanUsernameOrNull(name), "username [$name]")
    }

    @Test
    fun theLongestUsernameIsSixtyFourCharacters() {
        assertEquals("a".repeat(64), cleanUsernameOrNull("a".repeat(64)))
    }

    @Test
    fun aTagLosesItsHashAndKeepsLettersDigitsUnderscoreAndDash() {
        assertEquals("kotlin", cleanTagNameOrNull("#kotlin"))
        assertEquals("Kotlin_2", cleanTagNameOrNull(" Kotlin_2 "))
        assertEquals("kot-pies", cleanTagNameOrNull("kot-pies"))
        assertEquals("żółć", cleanTagNameOrNull("żółć"))
    }

    @Test
    fun aTagThatCouldWalkOrBreakAnApiPathIsRefused() {
        val hostile = listOf(
            "", " ", "#", "##", "a b", "a/b", "../x", "a?b", "a#b", "a%2Fb", "a.b", "..", "ko" + Char(10) + "t", Char(8238).toString() + "kot",
            "a".repeat(65), "<b>", "x&tags[]=y",
        )
        for (name in hostile) assertNull(cleanTagNameOrNull(name), "tag [$name]")
    }

    @Test
    fun aTagPageAcceptsEveryNameTheFeedsTagInputAcceptsAndSameResult() {

        for (name in listOf("kotlin", "Kotlin_2", "żółć", "a1", "#kotlin", " kot ", "##x")) {
            val fromFeed = pl.hejtownik.android.feed.normalizeTag(name) ?: continue
            assertEquals(fromFeed, cleanTagNameOrNull(name), name)
        }
    }

    @Test
    fun theNewKeysRoundTripThroughJsonLikeEveryOtherKeyOfTheBackStack() {
        val profile = UserProfile("Fox")
        assertEquals(profile, Json.decodeFromString(UserProfile.serializer(), Json.encodeToString(UserProfile.serializer(), profile)))
        val tag = TagPage("żółć")
        assertEquals(tag, Json.decodeFromString(TagPage.serializer(), Json.encodeToString(TagPage.serializer(), tag)))
    }
}
