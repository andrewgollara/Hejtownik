package pl.hejtownik.android.ui.notifications

import pl.hejtownik.designsystem.text.PolishPlural
import pl.hejtownik.designsystem.text.PolishPluralForm
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NotificationGroupCountTextTest {

    private val strings = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml").readText()

    private fun text(name: String): String =
        checkNotNull(Regex("""<string name="$name">([^<]*)</string>""").find(strings)) { "missing $name" }.groupValues[1]

    @Test
    fun eachFormTakesTheCountAndIsItsOwnWord() {
        val one = text("notifications_group_count_one")
        val few = text("notifications_group_count_few")
        val many = text("notifications_group_count_many")
        for (form in listOf(one, few, many)) assertTrue("%1\$s" in form, "'$form' has no count")
        assertEquals(3, setOf(one, few, many).size)
        assertEquals("2 nowe powiadomienia", few.replace("%1\$s", "2"))
        assertEquals("5 nowych powiadomień", many.replace("%1\$s", "5"))
    }

    @Test
    fun theCountPicksTheRightFormInPolish() {
        val forms = mapOf(
            1 to PolishPluralForm.One, 2 to PolishPluralForm.Few, 4 to PolishPluralForm.Few, 5 to PolishPluralForm.Many,
            12 to PolishPluralForm.Many, 22 to PolishPluralForm.Few, 25 to PolishPluralForm.Many, 112 to PolishPluralForm.Many,
        )
        for ((count, form) in forms) assertEquals(form, PolishPlural.form(count), "count $count")
    }
}
