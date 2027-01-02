package pl.hejtownik.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommandCenterBackgroundGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val androidMain = File(appDir, "src/main/kotlin/pl/hejtownik/android")
    private val coreMain = File(checkNotNull(appDir.parentFile?.parentFile), "core/src/commonMain/kotlin/pl/hejtownik/core")

    private fun sources(dir: File, only: String? = null): List<Pair<String, String>> {
        check(dir.isDirectory) { "missing $dir" }
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" && (only == null || it.name == only) }
            .map { it.name to stripKotlinComments(it.readText()) }.toList()
    }

    private val commandCenter = sources(File(androidMain, "commandcenter")) + sources(File(androidMain, "ui/commandcenter")) +
        sources(File(androidMain, "watch")) + sources(File(androidMain, "ui/watch")) + sources(File(androidMain, "trends")) +
        sources(File(androidMain, "ui/moderation"), only = "CommandCenterRoute.kt") + sources(File(androidMain, "ui/settings"), only = "CommandCenterGroup.kt") +
        sources(File(coreMain, "livewatch")) + sources(File(coreMain, "watch"))

    private val background = Regex(
        """\b(WakeLock|PowerManager|WAKE_LOCK|ForegroundService|foregroundServiceType|ForegroundInfo|startForeground|startForegroundService|startService|JobScheduler|JobService|WorkManager|WorkRequest|""" +
            """AlarmManager|setExactAndAllowWhileIdle|setAlarmClock|BroadcastReceiver|AppLifecycleScope|ProcessLifecycleOwner|GlobalScope|Handler|HandlerThread|Timer|TimerTask|fixedRateTimer|Looper)\b""",
    )

    private fun namingBackgroundWork(files: List<Pair<String, String>>) = files.filter { (_, t) -> background.containsMatchIn(t) }.map { it.first }.sorted()

    private val ownWork = Regex("""\b(launch|async|flow\s*\{|callbackFlow|stateIn|shareIn|HttpMethod|HejtoApi|LiveFetcher|import\s+pl\.hejtownik\.core\.(api|livewatch)\b)""")

    private fun doingItsOwnWork(text: String) = ownWork.containsMatchIn(text)

    @Test
    fun theCommandCenterNamesNoWakeLockServiceAlarmOrJob() {
        assertTrue(commandCenter.size >= 90, "the scan must find the command center's files, found ${commandCenter.size}")
        listOf("LiveScheduler.kt", "CommandCenterRoute.kt", "CommandCenterGroup.kt", "SecretHistoryVault.kt", "WatchRuntime.kt", "WatchEditorScreen.kt", "WatchMatcher.kt").forEach { name ->
            assertTrue(commandCenter.any { it.first == name }, "the scan must include $name")
        }
        assertEquals(emptyList<String>(), namingBackgroundWork(commandCenter))
    }

    @Test
    fun theDrawerBadgeIsAPlainHolderOfANumber() {
        val badge = File(androidMain, "commandcenter/PulseBadge.kt").readText().let(::stripKotlinComments)
        assertEquals(false, doingItsOwnWork(badge), "PulseBadge only holds what the open session publishes")
    }

    @Test
    fun theRulesBiteOnBrokenSources() {
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "val l = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, \"x\")", "B.kt" to "val x = 1")))
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "WorkManager.getInstance(c).enqueue(request)")))
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "startForeground(1, notification)")))
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "GlobalScope.launch { poll() }")))
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "Handler(Looper.getMainLooper()).postDelayed({ poll() }, 5000)")))
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "java.util.Timer().schedule(task, 1000)")))
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "ProcessLifecycleOwner.get().lifecycle.addObserver(o)")))
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "val a = context.getSystemService(AlarmManager::class.java)")))
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "val s = JobScheduler.getInstance()")))
        assertEquals(listOf("A.kt"), namingBackgroundWork(listOf("A.kt" to "context.startForegroundService(intent)")))
        assertEquals(emptyList<String>(), namingBackgroundWork(listOf("A.kt" to "class PanelMarks(val seen: Set<String>); val h = CoroutineExceptionHandler { _, _ -> }")))
        assertTrue(doingItsOwnWork("scope.launch { api.read() }"))
        assertTrue(doingItsOwnWork("import pl.hejtownik.core.api.HejtoApi"))
        assertEquals(false, doingItsOwnWork("class PulseBadge { private val mutable = MutableStateFlow<Int?>(null) }"))
    }
}
