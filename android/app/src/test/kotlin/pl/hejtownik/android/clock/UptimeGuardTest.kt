package pl.hejtownik.android.clock

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class UptimeGuardTest {
    @Test
    fun nothingInTheAppReadsSystemNanoTime() {
        val root = File(checkNotNull(System.getProperty("user.dir")), "src/main/kotlin")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file -> file.readLines().any { it.contains("System.nanoTime") && !it.trimStart().startsWith("*") && !it.trimStart().startsWith("//") } }
            .map { it.name }
            .toList()
        assertEquals(emptyList(), offenders, "use pl.hejtownik.android.clock.uptimeMillis()")
    }
}
