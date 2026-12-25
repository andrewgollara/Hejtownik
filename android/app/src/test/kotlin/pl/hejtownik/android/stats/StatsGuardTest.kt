package pl.hejtownik.android.stats

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatsGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }

    private fun kotlinSources(dir: File): List<File> = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val mainSources get() = kotlinSources(File(appDir, "src/main"))

    private val statsSources: List<File>
        get() = mainSources.filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/stats/" in path || "/pl/hejtownik/android/ui/stats/" in path
        }

    private fun code(file: File) = stripKotlinComments(file.readText())

    @Test
    fun theScanReachesTheStatsSources() {
        val names = statsSources.map { it.name }
        for (expected in listOf("HejtoStatsGate.kt", "DataStoreStatsPairing.kt", "DataStoreStatsLimits.kt", "StatsRankingViewModel.kt", "StatsLinks.kt")) {
            assertTrue(expected in names, "the scan must reach $expected, found $names")
        }
    }

    private fun exclude(path: String) = Regex("""<exclude\s+domain="file"\s+path="${Regex.escape(path)}"\s*/>""")

    @Test
    fun everyFileHejtoStatsWritesIsExcludedFromBackupAndFromTransferWithItsTmpSibling() {
        val declared = statsSources.flatMap { Regex("""FILE\s*=\s*"(hejtownik_stats\w*)"""").findAll(code(it)).map { m -> m.groupValues[1] }.toList() }.toSet()
        assertEquals(setOf("hejtownik_stats", "hejtownik_stats_limits"), declared, "the files the code writes")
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
    fun noOtherSourceFileNamesAStatsFile() {
        val owners = setOf("DataStoreStatsPairing.kt", "DataStoreStatsLimits.kt")
        val others = mainSources.filter { it.name !in owners }.filter { "hejtownik_stats" in it.readText() }
        assertTrue(others.isEmpty(), "no other file names a stats file: $others")
    }

    @Test
    fun theStatsCodeMakesNoRequestOfItsOwnAndStartsNoBackgroundWork() {
        val forbidden = Regex(
            """HttpClient|HttpMethod|OkHttp|HttpURLConnection|URL\(|WebView|\bIntent\(|startActivity\(|\.openUri\(|ACTION_VIEW|\bdelay\(|WorkManager|PeriodicWork|AlarmManager|\bTimer\b|while\s*\(true\)|repeatOnLifecycle|\.posts\(""",
        )
        for (file in statsSources) {
            val hit = forbidden.find(code(file))
            assertTrue(hit == null, "${file.name}: stats screens only ask the repository, on the person's action (${hit?.value})")
        }
    }

    @Test
    fun theSiteAddressIsWrittenInOnePlaceOnly() {
        val hosts = mainSources.filter { "hejtostats.pl" in code(it) }.map { it.name }
        assertEquals(listOf("StatsLinks.kt"), hosts)
    }

    @Test
    fun onlyTheConfirmDialogStartsTheBrowser() {
        val callers = mainSources.filter { Regex("""\.openCustomTab\(""").containsMatchIn(code(it)) }.map { it.name }
        assertEquals(listOf("StatsLeaveDialog.kt"), callers)
        val dialog = code(mainSources.single { it.name == "StatsLeaveDialog.kt" })
        assertEquals(1, Regex("""openCustomTab\(""").findAll(dialog).count(), "one call")
        assertTrue(Regex("""val onConfirm = \{[^}]*openCustomTab\(""").containsMatchIn(dialog), "and it is inside the confirm lambda")
    }

    @Test
    fun theStatsDialogIsTheSharedLeaveDialogAndNotACopyOfIt() {
        val dialog = code(mainSources.single { it.name == "StatsLeaveDialog.kt" })
        assertTrue("LeaveAlertDialog(" in dialog, "it builds on the shared dialog")
        assertFalse(Regex("""\bAlertDialog\(""").containsMatchIn(dialog), "and has no AlertDialog of its own")
        assertFalse(Regex("""\bTextButton\(""").containsMatchIn(dialog), "nor buttons of its own")
    }

    @Test
    fun theRepositoryIsWiredWithFileBackedLimitsAndTheTinderHoldOff() {
        val module = code(mainSources.single { it.name == "AppModule.kt" })
        assertTrue(Regex("""single<StatsLimitsStore>\s*\{\s*DataStoreStatsLimits\.open\(""").containsMatchIn(module), "the back-off survives a restart")
        assertTrue(Regex("""HejtoStatsClient\(""").containsMatchIn(module))
        assertTrue(Regex("""limits\s*=\s*get<StatsLimitsStore>\(\)""").containsMatchIn(module))
        assertTrue("tinderHoldOff(" in module, "no request during the deck's cooldown")
        assertFalse(mainSources.any { "MemoryStatsLimitsStore" in code(it) }, "a memory store would forget the back-off on restart")
    }
}
