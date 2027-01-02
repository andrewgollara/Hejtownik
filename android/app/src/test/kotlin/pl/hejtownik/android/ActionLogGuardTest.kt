package pl.hejtownik.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ActionLogGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val rootDir = checkNotNull(appDir.parentFile?.parentFile)

    private fun sources(dir: File): List<Pair<String, String>> =
        dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.name to stripKotlinComments(it.readText()) }.toList()

    private val main: List<Pair<String, String>> = buildList {
        File(rootDir, "android").listFiles { f -> f.isDirectory }.orEmpty().forEach { addAll(sources(File(it, "src/main"))) }
        File(rootDir, "core/src").listFiles { f -> f.isDirectory && f.name.endsWith("Main") }.orEmpty().forEach { addAll(sources(it)) }
    }

    private val noSourceSetIsMissed = main.any { it.first == "ModerationWrites.kt" } && main.any { it.first == "HejtownikApp.kt" }

    private fun feeders(files: List<Pair<String, String>>): List<String> = files.filter { (_, t) ->
        Regex("""\.\s*done\s*\(""").containsMatchIn(t) || Regex("""::\s*done\b""").containsMatchIn(t) ||
            (Regex("""\bActionLog""").containsMatchIn(t) && Regex("""(?<!fun )(?<![.\w])done\s*\(""").containsMatchIn(t))
    }.map { it.first }.sorted()

    private fun supertypes(header: String): String {
        var depth = 0
        val out = StringBuilder()
        for (c in header) {
            when {
                c == '(' -> depth++
                c == ')' -> depth--
                c == '{' && depth == 0 -> break
                depth == 0 -> out.append(c)
            }
        }
        return out.toString()
    }

    private fun sinks(files: List<Pair<String, String>>): List<String> = files.flatMap { (_, t) ->
        Regex("""\b(?:object|class)\s+(\w+)([^{]*)""").findAll(t).filter { m ->
            Regex(""":[^:]*\bActionLogSink\b""").containsMatchIn(supertypes(m.groupValues[2]))
        }.map { it.groupValues[1] }.toList() +
            Regex("""object\s*:\s*[^{\n]*\bActionLogSink\b""").findAll(t).map { "<anonymous>" }.toList()
    }.sorted()

    private fun flowGetsTheLog(text: String): Boolean =
        Regex("""ModerationFlow\([^)]*\bwritesEnabled\s*,\s*log\s*\)""").containsMatchIn(text)

    @Test
    fun everySourceSetIsScanned() {
        assertTrue(noSourceSetIsMissed, "the scan reaches core and the app")
        assertTrue(main.size > 500, "all production sources are read, found ${main.size}")
    }

    @Test
    fun theAppStartsTheForgetterThatEmptiesTheLog() {
        val app = main.first { it.first == "HejtownikApp.kt" }.second
        assertTrue(Regex("""koin\.get<ActionLogForgetter>\(\)\.start\(\)""").containsMatchIn(app), "HejtownikApp must start the ActionLogForgetter")
    }

    @Test
    fun onlyTheModerationFlowFeedsTheLog() {
        assertEquals(listOf("ModerationWrites.kt"), feeders(main))
    }

    @Test
    fun theLogHasOneImplementationAndTheNullOne() {
        assertEquals(listOf("ActionLog", "None"), sinks(main))
    }

    @Test
    fun bothFlowOwnersHandThemTheLog() {
        for (name in listOf("ContentModerationViewModel.kt", "ReportGroupViewModel.kt")) {
            assertTrue(flowGetsTheLog(main.first { it.first == name }.second), "$name must give its ModerationFlow the log")
        }
    }

    @Test
    fun theLogStoresNoFreeText() {
        val log = main.first { it.first == "ActionLog.kt" }.second
        val entry = log.substringAfter("data class ActionLogEntry(").substringBefore(")\n")
        assertEquals(listOf("at", "action", "target", "targetHash", "result"), Regex("""val\s+(\w+)\s*:""").findAll(entry).map { it.groupValues[1] }.toList())
        assertTrue(Regex("""\bString\b""").findAll(entry).count() == 1, "the one text of an entry is the hash")
        val hashed = main.flatMap { (_, t) -> Regex("""\bshortHash\s*\(([^)]*)\)""").findAll(t).map { it.groupValues[1].trim() }.toList() }
        assertEquals(listOf("salt, it.id"), hashed.filter { it != "salt: String, id: String" }, "only a touch's id is ever hashed")
        val ids = log.let { Regex("""Touch\(\s*[^,()]+(?:\([^)]*\))?,\s*[^,()]+(?:\([^)]*\))?,\s*(\w+)\)""").findAll(it).map { m -> m.groupValues[1] }.toSet() }
        assertEquals(setOf("reportUuid", "identifier", "slug", "username"), ids, "a touch carries an identifier, never a text")
    }

    @Test
    fun mutationsAreCaught() {
        assertEquals(listOf("Flow.kt"), feeders(listOf("Flow.kt" to "log.done(op)")))
        assertEquals(listOf("Vm.kt"), feeders(listOf("Vm.kt" to "actionLog.done(current.op)")))
        assertEquals(listOf("Sneaky.kt"), feeders(listOf("Sneaky.kt" to "val sink: ActionLogSink = x; sink.done(op)")))
        assertEquals(emptyList<String>(), feeders(listOf("Other.kt" to "val done = true")))
        assertEquals(listOf("With.kt"), feeders(listOf("With.kt" to "class A(val log: ActionLog) { fun f() { with(log) { done(op) } } }")))
        assertEquals(listOf("Ref.kt"), feeders(listOf("Ref.kt" to "val f = log::done")))
        assertEquals(emptyList<String>(), feeders(listOf("Decl.kt" to "class A : ActionLogSink { override suspend fun done(op: ModerationOp) = Unit }")))
        assertEquals(listOf("Fake"), sinks(listOf("F.kt" to "class Fake : ActionLogSink {}")))
        assertEquals(listOf("Fake"), sinks(listOf("F.kt" to "class Fake(val a: Int) : Base(), ActionLogSink {}")))
        assertEquals(listOf("Fake"), sinks(listOf("F.kt" to "class Fake : Base(), ActionLogSink by other {}")))
        assertEquals(emptyList<String>(), sinks(listOf("F.kt" to "class Vm(private val log: ActionLogSink) : ViewModel() {}")))
        assertEquals(listOf("<anonymous>"), sinks(listOf("F.kt" to "val s = object : ActionLogSink { }")))
        assertTrue(flowGetsTheLog("ModerationFlow(viewModelScope, writes, { viewer.moderatorLevel.value }, writesEnabled, log)"))
        assertTrue(!flowGetsTheLog("ModerationFlow(viewModelScope, writes, { viewer.moderatorLevel.value }, writesEnabled)"))
    }
}
