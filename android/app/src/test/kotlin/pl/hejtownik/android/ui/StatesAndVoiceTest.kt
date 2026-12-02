package pl.hejtownik.android.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.ui.feed.stateKind
import pl.hejtownik.designsystem.component.HejtoStateKind

class StatesAndVoiceTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir")))

    private val strings: Map<String, String> = Regex("""<string name="([a-z0-9_]+)">([^<]*)</string>""")
        .findAll(File(appDir, "src/main/res/values/strings.xml").readText())
        .associate { it.groupValues[1] to it.groupValues[2] }

    @Test
    fun noConnectionIsTheOfflineFaceAndEverythingElseWaits() {
        assertEquals(HejtoStateKind.Offline, FeedError.Network.stateKind())
        for (kind in FeedError.entries.filter { it != FeedError.Network }) {
            assertEquals(HejtoStateKind.Waiting, kind.stateKind(), "$kind")
        }
    }

    @Test
    fun theCopyTableIsInTheResources() {
        assertEquals("Internet poszedł na piwo. Sprawdź połączenie i spróbuj ponownie.", strings["feed_error_network"])
        assertEquals("Internet poszedł na piwo", strings["feed_error_network_title"])
        assertEquals("Sprawdź połączenie i spróbuj ponownie.", strings["feed_error_network_body"])
        assertEquals("Cicho tu.", strings["feed_empty_title"])
        assertEquals("Odśwież albo zmień widok.", strings["feed_empty_body"])
        assertEquals("Tu pojawią się polubienia i komentarze", strings["notifications_guest_title"])
        assertEquals("Zaloguj się, żeby ktoś mógł Cię zagadać.", strings["notifications_guest_body"])
        assertEquals("Jesteś gościem", strings["profile_guest"])
        assertEquals("Zaloguj się, a dostaniesz profil, obserwowanych i zapisane.", strings["profile_guest_body"])
        assertEquals("Wszystko przeczytane", strings["notifications_empty_title"])
        assertTrue(strings.getValue("notifications_empty_my").startsWith("Idź na spacer."))
    }

    @Test
    fun theLoginKeepsItsFormTextsAndTheGuestIsAButton() {

        assertEquals("Zapamiętaj hasło", strings["login_remember_label"])
        assertEquals("Nieprawidłowy login lub hasło", strings["login_error_invalid_credentials"])
        assertEquals("Przeglądaj jako gość", strings["login_browse_as_guest"])
        val login = File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/LoginScreen.kt").readText()
        assertFalse("TextButton" in login, "'Przeglądaj jako gość' is a button of equal rank, not a text link")
        assertTrue("FilledTonalButton" in login)
    }

    @Test
    fun noStateIsStillBuiltFromTheOldPlaceholderBlob() {

        for (name in listOf("feed/FeedStateViews.kt", "profile/GuestProfilePanel.kt", "common/StatePanels.kt")) {
            val source = File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/$name").readText()
            assertFalse("HejtoBrandMark" in source, "$name draws the brand mark as a state figure")
        }
    }
}
