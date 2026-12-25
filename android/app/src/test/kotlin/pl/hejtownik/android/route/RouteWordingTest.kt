package pl.hejtownik.android.route

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouteWordingTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir")))

    private fun routeStrings(): Map<String, String> {
        val xml = File(appDir, "src/main/res/values/strings.xml").readText()
        return Regex("""<string name="((?:route_|snackbar_elite_lock)[a-z0-9_]*)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml).associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun theRoutingStringsAreFoundAtAll() {
        assertTrue(routeStrings().size > 25, "the pattern found ${routeStrings().size} strings")
    }

    @Test
    fun anonimAppearsOnlyInTheNegation() {
        val hits = routeStrings().filter { "anonim" in it.value.lowercase() }
        assertEquals(setOf("route_row_note", "route_intro"), hits.keys, "only the row note and the intro may say it, and only as a negation")
        for ((name, text) in hits) assertTrue("To nie czyni Cię anonimowym" in text, "$name must negate it: $text")
        for ((name, text) in hits) assertEquals(1, Regex("anonim", RegexOption.IGNORE_CASE).findAll(text).count(), name)
    }

    @Test
    fun theRowNoteSaysWhatItDoes() {
        val note = routeStrings().getValue("route_row_note")
        assertTrue(note.startsWith("Ukrywa adres IP telefonu przed hejto.pl."), note)
    }

    @Test
    fun theCodeOfTheRoutingScreensNeverSaysAnonymous() {
        val dirs = listOf("src/main/kotlin/pl/hejtownik/android/route", "src/main/kotlin/pl/hejtownik/android/ui/route")
        val files = dirs.flatMap { File(appDir, it).walkTopDown().filter { f -> f.extension == "kt" }.toList() }
        assertTrue(files.size >= 4, "found ${files.size} files")
        for (file in files) assertTrue("anonim" !in file.readText().lowercase(), "${file.name} says anonymous")
    }
}
