package pl.hejtownik.android.profile

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProfileResourcesTest {

    private val strings: String
        get() {

            val file = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml")
            check(file.isFile) { "expected ${file.path}" }
            return file.readText()
        }

    @Test
    fun theMonthArrayHasTheTwelveMonthsInTheGenitiveInOrder() {
        val array = Regex("""<string-array name="months_genitive">(.*?)</string-array>""", RegexOption.DOT_MATCHES_ALL).find(strings)
        assertTrue(array != null, "months_genitive is missing from strings.xml")
        val months = Regex("""<item>([^<]*)</item>""").findAll(array.groupValues[1]).map { it.groupValues[1] }.toList()
        assertEquals(
            listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia"),
            months,
        )
    }

    @Test
    fun theMemberSinceSentenceTakesTheMonthThenTheYear() {
        val sentence = Regex("""<string name="profile_member_since">([^<]*)</string>""").find(strings)
        assertTrue(sentence != null && sentence.groupValues[1] == "W Hejto od %1\$s %2\$s", "got ${sentence?.groupValues?.get(1)}")
    }
}
