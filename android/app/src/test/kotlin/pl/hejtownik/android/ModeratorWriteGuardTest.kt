package pl.hejtownik.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModeratorWriteGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val rootDir = checkNotNull(appDir.parentFile?.parentFile)

    private fun sources(dir: File): List<Pair<String, String>> =
        dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.name to stripKotlinComments(it.readText()) }.toList()

    private val main = sources(File(appDir, "src/main")) + sources(File(rootDir, "core/src/commonMain"))

    private fun implementations(files: List<Pair<String, String>>): List<String> {

        val named = Regex("""(?:object|class)\s+(\w+)\s*(?:\((?:(?!\b(?:class|object)\b).)*?\))?\s*:\s*ModerationWrites\b""", RegexOption.DOT_MATCHES_ALL)
        val anonymous = Regex("""object\s*:\s*[^{\n]*\bModerationWrites\b""")
        return files.flatMap { (_, t) -> named.findAll(t).map { it.groupValues[1] }.toList() + anonymous.findAll(t).map { "<anonymous>" }.toList() }.sorted()
    }

    private fun realWritesConstructedOutside(files: List<Pair<String, String>>): List<String> =
        files.filter { (name, t) -> name != "AppModule.kt" && name != "HejtoModerationWrites.kt" && Regex("""\bHejtoModerationWrites\s*\(""").containsMatchIn(t) }.map { it.first }

    private fun appModuleIsGated(files: List<Pair<String, String>>): Boolean {
        val module = files.firstOrNull { it.first == "AppModule.kt" }?.second ?: return false
        val at = module.indexOf("HejtoModerationWrites(")
        return at > 0 && module.lastIndexOf("ModerationFeatures.writesEnabled", at).let { it >= 0 && at - it < 200 }
    }

    private fun flowConstructors(files: List<Pair<String, String>>): List<String> =
        files.filter { (name, t) -> name != "ModerationWrites.kt" && Regex("""\bModerationFlow\s*\(""").containsMatchIn(t) }.map { it.first }.sorted()

    private fun flowIsGated(text: String): Boolean =
        Regex("""ModerationFlow\(\s*viewModelScope\s*,\s*writes\s*,\s*\{\s*viewer\s*\.\s*moderatorLevel\s*\.\s*value\s*\}\s*,\s*writesEnabled""").containsMatchIn(text)

    private fun writeHelperIsPinned(text: String): Boolean =
        Regex("""callNoContent\(\s*method\s*,\s*path\s*,\s*jsonBody\s*=\s*body\s*,\s*authMode\s*=\s*AuthMode\s*\.\s*Required\s*,\s*refreshOn401\s*=\s*false\s*,?\s*\)""").containsMatchIn(text) &&
            Regex("""\bapi\s*\.\s*call""").findAll(text).count() == 1

    private fun postSheetIsSecure(text: String): Boolean =
        Regex("""SecureWindowWhile\(\s*secure\s*=\s*sheetStep\s*!=\s*null""").containsMatchIn(text)

    private val allowedWritePaths = setOf(
        """apiPath("reports", reportUuid.trim(), "actions")""",
        """apiPath("posts", identifier.trim())""",
        """apiPath("posts", postSlug.orEmpty().trim(), "comments", identifier.trim())""",
        """apiPath("posts", slug.trim())""",
        """apiPath("users", username.trim(), "warnings")""",
    )

    private fun writePathsOf(text: String): Set<String> =
        Regex("""apiPath\([^\n]*?\)(?=\s|$)""").findAll(text).map { it.value.trim() }.toSet()

    private fun methodsOf(text: String): Set<String> = Regex("""HttpMethod\.(Post|Put|Patch|Delete)""").findAll(text).map { it.groupValues[1] }.toSet()

    private fun strayWriters(files: List<Pair<String, String>>): List<String> = files.filter { (name, t) ->
        name != "HejtoModerationWrites.kt" && (
            Regex("""["/]reports["/][^"\n]*(actions|precedent)""").containsMatchIn(t) ||
                (Regex("""["/]users["/][^\n]*warnings""").containsMatchIn(t) && Regex("""HttpMethod\.(Post|Put|Patch|Delete)|callNoContent""").containsMatchIn(t)) ||
                (name == "ModerationRepository.kt" && Regex("""HttpMethod\.(Post|Put|Patch|Delete)""").containsMatchIn(t))
            )
    }.map { it.first }

    private fun moderationCodeCallsApi(files: List<Pair<String, String>>): List<String> =
        files.filter { (name, t) -> name != "HejtoModerationWrites.kt" && name.contains("Moderation") && Regex("""\bapi\.(call|callNoContent|callForReply|upload|write)\b""").containsMatchIn(t) }.map { it.first }

    @Test
    fun theSwitchIsDeclaredOnceInBuildGradle() {
        val gradle = File(appDir, "build.gradle.kts").readText()
        val lines = Regex("""buildConfigField\(\s*"boolean"\s*,\s*"MODERATOR_WRITES"\s*,\s*"(\w+)"\s*\)""").findAll(gradle).map { it.groupValues[1] }.toList()
        assertEquals(1, lines.size, "MODERATOR_WRITES must be declared once")
        assertTrue(lines.single() == "true" || lines.single() == "false")
    }

    @Test
    fun onlyTheTwoKnownImplementationsExist() {
        assertEquals(listOf("HejtoModerationWrites", "UnavailableModerationWrites"), implementations(main))
    }

    @Test
    fun theRealWritesAreBuiltOnlyInTheModuleAndBehindTheSwitch() {
        assertEquals(emptyList<String>(), realWritesConstructedOutside(main))
        assertTrue(appModuleIsGated(main), "AppModule must build HejtoModerationWrites only when ModerationFeatures.writesEnabled")
    }

    @Test
    fun aFlowIsBuiltOnlyByTheTwoModerationViewModelsWithTheSwitchAndTheLevel() {
        assertEquals(listOf("ContentModerationViewModel.kt", "ReportGroupViewModel.kt"), flowConstructors(main))
        for ((name, text) in main.filter { it.first in setOf("ContentModerationViewModel.kt", "ReportGroupViewModel.kt") }) {
            assertTrue(flowIsGated(text), "$name must build its ModerationFlow with the viewer's level and writesEnabled")
        }
    }

    @Test
    fun onlyTheExtractedPathsAndMethodsAreWritten() {
        val writes = main.single { it.first == "HejtoModerationWrites.kt" }.second
        val found = writePathsOf(writes).map { p -> allowedWritePaths.firstOrNull { p.startsWith(it) } ?: p }.toSet()
        assertEquals(allowedWritePaths, found, "paths of HejtoModerationWrites")
        assertEquals(setOf("Post", "Delete", "Patch"), methodsOf(writes))
        assertEquals(emptyList<String>(), strayWriters(main))
        assertEquals(emptyList<String>(), moderationCodeCallsApi(main))
    }

    @Test
    fun theWritesDemandABearerAndNeverTouchTheSessionLayerOn401() {
        assertTrue(writeHelperIsPinned(main.single { it.first == "HejtoModerationWrites.kt" }.second))
    }

    @Test
    fun thePostModerationSheetsHideTheWindow() {
        assertTrue(postSheetIsSecure(main.single { it.first == "PostDetailScreen.kt" }.second))
    }

    @Test
    fun mutationsAreCaught() {
        val writes = main.single { it.first == "HejtoModerationWrites.kt" }.second
        assertEquals(3, implementations(main + ("Evil.kt" to "class Evil : ModerationWrites {")).size)
        assertEquals(listOf("Evil.kt"), realWritesConstructedOutside(main + ("Evil.kt" to "val w = HejtoModerationWrites(api) { level }")))
        assertTrue(!appModuleIsGated(listOf("AppModule.kt" to "single<ModerationWrites> { HejtoModerationWrites(get()) { l } }")))
        assertTrue(flowConstructors(main + ("Screen.kt" to "val f = ModerationFlow(scope, w, l, true)")).contains("Screen.kt"))
        assertTrue(!writeHelperIsPinned("api.callNoContent(method, path, jsonBody = body, authMode = AuthMode.Required, refreshOn401 = true)"))
        assertTrue(!writeHelperIsPinned("api.callNoContent(method, path, jsonBody = body, authMode = AuthMode.IfAvailable, refreshOn401 = false)"))
        assertTrue(writeHelperIsPinned("""api.callNoContent(method,
 path, jsonBody = body,
 authMode = AuthMode.Required,
 refreshOn401 = false
)"""))
        assertTrue(!postSheetIsSecure("SecureWindowWhile(secure = false)"))
        assertTrue(flowIsGated("""ModerationFlow(
 viewModelScope, writes,
 { viewer.moderatorLevel.value },
 writesEnabled)"""))
        assertTrue(!flowIsGated("val f = ModerationFlow(viewModelScope, writes, { viewer.moderatorLevel.value }, true)"))
        assertTrue(strayWriters(listOf("Repo.kt" to """api.callNoContent(HttpMethod.Put, "/reports/x/precedent")""")).isNotEmpty())
        assertTrue(strayWriters(listOf("ModerationRepository.kt" to "HttpMethod.Post")).isNotEmpty())
        val withNewPath = writePathsOf(writes + "\nval p = apiPath(\"users\", username, \"status\")\n").map { p -> allowedWritePaths.firstOrNull { p.startsWith(it) } ?: p }.toSet()
        assertTrue(withNewPath != allowedWritePaths)
        assertTrue("Put" in methodsOf(writes + "HttpMethod.Put"))
        assertTrue(moderationCodeCallsApi(listOf("ModerationThing.kt" to "api.callNoContent(x)")).isNotEmpty())
    }
}
