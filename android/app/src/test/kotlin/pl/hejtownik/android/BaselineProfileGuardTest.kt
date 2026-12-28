package pl.hejtownik.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BaselineProfileGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val profile = File(appDir, "src/main/baseline-prof.txt")

    @Test
    fun theProfileIsWhereTheBuildLooksForIt() {
        assertTrue(profile.isFile, "android/app/src/main/baseline-prof.txt is missing")
        assertTrue(profile.length() > 100_000, "the profile is suspiciously small: ${profile.length()} bytes")
    }

    @Test
    fun everyLineIsAClassOrAMethodRuleWithLfEndings() {
        val text = profile.readText()
        assertTrue('\r' !in text, "the profile must use LF line endings")
        val rule = Regex("""^[HSP]*\[*L[\w$/\-]+;(->\S.*)?$""")
        val bad = text.lineSequence().filter { it.isNotEmpty() && !rule.matches(it) }.take(5).toList()
        assertEquals(emptyList(), bad, "lines that are not baseline profile rules")
    }

    @Test
    fun itCoversTheAppsOwnCodeAndLeavesOutDebugOnlyClasses() {
        val lines = profile.readLines()
        assertTrue(lines.count { "Lpl/hejtownik/android/ui/feed/" in it } > 50, "the feed screen is not in the profile")
        assertTrue(lines.count { "Lpl/hejtownik/designsystem/component/HejtoPostCard" in it } > 5, "the post card is not in the profile")
        assertEquals(emptyList(), lines.filter { "ExternalSyntheticLambda" in it || "/tooling/" in it }.take(5), "debug-only entries never match a release build")
    }

    @Test
    fun theProfileInstallerIsDeclaredSoTheProfileReachesArt() {
        val build = File(appDir, "build.gradle.kts").readText()
        assertTrue("implementation(libs.androidx.profileinstaller)" in build, "androidx.profileinstaller must be a dependency of the app")
    }
}
