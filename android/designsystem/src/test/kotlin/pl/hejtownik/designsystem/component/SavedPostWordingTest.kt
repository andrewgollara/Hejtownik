package pl.hejtownik.designsystem.component

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SavedPostWordingTest {

    private val strings: Map<String, String> = run {
        val file = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml")
        check(file.isFile) { "expected android/designsystem as the working directory, got ${file.path}" }
        Regex("""<string name="([^"]+)">([^<]*)</string>""").findAll(file.readText()).associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun theBookmarkSaysSaveAndUnsaveAPostAndWhetherItIsSaved() {
        assertEquals("Zapisz wpis", strings["ds_favorite_add"])
        assertEquals("Usuń z zapisanych", strings["ds_favorite_remove"])
        assertEquals("Zapisany", strings["ds_favorite_state_on"])
        assertEquals("Niezapisany", strings["ds_favorite_state_off"])
    }

    @Test
    fun theSwitchedOffBookmarkNamesSavingAsLikesNameTheLikes() {

        assertEquals("Zapisywanie wyłączone przez autora", strings["ds_favorite_disabled"])
    }

    @Test
    fun noWordOfTheDesignSystemIsUlubioneAndNoneCallsPostsPosty() {
        for ((name, text) in strings) {
            assertFalse(Regex("ulubion", RegexOption.IGNORE_CASE).containsMatchIn(text), "$name still says ulubione: $text")
            assertFalse(Regex("""\bpost(y|ów|ach|ami|om)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text), "$name says posty, posts are wpisy: $text")
        }
    }
}
