package pl.hejtownik.designsystem.text

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PluralResourcesTest {

    private val strings: Map<String, String> = run {
        val file = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml")
        check(file.isFile) { "expected android/designsystem as the working directory, got ${file.path}" }
        Regex("""<string name="([^"]+)">([^<]*)</string>""").findAll(file.readText()).associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun family(prefix: String) = Triple(strings["${prefix}_one"], strings["${prefix}_few"], strings["${prefix}_many"])

    private val families = listOf("ds_likes", "ds_comments", "ds_replies", "ds_show_replies")

    @Test
    fun everyPluralFamilyHasAllThreeFormsAndTakesTheCountAsText() {
        for (prefix in families) {
            val (one, few, many) = family(prefix)
            for ((form, text) in listOf("one" to one, "few" to few, "many" to many)) {
                assertTrue(text != null, "$prefix is missing its $form form")
                assertTrue("%1\$s" in text, "$prefix ($form) must format the count as %1\$s: $text")
                assertFalse("%d" in text || "%1\$d" in text, "$prefix ($form) must not use %d: $text")
            }
        }
    }

    @Test
    fun theWordForRepliesFollowsPolishGrammar() {

        val (one, few, many) = family("ds_replies")
        assertEquals("%1\$s odpowiedź", one)
        assertEquals("%1\$s odpowiedzi", few)
        assertEquals("%1\$s odpowiedzi", many)
    }

    @Test
    fun theShowRepliesButtonIsAVerbPlusTheSameCountedNoun() {
        val (one, few, many) = family("ds_show_replies")
        assertEquals("Pokaż %1\$s odpowiedź", one)
        assertEquals("Pokaż %1\$s odpowiedzi", few)
        assertEquals("Pokaż %1\$s odpowiedzi", many)
    }

    @Test
    fun theFormsAreChosenByTheRuleTheAppUses() {
        fun odpowiedzi(n: Int) = PolishPlural.pick(n, "odpowiedź", "odpowiedzi", "odpowiedzi").let { "$n $it" }
        assertEquals("1 odpowiedź", odpowiedzi(1))
        assertEquals("2 odpowiedzi", odpowiedzi(2))
        assertEquals("5 odpowiedzi", odpowiedzi(5))
        assertEquals("12 odpowiedzi", odpowiedzi(12))
        assertEquals("22 odpowiedzi", odpowiedzi(22))
        assertEquals("0 odpowiedzi", odpowiedzi(0))
    }
}
