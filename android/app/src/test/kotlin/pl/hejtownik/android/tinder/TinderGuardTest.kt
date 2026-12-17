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
    private val coreMain = File(appDir.parentFile.parentFile, "core/src/commonMain/kotlin/pl/hejtownik/core")

    private fun kotlinSources(dir: File): List<File> = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val tinderSources: List<File>
        get() = kotlinSources(File(appDir, "src/main")).filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/tinder/" in path || "/pl/hejtownik/android/ui/tinder/" in path
        }

    private val coreSources: List<File>
        get() = kotlinSources(File(coreMain, "words")) + listOf("WordRequestGate.kt", "WordMatchRepository.kt", "WordMatchSession.kt").map { File(coreMain, "repo/$it") }

    private fun code(file: File) = stripKotlinComments(file.readText())

    private fun named(files: List<File>, name: String) = code(files.single { it.name == name })

    @Test
    fun theScanReachesTheDeckSources() {
        val names = tinderSources.map { it.name }
        for (expected in listOf("TinderViewModel.kt", "TinderState.kt", "DataStoreTinderStore.kt", "TinderScreen.kt", "TinderForgetter.kt", "DataStoreWordCache.kt", "DataStoreTinderLimits.kt")) {
            assertTrue(expected in names, "the scan must reach $expected, found $names")
        }
        assertTrue(coreSources.size >= 10 && coreSources.all { it.exists() }, "and the core's words and repository")
    }

    @Test
    fun theDeckCallsNoWriteApiAndSendsNoMethodButGet() {
        val forbidden = Regex(
            """HttpMethod\.(Post|Put|Patch|Delete)|\.post\(|\.put\(|\.patch\(|\.delete\w*\(|\.send\w*\(|\.archive\(|\.unarchive\(|\.markRead|\.follow\w*\(|\.like\w*\(|\.report\w*\(|\.block\w*\(|\.vote\w*\(|\.react\w*\(|NotificationManager|NotificationCompat|\.notify\(|Intent\(|\.messages\(""",
        )
        for (file in tinderSources + coreSources) {
            val hit = forbidden.find(code(file))
            assertTrue(hit == null, "${file.name}: the deck reads and writes nothing to Hejto (${hit?.value})")
        }
        assertFalse(Regex("""api\.(post|put|patch|delete)""").containsMatchIn(named(coreSources, "WordRequestGate.kt")))
    }

    @Test
    fun theOnlyRequestsTheDeckMakesGoThroughTheOnePacedDoorWithAnAllowList() {
        val gate = named(coreSources, "WordRequestGate.kt")
        assertTrue(Regex("""PATHS\s*=\s*setOf\("/posts",\s*"/post-comments",\s*"/users",\s*"/tags"\)""").containsMatchIn(gate), "the paths are a closed list")
        assertTrue("api.get(" in gate, "the gate reads with GET")
        val repository = named(coreSources, "WordMatchRepository.kt")
        assertFalse(Regex("""\bapi\.(get|call|execute)\(""").containsMatchIn(repository), "the repository reaches the API only through the gate")
        assertTrue("gate.get(" in repository || "gate.page(" in repository)
        for (file in tinderSources) assertFalse(Regex("""\bHejtoApi\b|\bHttpClient\b|\bPostRepository|\bUserRepository|\bInteraction|\bWriteRepository""").containsMatchIn(code(file)), "${file.name} has no door of its own")
    }

    @Test
    fun theDeckRunsOnlyWithItsScreenAndStartsNoWorkInTheBackground() {
        val background = Regex("""GlobalScope|WorkManager|\bWorker\b|OneTimeWorkRequest|PeriodicWorkRequest|AlarmManager|JobScheduler|ForegroundService|\bService\b|BroadcastReceiver""")
        for (file in tinderSources + coreSources) assertFalse(background.containsMatchIn(code(file)), "${file.name} starts nothing in the background")
        for (file in coreSources.filter { it.name.startsWith("Word") && it.parentFile.name == "repo" }) {
            assertFalse(Regex("""\blaunch\s*[({]|\basync\s*[({]|CoroutineScope\(""").containsMatchIn(code(file)), "${file.name} owns no coroutine: it works in its caller's")
        }
        val viewModel = code(tinderSources.single { it.name == "TinderViewModel.kt" })
        assertFalse(Regex("""appScope|GlobalScope|CoroutineScope\(""").containsMatchIn(viewModel), "the deck's reading belongs to the view model's scope")
        val screen = code(tinderSources.single { it.name == "TinderScreen.kt" })
        assertTrue(Regex("""repeatOnLifecycle\(Lifecycle\.State\.STARTED\)""").containsMatchIn(screen) && "viewModel.stop()" in screen, "it starts with the screen and stops when it goes")
    }

    @Test
    fun theDeckNeverLogsOrPrintsAnything() {
        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(|printStackTrace|\bLogging\b""")
        for (file in tinderSources + coreSources) assertFalse(output.containsMatchIn(code(file)), "${file.name} must not log")
    }

    @Test
    fun noKtorLoggingIsInstalledAtAnyLevelThatPrintsBodiesOrHeaders() {
        val sources = kotlinSources(coreMain) + kotlinSources(File(appDir, "src/main"))
        val verbose = Regex("""LogLevel\.(ALL|BODY|HEADERS)""")
        for (file in sources) assertFalse(verbose.containsMatchIn(code(file)), "${file.name} would log what the deck reads")
    }

    @Test
    fun theDeckKeepsNoTextAndNoNumberOfSimilarity() {
        val store = listOf("DataStoreTinderStore.kt", "DataStoreWordCache.kt", "TinderState.kt").joinToString("\n") { name ->
            code(tinderSources.single { it.name == name }).lines().filterNot { it.startsWith("import ") }.joinToString("\n")
        }
        for (word in listOf("snippet", "excerpt", "content", "body", "title", "score", "similarity")) {
            assertFalse(store.contains(word, ignoreCase = true), "what is stored never mentions $word")
        }
        val models = code(tinderSources.single { it.name == "TinderModels.kt" })
        assertFalse(Regex("""\b(score|similarity|percent|Double|Float)\b""", RegexOption.IGNORE_CASE).containsMatchIn(models), "the screen's models carry a level, never a number")
    }

    @Test
    fun theThreeFilesAreOwnedByTheDeckAndNamedNowhereElse() {
        val named = mapOf(
            "DataStoreTinderStore.kt" to "hejtownik_tinder",
            "DataStoreWordCache.kt" to "hejtownik_tinder_words",
            "DataStoreTinderLimits.kt" to "hejtownik_tinder_limits",
        )
        for ((file, name) in named) assertTrue("\"$name\"" in code(tinderSources.single { it.name == file }), "$file keeps $name")
        val others = kotlinSources(File(appDir, "src/main")).filter { it !in tinderSources }.filter { "hejtownik_tinder" in it.readText() }
        assertTrue(others.isEmpty(), "no other file names a deck file: $others")
    }

    private fun exclude(path: String) = Regex("""<exclude\s+domain="file"\s+path="${Regex.escape(path)}"\s*/>""")

    @Test
    fun everyFileTheDeckWritesIsExcludedFromBackupAndFromTransferWithItsTmpSibling() {
        val declared = tinderSources.flatMap { Regex("""FILE\s*=\s*"(hejtownik_tinder\w*)"""").findAll(code(it)).map { m -> m.groupValues[1] }.toList() }.toSet()
        assertEquals(setOf("hejtownik_tinder", "hejtownik_tinder_words", "hejtownik_tinder_limits"), declared, "the files the code writes")
        val rules = File(appDir, "src/main/res/xml/backup_rules.xml").readText()
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        for (name in declared) {
            val file = "datastore/$name.preferences_pb"
            for (path in listOf(file, "$file.tmp")) {
                assertEquals(1, exclude(path).findAll(rules).count(), "backup_rules.xml excludes $path")
                for (section in listOf("cloud-backup", "device-transfer")) {
                    val body = checkNotNull(Regex("""<$section[^>]*>(.*?)</$section>""", RegexOption.DOT_MATCHES_ALL).find(extraction)) { "$section missing" }.groupValues[1]
                    assertEquals(1, exclude(path).findAll(body).count(), "$section excludes $path")
                }
            }
        }
    }

    @Test
    fun theDeckScreensAreCapturableButTheWordsScreenAndTheMessagesStayProtected() {
        val screen = code(tinderSources.single { it.name == "TinderScreen.kt" })
        assertFalse("SecureMessagesWindow" in screen || "SecureWindow" in screen, "other people's public cards may be captured")
        assertTrue("SecureMessagesWindow()" in code(tinderSources.single { it.name == "TinderMyWordsScreen.kt" }), "the viewer's own words stay protected")
        val messages = File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/messages")
        for (name in listOf("MessagesScreen.kt", "ConversationScreen.kt", "NewConversationScreen.kt", "StartConversationScreen.kt")) {
            assertTrue("SecureMessagesWindow()" in code(File(messages, name)), "$name keeps its secure window")
        }
    }

    @Test
    fun theLogoutObserverTheSwitchAndTheStartupCheckAreWired() {
        val forgetter = code(tinderSources.single { it.name == "TinderForgetter.kt" })
        assertTrue(Regex("""is SessionState\.LoggedOut\s*->\s*forgetAll\(\)""").containsMatchIn(forgetter), "the LoggedOut branch empties the deck")
        assertFalse(Regex("""SessionState\.Unknown\s*->[^\n]*(clear|forgetAll)""").containsMatchIn(forgetter), "an unknown session wipes nothing")
        assertFalse("limits" in forgetter.lowercase(), "the request counter is not the forgetter's to clear")
        val module = code(File(appDir, "src/main/kotlin/pl/hejtownik/android/di/AppModule.kt"))
        assertTrue(Regex("""tinder\s*=\s*get\(\)""").containsMatchIn(module), "the settings group is wired to the gate")
        assertTrue(Regex("""single<TinderStore>\s*\{\s*DataStoreTinderStore\.open\(""").containsMatchIn(module))
        assertTrue(Regex("""single<LimitsStore>\s*\{\s*DataStoreTinderLimits\.open\(""").containsMatchIn(module))
        val app = code(File(appDir, "src/main/kotlin/pl/hejtownik/android/HejtownikApp.kt"))
        for (starter in listOf("TinderForgetter", "TinderStartupCheck", "TinderGate")) assertTrue(Regex("""get<$starter>\(\)\.start\(\)""").containsMatchIn(app), "$starter is started at launch")
    }

    @Test
    fun theOnlyWayToSwitchTheDeckOnIsTheGateAndTheSettingsFlagIsOnlyAMirror() {
        val viewModel = code(File(appDir, "src/main/kotlin/pl/hejtownik/android/settings/SettingsViewModel.kt"))
        assertFalse("setHejtoTinder" in viewModel, "there is no switch that writes the flag")
        assertFalse(File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/settings/TinderSwitch.kt").exists(), "the old switch rows are gone")
        val gate = code(tinderSources.single { it.name == "TinderGate.kt" })
        assertTrue("consentVersion = TinderConsent.CURRENT_VERSION" in gate)
        val drawer = code(File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/MainScreen.kt"))
        assertFalse("shownSettings.hejtoTinder" in drawer, "the drawer reads the gate, not the restorable flag")
    }

    @Test
    fun theWordsToThePersonNameWhatIsReadAndNeverCallItAJoke() {
        val strings = File(appDir, "src/main/res/values/strings.xml").readText()
        assertFalse(Regex("""name="tinder_joke_note"|To match!|tylko żart|To tylko żart""").containsMatchIn(strings), "the joke wording is gone")
        assertTrue(Regex("""name="tinder_footer"[^>]*>Pobiera publiczne wpisy z Hejto[^<]*nic na Hejto nie publikuje ani nie obserwuje[^<]*tylko tu zapisane""").containsMatchIn(strings), "the screen says what it reads and that it writes nothing")
    }
}
