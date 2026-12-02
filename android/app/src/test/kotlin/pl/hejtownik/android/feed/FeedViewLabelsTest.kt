package pl.hejtownik.android.feed

import pl.hejtownik.android.R
import pl.hejtownik.android.ui.feed.ViewLabels
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FeedViewLabelsTest {

    private val strings: String
        get() {

            val file = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml")
            check(file.isFile) { "expected ${file.path}" }
            return file.readText()
        }

    private fun stringValue(name: String): String? =
        Regex("""<string name="$name">([^<]*)</string>""").find(strings)?.groupValues?.get(1)

    private val expectedWords = mapOf(
        FeedView.Homepage to "Strona główna",
        FeedView.Hot to "Gorące",
        FeedView.Top to "Najlepsze",
        FeedView.Commented to "Komentowane",
        FeedView.New to "Nowe",
        FeedView.Followed to "Obserwowane",
        FeedView.Saved to "Zapisane",
        FeedView.Random to "Losowe",
    )

    @Test
    fun everyViewHasALabel() {
        assertEquals(FeedView.entries.toSet(), ViewLabels.keys, "a new view needs a label")
    }

    @Test
    fun everyLabelIsTheResourceOfThatViewAndSaysTheExpectedWord() {
        assertEquals(FeedView.entries.toSet(), expectedWords.keys, "a new view needs its word here")
        for ((view, word) in expectedWords) {
            val resourceName = "feed_view_${view.name.lowercase()}"
            val id = R.string::class.java.getField(resourceName).getInt(null)
            assertEquals(id, ViewLabels.getValue(view), "$view uses R.string.$resourceName")
            assertEquals(word, stringValue(resourceName), "$resourceName")
        }
    }

    @Test
    fun theLoginPromptsNameTheViewTheyBelongTo() {
        assertTrue(stringValue("feed_login_required_followed")!!.contains("obserwowane"))
        assertTrue(stringValue("feed_login_required_saved")!!.contains("zapisane"))
    }
}
