package pl.hejtownik.android.route

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class RouteProbeGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir")))
    private val repoRoot = checkNotNull(appDir.parentFile?.parentFile)
    private val probe = stripKotlinComments(File(repoRoot, "core/src/commonMain/kotlin/pl/hejtownik/core/route/RouteProbe.kt").readText())

    @Test
    fun theBodyIsNeverRead() {
        for (word in listOf("bodyAs", ".body<", "body()", "readBytes", "readRemaining", "readText", "bodyAsChannel", "readBuffer")) {
            assertTrue(word !in probe, "the probe must not use $word")
        }
    }

    @Test
    fun noCredentialIsEverPutIntoTheRequest() {
        for (word in listOf("Authorization", "Cookie", "Bearer", "TokenSource", "setBody", "HttpMethod.Post")) {
            assertTrue(word !in probe, "the probe must not use $word")
        }
        assertTrue("prepareGet" in probe)
    }

    private fun allSources(): List<File> =
        listOf("core/src", "android/app/src/main", "android/app/src/github", "android/app/src/play", "android/app/src/debug", "android/app/src/release", "android/designsystem/src/main").flatMap { root ->
            File(repoRoot, root).walkTopDown().filter { it.isFile && it.extension == "kt" && "/build/" !in it.invariantSeparatorsPath && "Test/" !in it.invariantSeparatorsPath && "/test/" !in it.invariantSeparatorsPath }.toList()
        }

    @Test
    fun theDirectClientIsMadeOnlyInTheProbeAndOnlyWithNoRoute() {
        val users = allSources().filter { "RoutePolicy.Off)" in stripKotlinComments(it.readText()) && "createHttpClientEngine(" in stripKotlinComments(it.readText()) }
        assertTrue(users.map { it.name }.filter { it != "Platform.kt" } == listOf("RouteProbe.kt"), "an unrouted engine only in the probe: $users")
    }

    @Test
    fun aBareDefaultEngineCallIsOnlyWhereTheDefaultIsDeclaredOrTested() {
        val bare = Regex("""createHttpClientEngine\(\s*\)""")
        val users = allSources().filter { bare.containsMatchIn(stripKotlinComments(it.readText())) }.map { it.name }
        assertTrue(users.isEmpty(), "a default (unrouted) engine in app or core code: $users")
    }

    @Test
    fun theDirectRequestIsReachedOnlyFromTheProbeTheWiringAndTheViewModel() {
        val allowed = setOf("RouteProbe.kt", "AppModule.kt", "RouteSettingsViewModel.kt")
        for (word in listOf("directClient(", "withoutRoute(")) {
            val users = allSources().filter { word in stripKotlinComments(it.readText()) }.map { it.name }.toSet()
            assertTrue(allowed.containsAll(users), "$word used outside $allowed: $users")
        }
    }
}
