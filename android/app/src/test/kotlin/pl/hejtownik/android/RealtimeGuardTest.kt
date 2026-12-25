package pl.hejtownik.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RealtimeGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir")))
    private val repoRoot: File get() = checkNotNull(checkNotNull(appDir.parentFile).parentFile)

    @Test
    fun theRealtimeChannelIsOffAndNothingOfTheAppReachesIt() {


        val gate = File(repoRoot, "core/src/commonMain/kotlin/pl/hejtownik/core/realtime/Realtime.kt").readText()
        assertTrue("const val NATIVE_AUTH_VERIFIED: Boolean = false" in gate, "the gate stays false until the maintainer's recording proves a native login")
        for (file in File(appDir, "src/main").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()) {
            assertFalse("core.realtime" in file.readText(), "${file.path}: the app does not use the realtime channel (OFF, unreachable)")
        }
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()


        val play = File(appDir, "src/play/AndroidManifest.xml").readText()
        assertTrue(
            Regex("""<uses-permission\s+android:name="android\.permission\.FOREGROUND_SERVICE"\s+tools:node="remove"\s*/>""").containsMatchIn(play),
            "no foreground service for a push channel: play removes FOREGROUND_SERVICE",
        )
        val github = File(appDir, "src/github/AndroidManifest.xml").readText()
        assertEquals(
            listOf("pl.hejtownik.tor.TorHostService", "pl.hejtownik.tor.TorRunnerService"),
            Regex("""<service\s+android:name="([^"]+)"""").findAll(github).map { it.groupValues[1] }.toList(),
            "no foreground service for a push channel: the github flavor's services are the two of Tor",
        )
        assertTrue(
            Regex("""<uses-permission\s+android:name="android\.permission\.WAKE_LOCK"\s+tools:node="remove"\s*/>""").containsMatchIn(manifest),
            "no wake lock for a push channel: the WAKE_LOCK removal stays",
        )
    }
}
