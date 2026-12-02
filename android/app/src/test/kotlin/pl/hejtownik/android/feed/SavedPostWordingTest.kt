package pl.hejtownik.android.feed

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SavedPostWordingTest {

    private val strings: Map<String, String> = run {

        val file = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml")
        check(file.isFile) { "expected ${file.path}" }
        Regex("""<string name="([^"]+)">([^<]*)</string>""").findAll(file.readText()).associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun theSnackbarsSayWhatWasDoneToTheSavedPosts() {
        assertEquals("Zapisano wpis", strings["snackbar_favorite_added"])
        assertEquals("Usunięto z zapisanych", strings["snackbar_favorite_removed"])
        assertEquals("Nie udało się zapisać wpisu", strings["snackbar_failed_favorite"])
        assertEquals("Nie udało się usunąć z zapisanych", strings["snackbar_failed_unfavorite"])
    }

    @Test
    fun theEmptySavedListExplainsHowToSaveAPost() {
        assertEquals("Brak zapisanych wpisów", strings["feed_empty_saved_title"])
        assertEquals("Zapisz wpis w jego menu, a pojawi się tutaj.", strings["feed_empty_saved_body"])
    }

    @Test
    fun theProfileButtonAndTheScreenItOpensAreZapisaneWpisy() {

        assertEquals("Zapisane wpisy", strings["saved_posts_title"])
    }

    @Test
    fun noWordOfTheAppIsUlubioneAndNoneCallsPostsPosty() {
        for ((name, text) in strings) {
            assertFalse(Regex("ulubion", RegexOption.IGNORE_CASE).containsMatchIn(text), "$name still says ulubione: $text")
            assertFalse(Regex("""\bpost(y|ów|ach|ami|om)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text), "$name says posty, posts are wpisy: $text")
        }
    }
}
