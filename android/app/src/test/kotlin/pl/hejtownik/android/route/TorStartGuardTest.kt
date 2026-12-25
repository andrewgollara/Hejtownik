package pl.hejtownik.android.route

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TorStartGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val torHostDir = File(checkNotNull(appDir.parentFile), "tor-host/src/main")

    private fun sources(root: File) = root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.toList()
    private fun code(file: File) = stripKotlinComments(file.readText())
    private val appSources = listOf("main", "github", "play", "debug", "release").flatMap { sources(File(appDir, "src/$it")) }

    @Test
    fun onlyTheKeeperStartsTheServiceAndOnlyTheRouteAsksTheKeeper() {
        val starts = appSources.filter { Regex("""\bstartForegroundService\b|\bstartService\b|\bstartForeground\b""").containsMatchIn(code(it)) }
        assertEquals(listOf("TorKeeper.kt"), starts.map { it.name }, "the Tor service is started in TorKeeper.kt only")
        assertTrue("/src/github/" in starts.single().invariantSeparatorsPath, "and that file is in the github flavor")
        val asking = appSources.filter { Regex("""\bstartWhenVisible\b""").containsMatchIn(code(it)) }.map { it.name }.sorted()
        assertEquals(listOf("TorKeeper.kt", "TorRoute.kt"), asking, "only TorRoute asks the keeper to start")
    }

    @Test
    fun theKeeperWaitsForTheAppToBeVisibleBeforeItStarts() {
        val keeper = code(appSources.single { it.name == "TorKeeper.kt" })
        val startWhenVisible = keeper.substringAfter("suspend fun startWhenVisible()").substringBefore("suspend fun awaitIdle()")
        assertTrue(startWhenVisible.indexOf("visible.first { it }") in 0 until startWhenVisible.indexOf("starter.start()"), "the keeper suspends until the app is visible, then starts")
    }

    @Test
    fun noWorkerNorTheApplicationNorAReceiverNorTheBootCanReachTheTorStart() {
        val reaching = Regex("""\bTorKeeper\b|\bTorStarter\b|\bPlatformTorStarter\b|\bTorIntents\b|\bTorHostComponents\b|\bTorRoute\b|\bplatformTorEngine\b|\bTorLink\b""")
        for (file in appSources) {
            val allowed = file.name in setOf("TorKeeper.kt", "TorRoute.kt", "TorLink.kt", "PlatformTorLink.kt", "TorProcessEnder.kt", "TorIntents.kt", "TorStopReceiver.kt", "TorEngine.kt", "AppModule.kt")
            if (allowed) continue
            assertFalse(reaching.containsMatchIn(code(file)), "${file.name}: nothing outside the Tor engine's own files reaches the Tor start (workers, the Application, receivers, the boot)")
        }

        val module = code(File(appDir, "src/main/kotlin/pl/hejtownik/android/di/AppModule.kt"))
        assertFalse(Regex("""\bTorKeeper\b|\bTorStarter\b|\bstartWhenVisible\b|\bTorIntents\b""").containsMatchIn(module), "AppModule only builds the engine")

        val app = code(File(appDir, "src/main/kotlin/pl/hejtownik/android/HejtownikApp.kt"))
        assertTrue(app.indexOf("TorProcess.isTorProcess(getProcessName())") in 0 until app.indexOf("startKoin {"), "the :tor process returns before Koin starts")
        for (manifest in listOf("main", "github", "play").map { File(appDir, "src/$it/AndroidManifest.xml").readText() }) {
            assertFalse("BOOT_COMPLETED" in manifest, "no boot receiver of ours: Tor is never started at boot")
        }
    }

    @Test
    fun theMainProcessNeverLoadsAServiceClassOfTheTorProcess() {
        for (file in appSources) {
            val text = code(file)
            assertFalse(Regex("""\bTorHostService\b|\bTorRunnerService\b""").containsMatchIn(text.replace(Regex("""HOST_CLASS|RUNNER_CLASS"""), "")), "${file.name}: the services are named by string, never loaded in the main process")
        }
    }

    @Test
    fun noServiceOfTorAsksTheSystemToBringItBack() {
        for (file in sources(torHostDir).filter { it.name in setOf("TorHostService.kt", "TorRunnerService.kt") }) {
            val text = code(file)
            assertFalse(Regex("""\bSTART_STICKY\b|\bSTART_REDELIVER_INTENT\b|\bSTART_STICKY_COMPATIBILITY\b""").containsMatchIn(text), "${file.name}: never sticky (the system would restart a stopped Tor, spike 134)")
            assertTrue("START_NOT_STICKY" in text, "${file.name} returns START_NOT_STICKY")
        }
        val host = code(File(torHostDir, "kotlin/pl/hejtownik/tor/TorHostService.kt"))
        val onDestroy = host.substringAfter("override fun onDestroy()")
        assertTrue("killProcess" in onDestroy, "ending the host ends the :tor process (a second tor_run_main in one process aborts it)")
    }

    @Test
    fun torListensOnTheLoopbackWithPortsItPicksItselfAndNothingElse() {
        val torrc = code(File(torHostDir, "kotlin/pl/hejtownik/tor/TorConfig.kt"))
        assertTrue("SocksPort 127.0.0.1:auto" in torrc && "HTTPTunnelPort 127.0.0.1:auto" in torrc, "both listeners are loopback with an automatic port")
        assertFalse(Regex("""0\.0\.0\.0|\bTransPort\b|\bDNSPort\b|\bControlPort\b|\bORPort\b|\bDirPort\b|ExitRelay|\bBridge\b""").containsMatchIn(torrc), "no other listener, no relay, no bridge")
        assertTrue("ClientOnly 1" in torrc && "SafeLogging 1" in torrc, "client only, safe logging")
    }

    @Test
    fun theNotificationSaysWhatTheSpecSays() {
        val strings = File(appDir, "src/main/res/values/strings.xml").readText()
        fun value(name: String) = Regex("""<string name="$name">([^<]*)</string>""").find(strings)?.groupValues?.get(1)
        assertEquals("Tor działa", value("tor_notification_title_ready"))
        assertEquals("Wyłącz Tora", value("tor_notification_stop"))
        assertEquals("Hejtownik ukrywa adres IP telefonu przed hejto.pl.", value("tor_notification_text"))
        assertTrue(value("tor_notification_channel") == "Tor", "the channel is called Tor")
    }

    @Test
    fun bindingNeverCreatesTheService() {
        val link = code(appSources.single { it.name == "PlatformTorLink.kt" })
        assertTrue(Regex("""bindService\(TorIntents\.host\(context\), connection, 0\)""").containsMatchIn(link), "bindService is called with flags 0")
        assertFalse("BIND_AUTO_CREATE" in link, "no BIND_AUTO_CREATE: binding never starts Tor")
    }
}
