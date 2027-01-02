package pl.hejtownik.android.commandcenter.demo

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommandCenterDemoGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val rootDir = checkNotNull(appDir.parentFile?.parentFile)

    private fun sources(dir: File): List<Pair<String, String>> {
        check(dir.isDirectory) { "missing $dir" }
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.name to stripKotlinComments(it.readText()) }.toList()
    }

    private val demoFiles = sources(File(rootDir, "core/src/commonMain/kotlin/pl/hejtownik/core/livewatch/demo")) +
        sources(File(appDir, "src/main/kotlin/pl/hejtownik/android/commandcenter/demo")) +
        sources(File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/commandcenter/demo"))

    private val realFiles = sources(File(appDir, "src/main/kotlin/pl/hejtownik/android/commandcenter")).filter { "demo" !in it.first.lowercase() } +
        sources(File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/commandcenter")).filter { "demo" !in it.first.lowercase() }

    private val allowed = listOf(
        Regex("""androidx\.(compose|lifecycle)\..*"""),
        Regex("""kotlin\..*"""),
        Regex("""kotlinx\.coroutines\..*"""),
        Regex("""org\.koin\.compose\.viewmodel\.koinViewModel"""),
        Regex("""pl\.hejtownik\.android\.R"""),
        Regex("""pl\.hejtownik\.android\.commandcenter\.(CommandCenterNotice|CommandCenterScreenState|CommandCenterSession|ExceptionOutcome|LiveWidgets|PanelMarkActions|PanelMarks|PulseLimits|StaffAccess|WatchActions|WatchChange|WatchControls|WatchListState|hitsWatch)"""),
        Regex("""pl\.hejtownik\.android\.commandcenter\.demo\..*"""),
        Regex("""pl\.hejtownik\.android\.ui\.(SecureWindowWhile|ShellSnackbarHost)"""),
        Regex("""pl\.hejtownik\.android\.ui\.commandcenter\.(CommandCenterActions|CommandCenterContent|CommandCenterLinks|ActionLogRowUi|ActionLogSheet)"""),
        Regex("""pl\.hejtownik\.android\.ui\.commandcenter\.demo\..*"""),
        Regex("""pl\.hejtownik\.core\.livewatch\.[A-Z]\w*"""),
        Regex("""pl\.hejtownik\.core\.livewatch\.demo\..*"""),
        Regex("""pl\.hejtownik\.core\.livewatch\.source\.(?!HejtoLiveFetcher$|LiveReads$)[A-Z]\w*"""),
        Regex("""pl\.hejtownik\.core\.watch\.(ContentKind|EntryKind|IgnoredAuthor|IgnoredPost|MatchMode|Obfuscation|WatchEntry|WatchIntent|WatchList|WatchMatcher|WatchScope|WatchSeverity|WatchStarterSet|foldForWatch)"""),
        Regex("""pl\.hejtownik\.core\.model\.ModeratorLevel"""),
        Regex("""pl\.hejtownik\.designsystem\..*"""),
    )

    private val importLine = Regex("""^\s*import\s+([A-Za-z0-9_.]+(?:\.\*)?)(?:\s+as\s+\w+)?\s*$""")
    private val writtenOutInFull = Regex("""\b(?:pl|io|okhttp3|org|android|com|java|javax|net)\.(?:[A-Za-z_][A-Za-z0-9_]*\.)+[A-Za-z_][A-Za-z0-9_]*""")

    private fun outsideTheAllowlist(files: List<Pair<String, String>>): List<String> = files.flatMap { (file, text) ->
        val names = mutableListOf<String>()
        for (line in text.lines()) {
            if (line.trimStart().startsWith("package ")) continue
            val imported = importLine.matchEntire(line)?.groupValues?.get(1)
            if (imported != null) names += imported else writtenOutInFull.findAll(line).forEach { names += it.value }
        }
        names.filterNot { name -> allowed.any { it.matches(name) } }.map { "$file: $it" }
    }.distinct().sorted()

    private val sends = Regex("""HttpMethod\.|\b(callNoContent|callForReply|upload)\s*\(|\bLog\.[a-z]\(|\bprintln\(|\.log\(""")

    private fun sendingOrLogging(files: List<Pair<String, String>>) = files.filter { (_, t) -> sends.containsMatchIn(t) }.map { it.first }.sorted()

    private fun sheetSignature(text: String) = Regex("""fun DemoActionSheet\((.*?)\)\s*\{""").find(text)?.groupValues?.get(1)

    private fun inertLinkViolations(text: String): List<String> {
        val start = text.indexOf("CommandCenterLinks(")
        if (start < 0) return listOf("no CommandCenterLinks call")
        var depth = 0
        var i = start + "CommandCenterLinks".length
        val args = mutableListOf<String>()
        var from = i + 1
        while (i < text.length) {
            when (text[i]) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> { depth--; if (depth == 0) { args += text.substring(from, i); break } }
                ',' -> if (depth == 1) { args += text.substring(from, i); from = i + 1 }
            }
            i++
        }
        val named = args.map { it.trim() }.filter { it.isNotEmpty() }.associate { it.substringBefore("=").trim() to it.substringAfter("=").trim() }
        val problems = mutableListOf<String>()
        val expected = setOf("openReportGroup", "openAllReports", "openPost", "openComment", "openCommunity", "openTag", "openProfile", "canModerate", "moderate")
        if (named.keys != expected) problems += "parameters ${named.keys} instead of $expected"
        val inert = Regex("""showExample|\{\s*(?:[\w, ]*->)?\s*showExample\(\)\s*\}""")
        for ((name, value) in named) {
            if (name == "canModerate") {
                if (value != "{ true }" && value != "{ false }") problems += "canModerate is $value"
            } else if (!inert.matches(value)) {
                problems += "$name is $value"
            }
        }
        return problems
    }

    private val knowsTheDemo = Regex("""\bDemoLiveFetcher\b|\bDemoRuns?\b|\bSyntheticDemoRuns\b|\bbuildDemoRun\b|\bCommandCenterDemo\w*|\bDemoTime\b""")

    private fun knowingTheDemo(files: List<Pair<String, String>>) = files.filter { (_, t) -> knowsTheDemo.containsMatchIn(t) }.map { it.first }.sorted()

    @Test
    fun theDemoNamesNoNetworkAccountOrRepositoryType() {
        assertTrue(demoFiles.size >= 8, "the scan must find the demo's files, found ${demoFiles.map { it.first }}")
        assertEquals(emptyList<String>(), outsideTheAllowlist(demoFiles))
    }

    @Test
    fun theRealPanelAndItsSessionsNameNothingOfTheDemo() {
        assertTrue(realFiles.size >= 8)
        assertEquals(emptyList<String>(), knowingTheDemo(realFiles))
    }

    @Test
    fun theRealSessionsBindingInTheAppModuleIsNotTheDemos() {
        val module = File(appDir, "src/main/kotlin/pl/hejtownik/android/di/AppModule.kt").readText()
        val start = module.indexOf("single<CommandCenterSessions>")
        check(start >= 0) { "the real sessions binding moved" }
        val block = module.substring(start, module.indexOf("viewModel { CommandCenterViewModel", start))
        assertEquals(false, knowsTheDemo.containsMatchIn(block), "the real binding must not mention the demo")
        val demoBinding = module.substring(module.indexOf("single<DemoRuns>"), module.indexOf("viewModel { ReportsViewModel"))
        assertEquals(
            "single<DemoRuns> { SyntheticDemoRuns() }\n    viewModel { CommandCenterDemoViewModel(runs = get()) }",
            demoBinding.trim(),
            "the demo binding takes nothing from the app graph but its own runs",
        )
    }

    @Test
    fun theDemoCannotReachTheRealCommandCenterRouteOrTheModerationViewModel() {
        val everything = demoFiles.joinToString("\n") { it.second }
        for (name in listOf("CommandCenterRoute", "ContentModerationViewModel", "ContentModerationSheet", "ModerationFlowHost")) {
            assertEquals(false, Regex("""\b$name\b""").containsMatchIn(everything), "the demo must not name $name")
        }
    }

    @Test
    fun everyLinkOfTheDemoOnlyOpensTheExampleSheet() {
        val screen = demoFiles.first { it.first == "CommandCenterDemoScreen.kt" }.second
        assertEquals(1, Regex("""\bCommandCenterLinks\(""").findAll(demoFiles.joinToString("\n") { it.second }).count(), "the demo builds its links in one place")
        assertEquals(emptyList<String>(), inertLinkViolations(screen.substring(screen.indexOf("fun demoLinks"))))
    }

    @Test
    fun theDemoSendsNothingAndLogsNothing() {
        assertEquals(emptyList<String>(), sendingOrLogging(demoFiles))
    }

    @Test
    fun theExampleActionSheetCanCallNothingButItsOwnClose() {
        val sheet = demoFiles.first { it.first == "DemoParts.kt" }.second
        assertEquals("onClose: () -> Unit", sheetSignature(sheet))
    }

    @Test
    fun mutationsAreCaught() {
        fun refused(line: String) = outsideTheAllowlist(listOf("A.kt" to line)).isNotEmpty()
        val broken = mapOf(
            "the API client" to "import pl.hejtownik.core.api.HejtoApi",
            "a Ktor client" to "import io.ktor.client.HttpClient",
            "OkHttp" to "import okhttp3.OkHttpClient",
            "the live reads" to "import pl.hejtownik.core.livewatch.source.LiveReads",
            "the real fetcher" to "import pl.hejtownik.core.livewatch.source.HejtoLiveFetcher",
            "a moderation write" to "import pl.hejtownik.core.moderation.HejtoModerationWrites",
            "the real route" to "import pl.hejtownik.android.ui.moderation.CommandCenterRoute",
            "the moderation view model" to "import pl.hejtownik.android.moderation.ContentModerationViewModel",
            "the real sessions" to "import pl.hejtownik.android.commandcenter.CommandCenterSessions",
            "the real screen" to "import pl.hejtownik.android.ui.commandcenter.CommandCenterScreen",
            "the account store" to "import pl.hejtownik.android.account.ViewerStore",
            "settings" to "import pl.hejtownik.android.settings.LocalSettingsStore",
            "a Context" to "import android.content.Context",
            "shared preferences" to "import android.content.SharedPreferences",
            "a data store" to "import androidx.datastore.preferences.core.Preferences",
            "a file" to "import java.io.File",
            "a network class" to "import java.net.URL",
            "an Intent written out in full" to "val i = android.content.Intent(action)",
            "a wildcard over the app" to "import pl.hejtownik.android.account.*",
            "an injected dependency" to "import org.koin.core.component.inject",
            "the watch runtime" to "import pl.hejtownik.android.watch.WatchRuntime",
            "the runtime controls" to "import pl.hejtownik.android.watch.RuntimeWatchControls",
            "the watch store" to "import pl.hejtownik.android.watch.WatchListStore",
            "the secret store" to "import pl.hejtownik.core.auth.SecretStore",
            "the watch codec" to "import pl.hejtownik.core.watch.WatchListCodec",
            "the watch editor model" to "import pl.hejtownik.android.watch.EntryDraft",
        )
        for ((what, line) in broken) assertTrue(refused(line), "the allowlist must refuse $what")
        for (line in listOf("import pl.hejtownik.core.livewatch.LiveFetcher", "import pl.hejtownik.core.livewatch.source.LiveFeed", "import androidx.compose.material3.Text", "import pl.hejtownik.android.R", "import pl.hejtownik.android.ui.commandcenter.CommandCenterContent", "import pl.hejtownik.core.watch.WatchStarterSet", "import pl.hejtownik.android.commandcenter.WatchControls")) {
            assertEquals(false, refused(line), "the allowlist must accept: $line")
        }
        assertEquals(listOf("B.kt"), knowingTheDemo(listOf("B.kt" to "val f = DemoLiveFetcher(clock, feed)")))
        assertEquals(listOf("B.kt"), knowingTheDemo(listOf("B.kt" to "CommandCenterDemoScreen(onBack)")))
        assertEquals(emptyList<String>(), knowingTheDemo(listOf("B.kt" to "class CommandCenterSession")))
        assertEquals(listOf("C.kt"), sendingOrLogging(listOf("C.kt" to "api.call(HttpMethod.Post, path)")))
        assertEquals(listOf("C.kt"), sendingOrLogging(listOf("C.kt" to "callNoContent(method, path)")))
        assertEquals(listOf("C.kt"), sendingOrLogging(listOf("C.kt" to "Log.d(\"x\", title)")))
        assertEquals(listOf("C.kt"), sendingOrLogging(listOf("C.kt" to "println(item)")))
        assertEquals(listOf("C.kt"), sendingOrLogging(listOf("C.kt" to "logger.log(\"x\")")))
        assertEquals(emptyList<String>(), sendingOrLogging(listOf("C.kt" to "val reads = clock.now()")))
        assertEquals("onClose: () -> Unit", sheetSignature("internal fun DemoActionSheet(onClose: () -> Unit) {"))
        assertEquals("onClose: () -> Unit, onConfirm: () -> Unit", sheetSignature("fun DemoActionSheet(onClose: () -> Unit, onConfirm: () -> Unit) {"))
        assertEquals("onClose: () -> Unit, moderate: (String) -> Unit", sheetSignature("fun DemoActionSheet(onClose: () -> Unit, moderate: (String) -> Unit) {"))
        val inertSample = "fun demoLinks(showExample: () -> Unit) = CommandCenterLinks(openReportGroup = { _, _ -> showExample() }, openAllReports = showExample, " +
            "openPost = { showExample() }, openComment = { _, _ -> showExample() }, openCommunity = { showExample() }, openTag = { showExample() }, openProfile = { showExample() }, canModerate = { true }, moderate = { showExample() })"
        assertEquals(emptyList<String>(), inertLinkViolations(inertSample))
        assertTrue(inertLinkViolations(inertSample.replace("openPost = { showExample() }", "openPost = { slug -> navigation.openPost(slug) }")).isNotEmpty(), "a link that does more")
        assertTrue(inertLinkViolations(inertSample.replace("moderate = { showExample() }", "moderate = { request -> showExample(); flow.open(request) }")).isNotEmpty(), "a link that also acts")
        assertTrue(inertLinkViolations(inertSample.replace(", moderate = { showExample() }", "")).isNotEmpty(), "a missing link falls back to the real default")
        assertTrue(inertLinkViolations(inertSample.replace("openTag = { showExample() }", "openTag = { name -> navigation.openTag(name) }")).isNotEmpty(), "a tag link that does more")
        assertTrue(inertLinkViolations(inertSample.replace("openProfile = { showExample() }", "openProfile = { name -> navigation.openProfile(name) }")).isNotEmpty(), "a profile link that does more")
        assertTrue(inertLinkViolations(inertSample.replace(", openProfile = { showExample() }", "")).isNotEmpty(), "a missing profile link falls back to the real default")
        assertTrue(inertLinkViolations(inertSample.replace("canModerate = { true }", "canModerate = { viewer.isModerator }")).isNotEmpty(), "canModerate reading the account")
        assertTrue(inertLinkViolations(inertSample.replace("CommandCenterLinks(", "Links(")).isNotEmpty(), "no call at all")
    }
}
