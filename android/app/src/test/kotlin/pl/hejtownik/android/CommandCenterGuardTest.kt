package pl.hejtownik.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommandCenterGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val rootDir = checkNotNull(appDir.parentFile?.parentFile)

    private fun sources(dir: File, only: String? = null): List<Pair<String, String>> {
        check(dir.isDirectory) { "missing $dir" }
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" && (only == null || it.name == only) }
            .map { it.name to stripKotlinComments(it.readText()) }.toList()
    }

    private val androidMain = File(appDir, "src/main/kotlin/pl/hejtownik/android")
    private val appPackages = sources(File(androidMain, "commandcenter")) + sources(File(androidMain, "ui/commandcenter")) +
        sources(File(androidMain, "ui/settings"), only = "CommandCenterGroup.kt")
    private val corePackages = sources(File(rootDir, "core/src/commonMain/kotlin/pl/hejtownik/core/livewatch"))

    private val appAllowed = listOf(
        Regex("""androidx\..*"""),
        Regex("""kotlin\..*"""),
        Regex("""kotlinx\..*"""),
        Regex("""java\.(time|util)\..*"""),
        Regex("""org\.koin\.compose\.viewmodel\.koinViewModel"""),
        Regex("""pl\.hejtownik\.android\.R"""),
        Regex("""pl\.hejtownik\.android\.(ui\.)?commandcenter(\..*)?"""),
        Regex("""pl\.hejtownik\.android\.account\.ViewerStore"""),
        Regex("""pl\.hejtownik\.android\.settings\..*"""),
        Regex("""pl\.hejtownik\.android\.interact\.(SnackbarController|SnackbarMessage|SnackbarText)"""),
        Regex("""pl\.hejtownik\.android\.ui\.(SecureWindowWhile|ShellSnackbarHost)"""),
        Regex("""pl\.hejtownik\.android\.ui\.common\.LoadingPanel"""),
        Regex("""pl\.hejtownik\.android\.ui\.moderation\.(reasonLabelRes|reportCountText|typeLabelRes)"""),
        Regex("""pl\.hejtownik\.core\.CoreLogger"""),
        Regex("""pl\.hejtownik\.core\.livewatch(\..*)?"""),
        Regex("""pl\.hejtownik\.core\.model(\..*)?"""),
        Regex("""pl\.hejtownik\.core\.watch\.(ContentKind|EntryKind|IgnoredAuthor|IgnoredPost|MatchMode|Snippet|WatchEntry|WatchIntent|WatchList|WatchMatcher|WatchSeverity|foldForWatch)"""),
        Regex("""pl\.hejtownik\.designsystem(\..*)?"""),
    )

    private val coreAllowed = listOf(
        Regex("""kotlin\..*"""),
        Regex("""kotlinx\..*"""),
        Regex("""pl\.hejtownik\.core\.CoreLogger"""),
        Regex("""pl\.hejtownik\.core\.livewatch(\..*)?"""),
        Regex("""pl\.hejtownik\.core\.model(\..*)?"""),
        Regex("""pl\.hejtownik\.core\.api\.(ApiError|ApiResult|AuthMode|HejtoApi)"""),
        Regex("""pl\.hejtownik\.core\.watch\.(ContentKind|EntryKind|MatchMode|Obfuscation|Snippet|WatchContent|WatchEntry|WatchIntent|WatchList|WatchMatch|WatchMatcher|WatchLimits|WatchScope|WatchSeverity|WatchStarterSet|toMatch)"""),
    )

    private val importLine = Regex("""^\s*import\s+([A-Za-z0-9_.]+(?:\.\*)?)(?:\s+as\s+\w+)?\s*$""")
    private val writtenOutInFull = Regex("""\b(?:pl|io|okhttp3|org|android|com|java|javax|net)\.(?:[A-Za-z_][A-Za-z0-9_]*\.)+[A-Za-z_][A-Za-z0-9_]*""")

    private fun isAllowed(name: String, allowed: List<Regex>): Boolean {
        if (name.endsWith(".*")) return allowed.any { it.matches(name.removeSuffix("*") + "Any") }
        val parts = name.split('.')
        return (parts.size downTo 1).any { n -> allowed.any { it.matches(parts.take(n).joinToString(".")) } }
    }

    private fun outsideTheAllowlist(files: List<Pair<String, String>>, allowed: List<Regex>): List<String> =
        files.flatMap { (file, text) ->
            val names = mutableListOf<String>()
            for (line in text.lines()) {
                val trimmed = line.trimStart()
                if (trimmed.startsWith("package ")) continue
                val imported = importLine.matchEntire(line)?.groupValues?.get(1)
                if (imported != null) names += imported else writtenOutInFull.findAll(line).forEach { names += it.value }
            }
            names.filterNot { isAllowed(it, allowed) }.map { "$file: $it" }
        }.distinct().sorted()

    private fun sendsAWrite(files: List<Pair<String, String>>): List<String> =
        files.filter { (_, t) -> Regex("""HttpMethod\.(Post|Put|Patch|Delete)|\b(callNoContent|callForReply|upload)\s*\(""").containsMatchIn(t) }.map { it.first }.sorted()

    private fun logsSomething(files: List<Pair<String, String>>): List<String> =
        files.filter { (_, t) -> Regex("""\bLog\.[a-z]\(|\bprintln\(|\bprintStackTrace\(|\.log\(""").containsMatchIn(t) }.map { it.first }.sorted()

    @Test
    fun theCommandCenterNamesNothingOutsideItsAllowlist() {
        assertTrue(appPackages.size >= 9, "the scan must find the command center's files: ${appPackages.map { it.first }}")
        assertTrue(appPackages.any { it.first == "CommandCenterGroup.kt" }, "the settings group is part of the scan")
        assertEquals(emptyList<String>(), outsideTheAllowlist(appPackages, appAllowed))
        assertTrue(corePackages.size >= 10, "the scan must find core's live watch")
        assertEquals(emptyList<String>(), outsideTheAllowlist(corePackages, coreAllowed))
    }

    @Test
    fun nothingButReadsIsSent() {
        assertEquals(emptyList<String>(), sendsAWrite(appPackages))
        assertEquals(emptyList<String>(), sendsAWrite(corePackages))
    }

    @Test
    fun noLogCallCarriesAnythingFromThePanel() {
        assertEquals(emptyList<String>(), logsSomething(appPackages))
    }

    @Test
    fun theRenewalOfASessionIsTheSharedAccountRefreshAndNothingElse() {



        val module = stripKotlinComments(File(androidMain, "di/AppModule.kt").readText())
        val block = module.substringAfter("single<CommandCenterSessions>").substringBefore("viewModel { CommandCenterViewModel")
        assertTrue("refreshSession = { refresher.refresh() }" in block, "the renewal is the shared refresher")
        assertTrue("onBaseForbidden = { viewerStore.revokeModerator() }" in block, "a 403 on the base read only hides the moderator mode")
        assertTrue("logout" !in block.lowercase() && "signOut" !in block, "the command center wiring never logs out")
    }

    @Test
    fun theRulesBiteOnBrokenSources() {
        fun app(vararg lines: String) = listOf("A.kt" to stripKotlinComments("package pl.hejtownik.android.commandcenter\n" + lines.joinToString("\n") + "\nclass A"))
        assertEquals(emptyList<String>(), outsideTheAllowlist(app("import pl.hejtownik.core.livewatch.LiveFeed", "import pl.hejtownik.core.model.ModeratorLevel", "import androidx.compose.runtime.Composable"), appAllowed))
        assertEquals(emptyList<String>(), outsideTheAllowlist(app("import pl.hejtownik.android.account.ViewerStore", "import pl.hejtownik.android.settings.LocalSettingsStore", "import pl.hejtownik.designsystem.component.HejtoStatTile"), appAllowed))
        assertEquals(emptyList<String>(), outsideTheAllowlist(app("val x = pl.hejtownik.core.livewatch.LiveProfile.Zwykly"), appAllowed))
        val broken = mapOf(
            "a repository that writes" to "import pl.hejtownik.core.post.PostRepository",
            "a message repository" to "import pl.hejtownik.core.message.MessageRepository",
            "a moderation write interface" to "import pl.hejtownik.core.moderation.ModerationWrites",
            "the API client" to "import pl.hejtownik.core.api.HejtoApi",
            "a Ktor client" to "import io.ktor.client.request.post",
            "OkHttp" to "import okhttp3.OkHttpClient",
            "an app-side moderation flow" to "import pl.hejtownik.android.moderation.ModerationFlow",
            "a wildcard over a package that writes" to "import pl.hejtownik.core.moderation.*",
            "a name written out in full" to "val w: pl.hejtownik.core.moderation.ModerationWrites? = null",
            "the network package" to "import java.net.HttpURLConnection",
            "a sibling feature" to "import pl.hejtownik.android.useractions.BlockedUsersStore",
            "a moderation screen" to "import pl.hejtownik.android.ui.moderation.ContentModerationSheet",
            "the moderation flow host" to "import pl.hejtownik.android.ui.moderation.ModerationFlowHost",
            "the watch runtime" to "import pl.hejtownik.android.watch.WatchRuntime",
            "the watch store" to "import pl.hejtownik.android.watch.WatchListStore",
            "the secret store" to "import pl.hejtownik.core.auth.SecretStore",
            "the watch codec" to "import pl.hejtownik.core.watch.WatchListCodec",
            "the watch editor model" to "import pl.hejtownik.android.watch.EntryDraft",
        )
        assertEquals(emptyList<String>(), outsideTheAllowlist(app("import pl.hejtownik.android.ui.moderation.reasonLabelRes", "import pl.hejtownik.android.ui.moderation.typeLabelRes"), appAllowed), "the pure label mappers of the queue are allowed")
        for ((what, line) in broken) assertTrue(outsideTheAllowlist(app(line), appAllowed).isNotEmpty(), "the allowlist must refuse $what")
        assertTrue(outsideTheAllowlist(listOf("C.kt" to "import pl.hejtownik.core.moderation.ModerationWrites"), coreAllowed).isNotEmpty(), "core's live watch refuses it too")
        assertTrue(outsideTheAllowlist(listOf("C.kt" to "import pl.hejtownik.core.api.HttpMethod"), coreAllowed).isNotEmpty(), "and the rest of the api package")
        assertTrue(outsideTheAllowlist(listOf("C.kt" to "import pl.hejtownik.core.watch.WatchListCodec"), coreAllowed).isNotEmpty(), "and the codec and the rest of the watch package")
        assertTrue(outsideTheAllowlist(listOf("C.kt" to "import pl.hejtownik.core.auth.SecretStore"), coreAllowed).isNotEmpty(), "and any store")
        assertEquals(emptyList<String>(), outsideTheAllowlist(listOf("C.kt" to "import pl.hejtownik.core.watch.WatchMatcher\nimport pl.hejtownik.core.watch.toMatch"), coreAllowed), "the matcher is what the hits need")
        assertEquals(listOf("B.kt"), sendsAWrite(listOf("B.kt" to "api.call(HttpMethod.Post, path)")))
        assertEquals(listOf("B.kt"), sendsAWrite(listOf("B.kt" to "callNoContent(method, path)")))
        assertEquals(emptyList<String>(), sendsAWrite(listOf("B.kt" to "api.get(path, query)")))
        assertEquals(listOf("C.kt"), logsSomething(listOf("C.kt" to "Log.d(\"x\", item.title)")))
        assertEquals(listOf("C.kt"), logsSomething(listOf("C.kt" to "logger.log(\"x \$name\")")))
    }

    private fun linkBuilders(files: List<Pair<String, String>>): List<String> =
        files.filter { (_, t) -> Regex("""\bCommandCenterLinks\(""").containsMatchIn(t) }.map { it.first }.sorted()

    private val allowedLinkBuilders = listOf(
        "ui/commandcenter/CommandCenterLinks.kt",
        "ui/commandcenter/demo/CommandCenterDemoScreen.kt",
        "ui/moderation/CommandCenterRoute.kt",
    )

    @Test
    fun onlyTheRouteAdapterConnectsThePanelToTheExistingModerationSheet() {
        val withPaths = androidMain.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(androidMain).invariantSeparatorsPath to stripKotlinComments(it.readText()) }.toList()
        assertEquals(allowedLinkBuilders, linkBuilders(withPaths), "only the adapter and the demo's inert links build the panel's links")
        assertEquals(allowedLinkBuilders.plus("ui/other/Sneaky.kt").sorted(), linkBuilders(withPaths + ("ui/other/Sneaky.kt" to "val l = CommandCenterLinks(moderate = {})")), "a fourth builder is caught")
        val all = sources(androidMain)
        fun filesWith(pattern: String) = all.filter { (_, t) -> Regex(pattern).containsMatchIn(t) }.map { it.first }.sorted()
        val opensTheSheet = filesWith("""\b(ContentModerationSheet|ModerationFlowHost)\(""").toSet()
        val hostsThePanel = filesWith("""\bCommandCenterScreen\(""").toSet()
        assertEquals(setOf("CommandCenterRoute.kt"), opensTheSheet intersect hostsThePanel, "the sheet and the panel meet in the adapter only")
    }
}
