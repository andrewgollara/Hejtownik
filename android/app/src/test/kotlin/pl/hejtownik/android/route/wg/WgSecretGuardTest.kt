package pl.hejtownik.android.route.wg

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WgSecretGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val repoRoot = checkNotNull(appDir.parentFile?.parentFile)

    private fun kotlin(root: File) = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val appMain get() = kotlin(File(appDir, "src/main"))
    private val appFlavors get() = listOf("github", "play").flatMap { kotlin(File(appDir, "src/$it")) }
    private val coreSources get() = listOf("commonMain", "androidMain", "jvmMain", "iosMain").flatMap { kotlin(File(repoRoot, "core/src/$it")) }

    private val shipped get() = (appMain + appFlavors + coreSources + kotlin(File(repoRoot, "android/designsystem/src/main")))

    private val wgSources get() = (appMain + appFlavors).filter { "/route/wg/" in it.invariantSeparatorsPath }

    @Test
    fun theKeyIsNamedInExactlyOneSourceFileAndThatIsTheConfigStore() {
        val named = shipped.filter { "route.wg.config" in it.readText() }.map { it.name }
        assertEquals(listOf("WgConfigStore.kt"), named)
    }

    @Test
    fun theConfigStoreKnowsTheSecretStoreAndNothingElseThatPersists() {
        val code = stripKotlinComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/route/wg/WgConfigStore.kt").readText())
        assertTrue("SecretStore" in code)
        for (other in listOf("DataStore", "SharedPreferences", "LocalSettings", "File(", "openFileOutput", "getSharedPreferences", "Room")) {
            assertFalse(other in code, "the configuration is persisted by the secret store only, not by $other")
        }
    }

    @Test
    fun noSettingsCodeKnowsTheWireGuardConfiguration() {
        val settings = shipped.filter { "/settings/" in it.invariantSeparatorsPath || it.name.startsWith("LocalSettings") }
        assertTrue(settings.size > 3, "the scan must reach the settings code: ${settings.size}")
        for (file in settings) {
            val code = stripKotlinComments(file.readText())
            assertFalse(Regex("""WgConfig|route\.wg|PrivateKey|privateKey""").containsMatchIn(code), "${file.name}: the WireGuard configuration is not a setting")
        }
    }

    @Test
    fun theFileOfTheSecretStoreIsExcludedFromCloudBackupAndDeviceTransferAndTheKeyLivesThere() {

        val storage = File(repoRoot, "core/src/androidMain/kotlin/pl/hejtownik/core/auth/DataStoreStorage.kt").readText()
        assertTrue("hejtownik_secrets" in storage)
        val exclude = Regex("""<exclude\s+domain="file"\s+path="datastore/hejtownik_secrets\.preferences_pb"\s*/>""")
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        assertEquals(2, exclude.findAll(extraction).count(), "cloud-backup AND device-transfer")
        assertEquals(1, exclude.findAll(File(appDir, "src/main/res/xml/backup_rules.xml").readText()).count(), "full-backup-content")
        assertTrue("""android:allowBackup="false"""" in File(appDir, "src/main/AndroidManifest.xml").readText())
    }

    @Test
    fun theWireGuardCodeNeverLogsPrintsOrFormatsAnExceptionIntoText() {
        assertTrue(wgSources.size >= 8, "the scan must reach the WireGuard sources: ${wgSources.map { it.name }}")
        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(|printStackTrace|\.message\b|\.localizedMessage|\.stackTrace|\.cause\b""")
        for (file in wgSources) {
            val hit = output.find(stripKotlinComments(file.readText()))
            assertTrue(hit == null, "${file.name}: no logging, printing or exception text (${hit?.value})")
        }

        val ui = listOf("src/main/kotlin/pl/hejtownik/android/ui/route/WireGuardSection.kt", "src/main/kotlin/pl/hejtownik/android/ui/route/RouteSettingsScreen.kt", "src/main/kotlin/pl/hejtownik/android/route/RouteSettingsViewModel.kt")
        for (path in ui) {
            val code = stripKotlinComments(File(appDir, path).readText())

                .replace("import androidx.compose.runtime.saveable.rememberSaveable\n", "")
                .replace("var consent by rememberSaveable { mutableStateOf(false) }", "")
            assertTrue(output.find(code) == null, "$path: no logging or exception text")
            assertFalse("rememberSaveable" in code, "$path: the pasted configuration is not saved with the instance state")
        }
    }

    @Test
    fun theConfigurationIsNeverPlacedInAnExceptionMessageOrAStringTemplate() {

        val users = shipped.filter { "canonicalText()" in stripKotlinComments(it.readText()) }.map { it.name }.sorted()
        assertEquals(listOf("TunnelHelpers.kt", "WgConfig.kt", "WgConfigStore.kt"), users)
    }
}
