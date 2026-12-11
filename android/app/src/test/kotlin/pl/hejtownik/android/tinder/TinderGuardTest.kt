package pl.hejtownik.android.tinder

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TinderGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }

    private fun kotlinSources(dir: File): List<File> = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val tinderSources: List<File>
        get() = kotlinSources(File(appDir, "src/main")).filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/tinder/" in path || "/pl/hejtownik/android/ui/tinder/" in path
        }

    private fun code(file: File) = stripKotlinComments(file.readText())

    @Test
    fun theScanReachesTheDeckSources() {
        val names = tinderSources.map { it.name }
        for (expected in listOf("TinderViewModel.kt", "TinderState.kt", "DataStoreTinderStore.kt", "TinderScreen.kt", "TinderForgetter.kt")) {
            assertTrue(expected in names, "the scan must reach $expected, found $names")
        }
    }

    @Test
    fun theDeckCallsNoWriteApiAndNeverBuildsARequest() {
        val forbidden = Regex(
            """HttpMethod|\.post\(|\.put\(|\.patch\(|\.delete\w*\(|\.send\w*\(|\.start\(|\.archive\(|\.unarchive\(|\.markRead|\.follow\w*\(|\.like\w*\(|\.report\w*\(|\.block\w*\(|NotificationManager|NotificationCompat|\.notify\(|Intent\(|\.details\(|\.messages\(|\.checkAccess\(""",
        )
        for (file in tinderSources) {
            val hit = forbidden.find(code(file))
            assertTrue(hit == null, "${file.name}: the joke deck sends and writes nothing (${hit?.value})")
        }
    }

    @Test
    fun theOnlyThingTheDeckAsksOfTheServerIsTheListOfConversations() {
        val viewModel = code(tinderSources.single { it.name == "TinderViewModel.kt" })
        val calls = Regex("""\bconversations\.(\w+)\(""").findAll(viewModel).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("list"), calls, "the deck reads the list the messages screen already reads, nothing else")
        for (file in tinderSources) {
            assertFalse(Regex("""\bPostRepository|\bUserRepository|\bInteraction|\bWriteRepository""").containsMatchIn(code(file)), "${file.name} touches no other repository")
        }
    }

    @Test
    fun theDeckNeverLogsOrPrintsAnything() {
        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(|printStackTrace""")
        for (file in tinderSources) assertFalse(output.containsMatchIn(code(file)), "${file.name} must not log")
    }

    @Test
    fun theStoreKnowsNoSnippetNoRankAndNoAvatar() {
        val withoutImports = { file: File -> code(file).lines().filterNot { it.startsWith("import ") }.joinToString("\n") }
        val store = withoutImports(tinderSources.single { it.name == "DataStoreTinderStore.kt" }) + withoutImports(tinderSources.single { it.name == "TinderState.kt" })
        for (word in listOf("snippet", "preview", "excerpt", "content", "avatar", "rank", "TinderCard")) {
            assertFalse(store.contains(word, ignoreCase = true), "what is stored never mentions $word: only names and a decision")
        }
    }

    @Test
    fun theDeckIsKeptInItsOwnFileAndNeverInTheSettingsOrAnotherStore() {
        val store = code(tinderSources.single { it.name == "DataStoreTinderStore.kt" })
        assertTrue("hejtownik_tinder" in store, "its own file")
        val others = kotlinSources(File(appDir, "src/main")).filter { it !in tinderSources }
            .filter { "hejtownik_tinder" in it.readText() && it.name != "AppModule.kt" }
        assertTrue(others.isEmpty(), "no other file names the deck's file: $others")
    }

    private fun exclude(path: String) = Regex("""<exclude\s+domain="file"\s+path="${Regex.escape(path)}"\s*/>""")

    @Test
    fun theDeckIsExcludedFromBackupAndFromTransferToANewPhone() {
        val file = "datastore/hejtownik_tinder.preferences_pb"
        val rules = File(appDir, "src/main/res/xml/backup_rules.xml").readText()
        assertEquals(1, exclude(file).findAll(rules).count(), "backup_rules.xml excludes the deck's DataStore by its exact path")
        assertEquals(1, exclude("$file.tmp").findAll(rules).count(), "backup_rules.xml excludes the .tmp sibling by its exact path")
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        for (section in listOf("cloud-backup", "device-transfer")) {
            val body = checkNotNull(Regex("""<$section[^>]*>(.*?)</$section>""", RegexOption.DOT_MATCHES_ALL).find(extraction)) { "$section missing" }.groupValues[1]
            assertEquals(1, exclude(file).findAll(body).count(), "$section excludes the deck's DataStore")
            assertEquals(1, exclude("$file.tmp").findAll(body).count(), "$section excludes the .tmp sibling")
        }
    }

    @Test
    fun theScreenKeepsItsWindowSecureBecauseItShowsPrivateText() {
        val screen = code(tinderSources.single { it.name == "TinderScreen.kt" })
        assertTrue("SecureMessagesWindow()" in screen, "the cards show the last message of a private conversation")
    }

    @Test
    fun theDeckIsWipedByTheLogoutObserverAndTheSwitch() {
        val forgetter = code(tinderSources.single { it.name == "TinderForgetter.kt" })
        assertTrue(Regex("""is SessionState\.LoggedOut\s*->\s*store\.clear\(\)""").containsMatchIn(forgetter), "the LoggedOut branch empties the store")
        assertFalse(Regex("""SessionState\.Unknown\s*->[^\n]*clear""").containsMatchIn(forgetter), "an unknown session wipes nothing")
        val module = code(File(appDir, "src/main/kotlin/pl/hejtownik/android/di/AppModule.kt"))
        assertTrue(Regex("""forgetTinder\s*=\s*\{\s*get<TinderStore>\(\)\.clear\(\)\s*\}""").containsMatchIn(module), "turning the switch off empties the real store")
        assertTrue(Regex("""single<TinderStore>\s*\{\s*DataStoreTinderStore\.open\(""").containsMatchIn(module), "and that store is the DataStore one")
        assertTrue(Regex("""TinderForgetter\(""").containsMatchIn(module), "the observer is created by the app")
        val app = code(File(appDir, "src/main/kotlin/pl/hejtownik/android/HejtownikApp.kt"))
        assertTrue(Regex("""get<TinderForgetter>\(\)\.start\(\)""").containsMatchIn(app), "and started at launch")
    }

    @Test
    fun theWordsToThePersonSayItIsAJokeAndNothingIsSent() {
        val strings = File(appDir, "src/main/res/values/strings.xml").readText()
        assertTrue(Regex("""name="tinder_joke_note"[^>]*>[^<]*żart[^<]*nic[^<]*wys""").containsMatchIn(strings), "the screen's note says: a joke, nothing is sent")
        assertTrue(Regex("""name="tinder_match_note"[^>]*>[^<]*nic[^<]*wys""").containsMatchIn(strings), "the match moment says nothing is sent")
        val privacy = File(appDir.parentFile.parentFile, "PRIVACY.md").readText()
        assertTrue("hejtownik_tinder" in privacy && "Hejto Tinder" in privacy, "PRIVACY.md describes the deck's file")
    }
}
