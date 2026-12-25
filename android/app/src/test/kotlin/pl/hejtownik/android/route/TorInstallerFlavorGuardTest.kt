package pl.hejtownik.android.route

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TorInstallerFlavorGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }

    private fun kotlinFiles(sourceSet: String) = File(appDir, "src/$sourceSet").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun code(file: File) = stripKotlinComments(file.readText())

    private val installerNames = listOf(
        "HttpTorModuleInstaller", "OkHttpTorModuleTransport", "TorModuleTransport", "DeviceTorModule", "TorDownloadAddressPolicy",
    )

    @Test
    fun theInstallerAndItsTransportLiveOnlyInTheGithubSourceSet() {
        val github = kotlinFiles("github").map { it.name }.toSet()
        assertTrue(github.containsAll(listOf("HttpTorModuleInstaller.kt", "OkHttpTorModuleTransport.kt", "TorModuleTransport.kt", "DeviceTorModule.kt")), "github has $github")
        for (set in listOf("main", "play", "debug", "release")) {
            for (file in kotlinFiles(set)) {
                val text = code(file)
                for (name in installerNames) assertFalse(Regex("""\b$name\b""").containsMatchIn(text), "${set}/${file.name} names $name: the installer belongs to the github flavor only")
            }
        }
    }

    @Test
    fun thePlayFlavorHasOnlyAnEmptyManagerFactoryAndNoNetworkNorModuleCode() {
        val play = kotlinFiles("play")

        assertEquals(listOf("DistributionLicenses.kt", "PlatformTunnel.kt", "PlatformWebViewProxy.kt", "QuestAutomationSeam.kt", "TorEngine.kt", "TorModuleManagerFactory.kt"), play.map { it.name }.sorted())

        val engine = code(play.single { it.name == "TorEngine.kt" })
        assertTrue("fun platformTorEngine(" in engine && "NotYetEngine(RouteMode.Tor)" in engine, "the play Tor engine is the stand-in")
        for (word in listOf("pl.hejtownik.tor", "TorRoute", "TorKeeper", "startForegroundService", "bindService", "okhttp3")) assertFalse(word in engine, "the play Tor engine must not mention $word")
        val text = code(play.single { it.name == "TorModuleManagerFactory.kt" })
        assertTrue("fun createTorModuleManager(" in text && "TorModuleManager.none()" in text, "the play factory returns the inert manager")
        for (word in listOf("okhttp3", "pl.hejtownik.tor", "TorModuleStore", "TorModulePins", "HttpURLConnection", "java.net.", "noBackupFilesDir")) {
            assertFalse(word in text, "the play factory must not mention $word")
        }
    }

    @Test
    fun theGithubFactoryHasTheSameSignatureAsThePlayOne() {
        fun signature(set: String): String {
            val text = kotlinFiles(set).joinToString("\n") { code(it) }
            return Regex("""fun createTorModuleManager\(([^)]*)\)""").find(text)?.groupValues?.get(1)?.replace(Regex("""\s+"""), " ")?.trim() ?: error("no factory in $set")
        }
        assertEquals(signature("github"), signature("play"))
    }

    @Test
    fun theSharedCodeTouchesTheModuleFilesOnlyThroughTheOneSourceFile() {

        val importing = kotlinFiles("main").filter { Regex("""import pl\.hejtownik\.tor\.""").containsMatchIn(code(it)) }.map { it.name }

        assertEquals(listOf("HejtownikApp.kt", "TorModuleSource.kt"), importing.sorted())
    }

    @Test
    fun theAppModuleAsksTheFlavorsFactoryForTheManagerAndNothingElseBuildsOne() {
        val module = code(File(appDir, "src/main/kotlin/pl/hejtownik/android/di/AppModule.kt"))
        assertTrue("createTorModuleManager(" in module)
        for (file in kotlinFiles("main")) {
            if (file.name == "AppModule.kt" || file.name == "TorModuleManager.kt") continue
            assertFalse(Regex("""\bTorModuleManager\(""").containsMatchIn(code(file)), "${file.name} builds a TorModuleManager by hand")
        }
    }

    @Test
    fun theInstallerNeverFollowsRedirectsByItselfNorLoadsAnything() {
        val transport = code(File(appDir, "src/github/kotlin/pl/hejtownik/android/route/OkHttpTorModuleTransport.kt"))
        assertTrue(".followRedirects(false)" in transport && ".followSslRedirects(false)" in transport, "redirects are followed by hand, by the installer")
        assertTrue("\"identity\"" in transport, "the bytes counted are the bytes pinned")
        val installer = code(File(appDir, "src/github/kotlin/pl/hejtownik/android/route/HttpTorModuleInstaller.kt"))
        assertTrue("addresses.allows(url)" in installer, "every address is looked at before it is requested")
        assertTrue("MAX_REDIRECTS" in installer)
    }
}
