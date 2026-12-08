package pl.hejtownik.android.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThrobberGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }

    private val sources: List<File>
        get() = listOf(File(appDir, "src/main"), File(appDir.parentFile, "designsystem/src/main"))
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .also { assertTrue(it.size > 100, "found only ${it.size} sources: has the module layout changed?") }

    private val allowed = setOf("HejtoThrobber.kt", "HejtoPullToRefresh.kt")

    private val raw = Regex("""\b(CircularProgressIndicator|CircularWavyProgressIndicator|ContainedLoadingIndicator|ContainedCircularProgress\w*)\b|(?<![\w.])LoadingIndicator\s*\(|PullToRefreshDefaults\.LoadingIndicator|material3\.LoadingIndicator""")

    @Test
    fun noRawCircularOrLoadingIndicatorIsUsedOutsideTheThrobber() {
        val offenders = sources
            .filter { it.name !in allowed }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> !line.trimStart().startsWith("*") && !line.trimStart().startsWith("//") && raw.containsMatchIn(line) }
                    .map { (i, line) -> "${file.name}:${i + 1}: ${line.trim()}" }
            }
        assertEquals(emptyList(), offenders, "use HejtoThrobber or HejtoLoadingIndicator, which follow the person's choice")
    }

    @Test
    fun theGuardKnowsTheRawNamesItLooksFor() {
        for (line in listOf(
            "CircularProgressIndicator(strokeWidth = 3.dp)",
            "LoadingIndicator(modifier = Modifier.size(24.dp))",
            "import androidx.compose.material3.LoadingIndicator",
            "PullToRefreshDefaults.LoadingIndicator(state = state)",
            "ContainedLoadingIndicator()",
        )) assertTrue(raw.containsMatchIn(line), line)
        for (line in listOf("HejtoLoadingIndicator()", "HejtoThrobber(slot = 24.dp)", "LinearProgressIndicator(progress = { 1f })")) {
            assertTrue(!raw.containsMatchIn(line), line)
        }
    }
}
