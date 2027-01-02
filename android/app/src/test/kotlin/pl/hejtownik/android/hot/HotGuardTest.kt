package pl.hejtownik.android.hot

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HotGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val rootDir = checkNotNull(appDir.parentFile?.parentFile)
    private val androidMain = File(appDir, "src/main/kotlin/pl/hejtownik/android")
    private val hotCore = File(rootDir, "core/src/commonMain/kotlin/pl/hejtownik/core/livewatch/hot")
    private val livewatch = File(rootDir, "core/src/commonMain/kotlin/pl/hejtownik/core/livewatch")

    private fun sourcesOf(dir: File): List<Pair<String, String>> =
        dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.relativeTo(dir).invariantSeparatorsPath to stripKotlinComments(it.readText()) }.toList()

    private val appFiles = sourcesOf(androidMain)
    private val hotFiles = sourcesOf(hotCore)
    private val livewatchFiles = sourcesOf(livewatch)
    private val coreFiles = sourcesOf(File(rootDir, "core/src/commonMain/kotlin"))

    private fun named(files: List<Pair<String, String>>, pattern: String): List<String> =
        files.filter { (_, t) -> Regex(pattern).containsMatchIn(t) }.map { it.first }.sorted()

    private fun looseNumbers(text: String): List<String> {
        val rules = Regex("""(?s)object \w+Rules \{.*?\n\}\n""").replace(text, "")
        return Regex("""(?<![\w.])(\d+\.\d+|\d+)(?![\w.])""").findAll(rules).map { it.value }.filterNot { it in setOf("0", "1", "2", "100", "0.0") }.toList()
    }

    private fun text(files: List<Pair<String, String>>, name: String) = files.first { it.first == name }.second

    @Test
    fun theThresholdsAreNamedConstantsAndTheLogicHoldsNoNumbersOfItsOwn() {
        assertEquals(setOf("HotThreads.kt", "HotSpots.kt", "StaffActivity.kt"), hotFiles.map { it.first }.toSet(), "a new hot file is a deliberate change: add it here")
        for ((name, source) in hotFiles) {
            assertEquals(emptyList<String>(), looseNumbers(source), name)
            assertTrue(Regex("""object \w+Rules \{""").containsMatchIn(source), "$name names its constants in a Rules object")
        }
        val threads = text(hotFiles, "HotThreads.kt")
        assertTrue("val WINDOW: Duration = 15.minutes" in threads && "const val MIN_COMMENTS: Int = 8" in threads && "const val MIN_AUTHORS: Int = 4" in threads)
        val spots = text(hotFiles, "HotSpots.kt")
        assertTrue("val WINDOW: Duration = 3.hours" in spots && "const val MIN_HOT: Int = 4" in spots && "val MIN_BASELINE: Duration = 2.hours" in spots)
    }

    @Test
    fun onlyTheStaffViewReadsWhoDecidedAndOnlyAfterTheLevelGate() {

        assertEquals(listOf("pl/hejtownik/core/livewatch/hot/StaffActivity.kt"), readersOfModerator(coreFiles))
        assertEquals(emptyList<String>(), readersOfModerator(appFiles))
        val staff = text(hotFiles, "StaffActivity.kt")
        assertEquals(emptyList<String>(), gateProblems(staff))
        assertEquals(1, callsOf(staff, "breakdown"), "one call of the builder")

        assertEquals(listOf("ui/commandcenter/StaffActivityWidget.kt"), named(appFiles, """\bStaffActivity\.view\("""))
        assertEquals(emptyList<String>(), named(coreFiles, """\bStaffActivity\.view\("""))
        assertEquals(listOf("ui/commandcenter/demo/CommandCenterDemoScreen.kt"), named(appFiles, """\bDemoStaffAccess\b"""))
    }

    private fun readersOfModerator(files: List<Pair<String, String>>): List<String> = named(files, """(?<!state)\.moderator\b""")

    private fun callsOf(source: String, name: String): Int = Regex("""(?<!fun )\b$name\(""").findAll(source).count()

    private fun gateProblems(staff: String): List<String> = buildList {
        if (!Regex("""val BREAKDOWN_MIN_LEVEL: ModeratorLevel = ModeratorLevel\.Admin\b""").containsMatchIn(staff)) add("the minimum level is not Admin")
        if (!Regex("""val allowed = level\.hasAtLeast\(StaffActivityRules\.BREAKDOWN_MIN_LEVEL\) && optIn""").containsMatchIn(staff)) add("the gate is not the level and the opt-in")
        if (!Regex("""if \(allowed\) breakdown\(inWindow\) else null""").containsMatchIn(staff)) add("the builder is not behind the gate")
    }

    @Test
    fun theWidgetDrawsTheBreakdownOnlyThroughTheAccessItIsHanded() {
        val widget = text(appFiles, "ui/commandcenter/StaffActivityWidget.kt")
        assertEquals(emptyList<String>(), widgetProblems(widget))
        val access = text(appFiles, "commandcenter/StaffAccess.kt")
        assertTrue(Regex("""val breakdownAllowed: Boolean get\(\) = level\.hasAtLeast\(StaffActivityRules\.BREAKDOWN_MIN_LEVEL\) && breakdownOptIn""").containsMatchIn(access))
        assertTrue("ModeratorLevel.Admin" !in widget, "the widget names no level of its own")

        assertEquals(
            listOf("commandcenter/CommandCenterViewModel.kt", "commandcenter/StaffAccess.kt", "ui/commandcenter/demo/CommandCenterDemoScreen.kt"),
            named(appFiles, """\bStaffAccess\("""),
        )
        val screen = text(appFiles, "ui/commandcenter/CommandCenterScreen.kt")
        assertTrue("viewModel.staffAccess" in screen && "ModeratorLevel" !in screen, "the real screen takes the access of the viewer from the view model")
    }

    private fun widgetProblems(widget: String): List<String> = buildList {
        if (!Regex("""staff\.breakdown\?\.takeIf \{ access\.breakdownAllowed \}""").containsMatchIn(widget)) add("the breakdown is not behind the access")
        if (callsOf(widget, "Breakdown") != 1) add("the breakdown is drawn from more than one place")
        if (!Regex("""StaffActivity\.view\(decisions\.items, now, access\.level, access\.breakdownOptIn\)""").containsMatchIn(widget)) add("the view is not built with the access")
    }

    @Test
    fun theBreakdownDefaultsToOffAndItsSwitchIsAnAdminsRow() {
        val settings = text(appFiles, "settings/LocalSettings.kt")
        assertTrue(Regex("""val staffBreakdown: Boolean = false""").containsMatchIn(settings))
        val group = text(appFiles, "ui/settings/CommandCenterGroup.kt")
        assertTrue(Regex("""if \(admin\) StaffBreakdownRow\(""").containsMatchIn(group), "only an admin has the row")
        val model = text(appFiles, "settings/SettingsViewModel.kt")
        assertTrue("admin = level.hasAtLeast(StaffActivityRules.BREAKDOWN_MIN_LEVEL)" in model)
    }

    @Test
    fun noNameOfAModeratorIsPrintedStoredOrLogged() {
        val items = text(livewatchFiles, "source/LiveItems.kt")
        val decision = items.substringAfter("data class LiveDecision(").substringBefore("\n}\n")
        assertTrue("@Serializable" !in items.substringBefore("data class LiveDecision("), "a decision is not a stored type")
        assertEquals(emptyList<String>(), printsProblems(decision, listOf("moderator", "reason")))
        assertEquals(emptyList<String>(), printsProblems(text(hotFiles, "StaffActivity.kt").substringAfter("class ModeratorCount").substringBefore("\n}\n"), listOf("name")))

        val touching = (appFiles + coreFiles).filter { (_, t) -> namesTouched.containsMatchIn(t) }
        assertEquals(
            listOf("pl/hejtownik/core/livewatch/hot/StaffActivity.kt", "ui/commandcenter/StaffActivityWidget.kt"),
            touching.map { it.first }.sorted(),
            "a new file that reads or draws the names of moderators is a deliberate change: add it here",
        )
        assertEquals(emptyList<String>(), named(touching, loggingOrStoring))
    }

    private val namesTouched = Regex("""(?<!state)\.moderator\b|\bModeratorCount\b|\.breakdown\b""")
    private val loggingOrStoring = """\bLog\.[a-z]\(|\bprintln\(|\.log\(|\blogger\b|\bCoreLogger\b|\bSecretStore\b|\bDataStore\b|\bwrite\(|\bsaveText\("""

    private fun printsProblems(source: String, fields: List<String>): List<String> {
        if ("override fun toString()" !in source) return listOf("no toString override: the data class default prints every field")
        val body = source.substringAfter("override fun toString()")
        return fields.filter { Regex("""\$\{?$it\b|\.$it\b""").containsMatchIn(body) || Regex("""\b$it\s*=\s*\$""").containsMatchIn(body) }
    }

    @Test
    fun theThreeWidgetsAddNoReadAndNoWrite() {
        val sources = text(livewatchFiles, "LiveSource.kt")
        assertEquals(
            listOf("Reports", "Posts", "Comments", "ReportsBot", "Decisions", "Posts24h", "UsersTotal"),
            Regex("""^\s{4}(\w+)\(SourceKind""", RegexOption.MULTILINE).findAll(sources).map { it.groupValues[1] }.toList(),
            "a new read is a deliberate change of what the panel asks the portal",
        )
        val widgets = appFiles.filter { it.first in setOf("ui/commandcenter/HotThreadsWidget.kt", "ui/commandcenter/HotSpotsWidget.kt", "ui/commandcenter/StaffActivityWidget.kt", "commandcenter/HotMetrics.kt") }
        assertEquals(4, widgets.size)
        assertEquals(emptyList<String>(), named(widgets, """\bHejtoApi\b|\bHttpMethod\b|\bModerationWrites\b|Repository\b|\bio\.ktor\b|\bokhttp3\b|\bModerationFlow\b|\bCommandCenterSessions?\b"""))
        assertEquals(emptyList<String>(), named(hotFiles, """\bHejtoApi\b|\bHttpMethod\b|\bModerationWrites\b|Repository\b|\bio\.ktor\b|\bokhttp3\b"""))
    }

    @Test
    fun theHotPlacesAreWrittenToTheHistoryByTheRecorderOnlyAndOnlyAsPublicNames() {
        val recorder = text(appFiles, "commandcenter/PulseRecorder.kt")
        assertEquals(listOf("commandcenter/PulseRecorder.kt"), named(appFiles, """\bhistory\s*\.\s*(record|raise)\s*\([^)]*\blabel\s*="""))
        assertEquals(listOf("community", "community", "tag", "tag"), labelArguments(recorder).sorted())
        assertTrue("HotSpots.usableLabel(post.community)" in recorder && "HotSpots.usableLabel(it)" in recorder, "only a usable label (short, whole, clean) is kept")
    }

    private fun labelArguments(source: String): List<String> =
        Regex("""\bhistory\s*\.\s*(?:record|raise)\s*\([^)]*\blabel\s*=\s*([^,)]+)""").findAll(source).map { it.groupValues[1].trim() }.toList()

    @Test
    fun otherPeoplesWordsAreIsolatedWhereTheWidgetsPrintThem() {
        val widgets = mapOf(
            "ui/commandcenter/HotSpotsWidget.kt" to "isolated(spot.name)",
            "ui/commandcenter/HotThreadsWidget.kt" to "isolated(thread.title ?: thread.slug)",
            "ui/commandcenter/StaffActivityWidget.kt" to "isolated(row.name)",
        )
        for ((file, wrapped) in widgets) assertTrue(wrapped in text(appFiles, file), "$file prints other people's words without isolating them")
        assertEquals(emptyList<String>(), rawNames(text(appFiles, "ui/commandcenter/HotSpotsWidget.kt")), "spot.name only inside isolated(...)")
        assertEquals(emptyList<String>(), rawNames(text(appFiles, "ui/commandcenter/StaffActivityWidget.kt")), "row.name only inside isolated(...)")
    }

    private fun rawNames(source: String): List<String> =
        Regex("""Text\(\s*(?:spot|row)\.name\b|stringResource\([^)]*\b(?<!isolated\()(?:spot|row)\.name\b""").findAll(source).map { it.value }.toList()

    @Test
    fun mutationsAreCaught() {
        assertEquals(listOf("Text(spot.name"), rawNames("Text(spot.name)\nval n = isolated(spot.name)\nlinks.openTag(spot.name)"))
        assertEquals(1, rawNames("val t = stringResource(R.string.x, row.name, row.count)").size)
        assertEquals(emptyList<String>(), rawNames("val n = isolated(row.name)"))
        assertEquals(listOf("8"), looseNumbers("object HotRules {\n    const val MIN = 8\n}\nfun f(n: Int) = n >= 8"))
        assertEquals(emptyList<String>(), looseNumbers("object HotRules {\n    const val MIN = 8\n}\nfun f(n: Int) = n / 2 + n * 100 / 1"))
        assertEquals(listOf("0.5"), looseNumbers("fun f(n: Double) = n >= 0.5"))
        val gate = """
            val BREAKDOWN_MIN_LEVEL: ModeratorLevel = ModeratorLevel.Admin
            val allowed = level.hasAtLeast(StaffActivityRules.BREAKDOWN_MIN_LEVEL) && optIn
            StaffActivityView(summary, if (allowed) breakdown(inWindow) else null)
        """.trimIndent()
        assertEquals(emptyList<String>(), gateProblems(gate))
        assertEquals(listOf("the minimum level is not Admin"), gateProblems(gate.replace("ModeratorLevel.Admin", "ModeratorLevel.Moderator1")))
        assertEquals(listOf("the gate is not the level and the opt-in"), gateProblems(gate.replace(" && optIn", "")))
        assertEquals(listOf("the builder is not behind the gate"), gateProblems(gate.replace("if (allowed) breakdown(inWindow) else null", "breakdown(inWindow)")))
        val widget = """
            val breakdown = staff.breakdown?.takeIf { access.breakdownAllowed }
            if (breakdown != null) Breakdown(breakdown)
            val staff = remember(access) { StaffActivity.view(decisions.items, now, access.level, access.breakdownOptIn) }
        """.trimIndent()
        assertEquals(emptyList<String>(), widgetProblems(widget))
        assertTrue(widgetProblems(widget.replace("?.takeIf { access.breakdownAllowed }", "")).isNotEmpty())
        assertTrue(widgetProblems(widget + "\nBreakdown(everyone)").isNotEmpty())
        assertTrue(widgetProblems(widget.replace("access.breakdownOptIn", "true")).isNotEmpty())
        assertEquals(listOf("a.kt"), named(listOf("a.kt" to "val n = decision.moderator", "b.kt" to "val moderator = true"), """\.moderator\b"""))
        assertEquals(listOf("moderator"), printsProblems("override fun toString(): String = \"X(moderator=\$moderator)\"", listOf("moderator", "reason")))
        assertEquals(listOf("name"), printsProblems("override fun toString(): String = \"X(\${name})\"", listOf("name")))
        assertEquals(emptyList<String>(), printsProblems("override fun toString(): String = \"X(count=\$count)\"", listOf("name")))
        assertEquals(1, printsProblems("data class LiveDecision(val moderator: String?)", listOf("moderator")).size, "no override at all: the generated toString prints the name")
        assertEquals(2, callsOf("fun breakdown(x: Int) = x\nval a = breakdown(1)\nval b = breakdown(2)", "breakdown"))
        assertEquals(0, callsOf("fun breakdown(x: Int) = x", "breakdown"))
        assertEquals(listOf("pl/x/Reader.kt"), readersOfModerator(listOf("pl/x/Reader.kt" to "val n = decision.moderator", "ui/Drawer.kt" to "if (state.moderator) chip()", "b.kt" to "val moderator = true")))
        assertTrue(namesTouched.containsMatchIn("val n = it.moderator") && !namesTouched.containsMatchIn("if (state.moderator) x"))
        assertEquals(listOf("L.kt"), named(listOf("L.kt" to "Log.d(\"x\", row.name)", "M.kt" to "val a = 1"), loggingOrStoring))
        assertEquals(listOf("community", "tag"), labelArguments("history.record(M, 1, label = community, at = at)\nhistory.raise(M, count, at, label = tag)"))
        assertEquals(listOf("post.author"), labelArguments("history.record(M, 1, label = post.author, at = at)"))
    }
}
