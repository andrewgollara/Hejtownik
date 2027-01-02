package pl.hejtownik.android.trends

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrendsGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val rootDir = checkNotNull(appDir.parentFile?.parentFile)
    private val androidMain = File(appDir, "src/main/kotlin/pl/hejtownik/android")

    private fun read(path: String) = stripKotlinComments(File(rootDir, path).readText())

    private fun mainSources(): List<Pair<String, String>> =
        androidMain.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.relativeTo(androidMain).invariantSeparatorsPath to stripKotlinComments(it.readText()) }.toList()

    private val historyFile = "core/src/commonMain/kotlin/pl/hejtownik/core/livewatch/LiveHistory.kt"

    private fun fieldsOf(source: String, name: String): List<Pair<String, String>> {
        val header = source.substringAfter("data class $name(").substringBefore("\n) {").substringBefore(")\n")
        return Regex("""\bval\s+(\w+)\s*:\s*([\w<>?, ]+?)(?:\s*=[^,]*)?(?:,|$)""", RegexOption.MULTILINE).findAll(header).map { it.groupValues[1] to it.groupValues[2].trim() }.toList()
    }

    private val numeric = setOf("Int", "Long", "Int?", "Long?")

    private fun textCarriers(cell: List<Pair<String, String>>, snapshot: List<Pair<String, String>>): List<String> =
        cell.filter { (n, t) -> t !in numeric && n !in setOf("metric", "label") }.map { "HistoryCell.${it.first}" } +
            snapshot.filter { (_, t) -> t !in numeric && t != "List<HistoryCell>" }.map { "HistorySnapshot.${it.first}" }

    private fun writers(files: List<Pair<String, String>>): List<String> =
        files.filter { (_, t) -> Regex("""\bhistory\s*\.\s*(record|raise)\s*\(""").containsMatchIn(t) }.map { it.first }.sorted()

    private val historyWrite = Regex("""\bhistory\s*\.\s*(?:record|raise)\s*\(""")

    private fun historyCalls(source: String): List<List<String>> = historyWrite.findAll(source).map { call ->
        val args = ArrayList<String>()
        var depth = 1
        var quote: Char? = null
        val current = StringBuilder()
        var i = call.range.last + 1
        while (i < source.length && depth > 0) {
            val c = source[i]
            when {
                quote != null -> {
                    current.append(c)
                    if (c == '\\' && i + 1 < source.length) current.append(source[++i]) else if (c == quote) quote = null
                }
                c == '"' || c == '\'' -> {
                    quote = c
                    current.append(c)
                }
                c == '(' || c == '[' || c == '{' -> {
                    depth++
                    current.append(c)
                }
                c == ')' || c == ']' || c == '}' -> {
                    depth--
                    if (depth > 0) current.append(c)
                }
                c == ',' && depth == 1 -> {
                    args += current.toString().trim()
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        if (current.isNotBlank()) args += current.toString().trim()
        args
    }.toList()

    private val labelArgument = Regex("""^label\s*=\s*(.+)$""", RegexOption.DOT_MATCHES_ALL)

    private fun labelledWrites(files: List<Pair<String, String>>): List<String> =
        files.filter { (_, t) -> historyCalls(t).any { args -> args.any { labelArgument.matches(it) } } }.map { it.first }.sorted()

    private fun labelArguments(source: String): List<String> =
        historyCalls(source).flatMap { args -> args.mapNotNull { labelArgument.matchEntire(it)?.groupValues?.get(1)?.trim() } }

    private fun naming(files: List<Pair<String, String>>, pattern: String): List<String> =
        files.filter { (_, t) -> Regex(pattern).containsMatchIn(t) }.map { it.first }.sorted()

    private val network = """\bio\.ktor\b|\bokhttp3\b|\bHejtoApi\b|\bHttpMethod\b|\bModerationWrites\b|Repository\b|\bLog\.[a-z]\(|\bprintln\(|\.log\("""

    @Test
    fun theStoredCellsHoldNumbersAndTheMetricAndLabelNamesOnly() {
        val source = read(historyFile)
        val cell = fieldsOf(source, "HistoryCell")
        val snapshot = fieldsOf(source, "HistorySnapshot")
        assertEquals(listOf("metric", "label", "bucket", "value", "observed"), cell.map { it.first })
        assertEquals(listOf("fine", "hourly", "since", "version", "coarse"), snapshot.map { it.first })
        assertEquals(emptyList<String>(), textCarriers(cell, snapshot))
        val metrics = source.substringAfter("enum class HistoryMetric(").substringBefore("companion object")
        assertEquals(
            listOf("pending_reports", "bot_pending", "posts", "comments", "watch_hits", "decisions", "community_posts", "tag_posts"),
            Regex("""\w+\("(\w+)",""").findAll(metrics).map { it.groupValues[1] }.toList(),
            "a new metric is a deliberate change of what the phone keeps",
        )
    }

    @Test
    fun onlyTheRecorderWritesTheHistoryAndOnlyItsPlaceNamesCarryALabel() {
        val files = mainSources()
        assertEquals(listOf("commandcenter/PulseRecorder.kt"), writers(files))

        assertEquals(listOf("commandcenter/PulseRecorder.kt"), labelledWrites(files))
        assertEquals(listOf("community", "community", "tag", "tag"), labelArguments(files.first { it.first == "commandcenter/PulseRecorder.kt" }.second).sorted())
    }

    @Test
    fun theVaultAndTheForgetterNameNoNetworkRepositoryOrLog() {
        val files = mainSources().filter { it.first.startsWith("trends/") || it.first == "commandcenter/HistoryVault.kt" }
        assertEquals(3, files.size, "the scan must find the vault, the forgetter and the interface: ${files.map { it.first }}")
        assertEquals(emptyList<String>(), naming(files, network))
    }

    @Test
    fun onlyTheVaultNamesTheSecretStoreAndOnlyUnderItsOneKey() {
        val files = mainSources()
        assertEquals(listOf("trends/SecretHistoryVault.kt"), naming(files.filter { it.first.startsWith("trends/") || it.first.startsWith("commandcenter/") }, """\bSecretStore\b"""))
        val vault = files.first { it.first == "trends/SecretHistoryVault.kt" }.second
        assertEquals(emptyList<String>(), unkeyedAccess(vault))
        assertEquals("history", Regex("""const val KEY = "([^"]+)"""").find(vault)!!.groupValues[1])
        assertEquals("commandcenter.history", Regex("""const val LEGACY_KEY = "([^"]+)"""").find(vault)!!.groupValues[1], "the key of the copy that lived in the secrets file, only ever deleted")
        assertEquals(emptyList<String>(), Regex("""\b(legacy|old)\??\.write\(""").findAll(vault).map { it.value }.toList(), "the secrets file never gets the history again")
    }

    private fun unkeyedAccess(vault: String): List<String> =
        Regex("""\b(?:secrets|legacy|old)\??\.(read|write|remove)\(([^)]*)\)""").findAll(vault)
            .filterNot { it.groupValues[2].trim().let { arg -> arg.startsWith("KEY") || arg.startsWith("LEGACY_KEY") } }.map { it.value }.toList()

    @Test
    fun theHistoryIsDeletedByTheThreeCallersOnly() {
        val files = mainSources()
        assertEquals(listOf("trends/HistoryForgetter.kt"), naming(files, """\.endAccount\("""))
        assertEquals(listOf("trends/SecretHistoryVault.kt"), naming(files, """\bwipe\(\)"""))
        assertEquals(listOf("settings/SettingsViewModel.kt"), naming(files, """\.erase\("""))
        val module = files.first { it.first == "di/AppModule.kt" }.second
        assertTrue("HistoryForgetter(" in module)
        val app = files.first { it.first == "HejtownikApp.kt" }.second
        assertTrue(Regex("""koin\.get<HistoryForgetter>\(\)\.start\(\)""").containsMatchIn(app), "HejtownikApp must start the HistoryForgetter")
    }

    @Test
    fun clearingTouchesTheHistoryAndNothingElse() {
        val vault = mainSources().first { it.first == "trends/SecretHistoryVault.kt" }.second
        val wipe = vault.substringAfter("suspend fun wipe()").substringBefore("suspend fun endAccount()")
        assertEquals(listOf("removeAll()"), Regex("""\b(?:secrets|legacy|removeAll)\??\.?\w*\([^)]*\)""").findAll(wipe).map { it.value }.toList())
        val removeAll = vault.substringAfter("suspend fun removeAll()").substringBefore("\n    }\n")
        assertEquals(listOf("secrets.remove(KEY)", "legacy?.remove(LEGACY_KEY)"), Regex("""\b(?:secrets|legacy)\??\.\w+\([^)]*\)""").findAll(removeAll).map { it.value }.toList())
        val model = mainSources().first { it.first == "settings/SettingsViewModel.kt" }.second
        val clear = model.substringAfter("fun clearCommandCenterData()").substringBefore("\n    }\n")
        assertEquals(listOf("eraser.erase()"), Regex("""\w+\.erase\(\)""").findAll(clear).map { it.value }.toList())
    }

    @Test
    fun theDemoHasNoVaultAndNothingIsStored() {
        val demo = mainSources().filter { it.first.startsWith("commandcenter/demo/") || it.first.startsWith("ui/commandcenter/demo/") }
        assertTrue(demo.size >= 5)
        assertEquals(emptyList<String>(), naming(demo, """\bvault\b|\bHistoryVault\b|\bSecretHistoryVault\b|\bSecretStore\b|\bsave\("""))
    }

    @Test
    fun mutationsAreCaught() {
        val ok = "data class HistoryCell(val metric: String, val label: String? = null, val bucket: Long, val value: Int, val observed: Int? = null)\n)\n"
        assertEquals(listOf("metric", "label", "bucket", "value", "observed"), fieldsOf(ok, "HistoryCell").map { it.first })
        val snapshot = listOf("fine" to "List<HistoryCell>", "since" to "Long?")
        val withText = fieldsOf("data class HistoryCell(val metric: String, val label: String? = null, val bucket: Long, val value: Int, val title: String)\n)\n", "HistoryCell")
        assertEquals(listOf("HistoryCell.title"), textCarriers(withText, snapshot))
        assertEquals(listOf("HistorySnapshot.note"), textCarriers(fieldsOf(ok, "HistoryCell"), snapshot + ("note" to "String")))
        assertEquals(emptyList<String>(), textCarriers(fieldsOf(ok, "HistoryCell"), snapshot))
        assertEquals(listOf("A.kt"), writers(listOf("A.kt" to "history.record(HistoryMetric.Posts, 1)", "B.kt" to "other.record(x)")))
        assertEquals(listOf("A.kt"), labelledWrites(listOf("A.kt" to "history.record(HistoryMetric.TagPosts, 1, label = item.title)")))
        assertEquals(listOf("item.author"), labelArguments("history.record(HistoryMetric.TagPosts, 1, label = item.author, at = t)"))
        assertEquals(listOf("tag"), labelArguments("history.raise(HistoryMetric.TagPosts, count, at, label = tag)"))

        assertEquals(listOf("item.author"), labelArguments("history.record(HistoryMetric.TagPosts, count(items.size), label = item.author)"))
        assertEquals(listOf("author(item)"), labelArguments("history.record(HistoryMetric.TagPosts, 1, at = clock.now(), label = author(item))"))
        assertEquals(listOf("A.kt"), labelledWrites(listOf("A.kt" to "history.record(HistoryMetric.TagPosts, maxOf(a(1), b(2)), at = clock.now(), label = item.title)")))
        assertEquals(listOf("A.kt"), labelledWrites(listOf("A.kt" to "history.raise(\n HistoryMetric.TagPosts,\n sum(listOf(1, 2)),\n label = x,\n)")))
        assertEquals(listOf("tag"), labelArguments("history.record(HistoryMetric.TagPosts, 1, label = tag) ; other.record(a, label = z)"))
        assertEquals(emptyList<String>(), labelledWrites(listOf("A.kt" to "history.record(HistoryMetric.Posts, f(\"label = x\"), at = t)")))
        assertEquals(emptyList<String>(), labelledWrites(listOf("A.kt" to "history.record(HistoryMetric.Posts, 1, at = t)")))
        assertEquals(listOf("A.kt"), naming(listOf("A.kt" to "val x: HejtoApi"), network))
        assertEquals(listOf("A.kt"), naming(listOf("A.kt" to "Log.d(\"x\", y)"), network))
        assertEquals(listOf("secrets.write(\"other\", text)"), unkeyedAccess("secrets.write(\"other\", text)\nsecrets.read(KEY)"))
    }
}
