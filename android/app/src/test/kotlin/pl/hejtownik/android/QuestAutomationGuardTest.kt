package pl.hejtownik.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuestAutomationGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also { check(File(it, "build.gradle.kts").exists()) }
    private val repo = appDir.parentFile.parentFile

    private fun kotlinFiles(set: String) = File(appDir, "src/$set").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test
    fun theEngineIsReachedFromTheGithubSourceSetOnly() {
        for (set in listOf("main", "play", "debug", "release")) {
            for (file in kotlinFiles(set)) {
                val code = stripKotlinComments(file.readText())
                assertFalse("pl.hejtownik.core.automation" in code, "${file.path}: the engine (core.automation) is imported by the github source set only")
            }
        }
    }

    @Test
    fun thePlaySourceSetHoldsOnlyTheInertTwinsOfTheSeam() {
        val files = File(appDir, "src/play/kotlin/pl/hejtownik/android/automation").listFiles().orEmpty().map { it.name }
        assertEquals(listOf("QuestAutomationSeam.kt"), files)
        val code = stripKotlinComments(File(appDir, "src/play/kotlin/pl/hejtownik/android/automation/QuestAutomationSeam.kt").readText())
        for (word in listOf("Worker", "WorkManager", "Receiver", "PendingIntent", "NotificationCompat", "Engine", "like(", "comment(", "startQuest(")) {
            assertFalse(word in code, "the play twins do nothing: found $word")
        }
        assertTrue("fun questAutomationModules(): List<Module> = emptyList()" in code)
        assertTrue("fun questAutomationAvailable(): Boolean = false" in code)
    }

    @Test
    fun bothFlavorsDefineTheSameSeam() {

        fun signatures(set: String): Map<String, String> {
            val found = mutableMapOf<String, String>()
            for (file in kotlinFiles(set).filter { "/automation/" in it.invariantSeparatorsPath }) {
                val code = stripKotlinComments(file.readText())
                for (m in Regex("""^fun (questAutomationModules|startQuestAutomation|questAutomationAvailable|QuestAutomationEliteRow|QuestAutomationScreen|QuestAutomationBannerHost)\(""", RegexOption.MULTILINE).findAll(code)) {
                    var depth = 1
                    var i = m.range.last + 1
                    while (depth > 0) {
                        when (code[i]) { '(' -> depth++; ')' -> depth-- }
                        i++
                    }
                    val params = code.substring(m.range.last + 1, i - 1)

                    val parts = mutableListOf<String>()
                    var level = 0
                    var start = 0
                    for ((k, ch) in params.withIndex()) {
                        when (ch) { '(', '<', '{' -> level++; ')', '>', '}' -> if (!(ch == '>' && params.getOrNull(k - 1) == '-')) level-- }
                        if (ch == ',' && level == 0) { parts += params.substring(start, k); start = k + 1 }
                    }
                    parts += params.substring(start)
                    val shared = parts.map { it.trim() }.filter { it.isNotEmpty() }.filter { "=" !in it.replace("->", "") }
                    val rest = code.substring(i).trimStart()
                    val returns = if (rest.startsWith(":")) rest.substring(1).trimStart().takeWhile { it.isLetterOrDigit() || it in "<>" } else "Unit"
                    found[m.groupValues[1]] = "(${shared.joinToString(",")}):$returns".replace(" ", "")
                }
            }
            return found
        }
        val github = signatures("github")
        val play = signatures("play")
        assertEquals(6, play.size, "the six seam functions exist in the play build")
        for ((name, shape) in play) {
            assertEquals(shape, github.getValue(name), "$name: the same parameters and result in both flavors")
        }
    }

    @Test
    fun theGithubStringsAreInTheGithubSourceSetOnly() {
        for (set in listOf("main", "play", "debug", "release")) {
            File(appDir, "src/$set/res").walkTopDown().filter { it.isFile && it.extension == "xml" }.forEach {
                assertFalse("name=\"qa_" in it.readText(), "${it.path}: the quest automation's strings are in src/github/res only")
            }
        }
        assertTrue("name=\"qa_banner\"" in File(appDir, "src/github/res/values/strings.xml").readText())
    }

    @Test
    fun theSharedCodeOnlyCallsTheSeam() {
        val allowed = setOf("QuestAutomationEliteRow", "QuestAutomationScreen", "QuestAutomationBannerHost", "questAutomationAvailable", "questAutomationModules", "startQuestAutomation")
        for (file in kotlinFiles("main")) {
            val code = stripKotlinComments(file.readText())
            for (import in Regex("""^import pl\.hejtownik\.android\.automation\.(\w+)""", RegexOption.MULTILINE).findAll(code)) {
                assertTrue(import.groupValues[1] in allowed, "${file.path}: imports ${import.groupValues[1]}; shared code may only use the seam $allowed")
            }
        }
    }

    @Test
    fun theOptionIsNotMentionedInThePublicDocs() {
        val publicFiles = listOf("README.md", "CHANGELOG.md", "PRIVACY.md", "docs/store-listing.md", "docs/release-notes.md").map { File(repo, it) }.filter { it.isFile }
        assertTrue(publicFiles.isNotEmpty(), "the scan must reach the public files (README.md): ${publicFiles.map { it.name }}")
        for (file in publicFiles) {
            val text = file.readText().lowercase()
            for (word in listOf("automatyzacja wyzwań", "quest automation", "automatyzacj")) {
                assertFalse(word in text, "${file.path}: the option is not advertised ($word)")
            }
        }
    }

    @Test
    fun theQuestAutomationPrefsAreExcludedFromEveryBackup() {
        val store = File(appDir, "src/github/kotlin/pl/hejtownik/android/automation/AutomationStores.kt").readText()
        assertTrue("\"hejtownik_quest_automation\"" in store && "\"hejtownik_quest_automation_state\"" in store, "the two files are named as the rules expect")
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val rules = File(appDir, "src/main/res/xml/$name").readText()
            for (file in listOf("hejtownik_quest_automation.xml", "hejtownik_quest_automation_state.xml")) {
                val hits = Regex("""<exclude\s+domain="sharedpref"\s+path="${Regex.escape(file)}"\s*/>""").findAll(rules).count()
                assertTrue(hits >= if (name == "backup_rules.xml") 1 else 2, "$name must exclude $file ($hits)")
            }
        }
    }

    @Test
    fun theStopNotificationActionIsOneExplicitImmutableBroadcast() {
        val file = File(appDir, "src/github/kotlin/pl/hejtownik/android/automation/AutomationIntents.kt")
        val code = stripKotlinComments(file.readText())
        val bad = Regex("""ACTION_VIEW|ACTION_SEND|createChooser|\bUri\.parse\(|"(file|https?|intent|mailto|content|javascript|tel|sms):|setPackage\(|FLAG_GRANT|parseUri\(|\.putExtra\(|\.setData\(|FLAG_MUTABLE|sendBroadcast""")
        assertTrue(bad.find(code) == null, "AutomationIntents.kt: no URL, no data, no extra, no mutable PendingIntent (${bad.find(code)?.value})")
        assertEquals(1, Regex("""PendingIntent\.get\w+\(""").findAll(code).count(), "exactly one PendingIntent")
        assertTrue(Regex("""PendingIntent\.getBroadcast\([^)]*Intent\(context,\s*QuestAutomationStopReceiver::class\.java\)[^)]*FLAGS\)""").containsMatchIn(code), "an explicit broadcast to our own receiver, with FLAGS")
        assertTrue(Regex("""const val FLAGS\s*=\s*PendingIntent\.FLAG_IMMUTABLE\b""").containsMatchIn(code))
        assertFalse(Regex("""\bsetForeground|ForegroundInfo|startForeground|AlarmManager|setExpedited""").containsMatchIn(stripKotlinComments(File(appDir, "src/github/kotlin/pl/hejtownik/android/automation").walkTopDown().filter { it.isFile }.joinToString("\n") { it.readText() })), "no foreground service, no alarm, no expedited work")
    }

    @Test
    fun theBackgroundJobIsOneUniqueOneTimeChain() {
        val code = stripKotlinComments(File(appDir, "src/github/kotlin/pl/hejtownik/android/automation/QuestAutomationWorker.kt").readText())
        assertFalse("PeriodicWorkRequest" in code, "a one-time chain scheduled only while the option is on, never a periodic timer")
        assertTrue("setConstraints" in code && "NetworkType.CONNECTED" in code)
    }
}
