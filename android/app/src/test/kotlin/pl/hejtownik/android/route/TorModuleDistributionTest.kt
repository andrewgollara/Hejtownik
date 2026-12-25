package pl.hejtownik.android.route

import pl.hejtownik.android.BuildConfig
import pl.hejtownik.android.settings.REPOSITORY_URL
import pl.hejtownik.android.stripKotlinComments
import pl.hejtownik.tor.TorModulePin
import pl.hejtownik.tor.TorModulePinTable
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TorModuleDistributionTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val buildScript = stripGradleComments(File(appDir, "build.gradle.kts").readText())

    private fun stripGradleComments(text: String) = stripKotlinComments(text)

    private fun kotlinFiles(sourceSet: String) = File(appDir, "src/$sourceSet").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val pin = TorModulePin("arm64-v8a", "a".repeat(64), 100)
    private val table = TorModulePinTable("0.4.9.18.1", listOf(pin))



    @Test
    fun theReleaseAddressIsTheFixedHttpsGithubReleaseOfThisVersion() {
        assertEquals("$REPOSITORY_URL/releases/download/v${BuildConfig.VERSION_NAME}", TorModuleSource.releaseBaseUrl)
        assertTrue(TorModuleSource.releaseBaseUrl.startsWith("https://github.com/"))
        assertEquals("$REPOSITORY_URL/releases/download/v${BuildConfig.VERSION_NAME}/hejtownik-tor-0.4.9.18.1-arm64-v8a.so", TorModuleSource.assetUrl(pin, table, override = null))
    }

    @Test
    fun anOverrideReplacesOnlyTheBaseAndALackOfOneChangesNothing() {
        assertEquals("https://127.0.0.1:8443/mods/hejtownik-tor-0.4.9.18.1-arm64-v8a.so", TorModuleSource.assetUrl(pin, table, override = " https://127.0.0.1:8443/mods/ "))
        assertEquals(TorModuleSource.releaseBaseUrl, TorModuleSource.baseUrl(override = null))
        assertEquals(TorModuleSource.releaseBaseUrl, TorModuleSource.baseUrl(override = "  "))
    }

    @Test
    fun theReleaseBuildHasNoOverrideAndNoLocalImportAndOnlyTheFixedAddress() {
        val release = kotlinFiles("release").joinToString("\n") { stripKotlinComments(it.readText()) }
        assertTrue("fun debugBaseUrlOverride(): String? = null" in release, "the release override must be a constant null")
        assertFalse("BuildConfig" in release, "no build field may reach the release override")
        assertFalse("http" in release.lowercase(), "no address in the release hooks")
        assertTrue(Regex("""fun importStagedTorModule\(context: Context\) = Unit""").containsMatchIn(release), "the release local import does nothing")
    }

    @Test
    fun theOverridePropertyAndItsBuildFieldExistOnlyInTheDebugBuildType() {
        val debug = buildTypeBlock("debug")
        val release = buildTypeBlock("release")
        assertTrue("TOR_MODULE_BASE_URL" in debug, "the debug build type defines the field")
        assertFalse("TOR_MODULE_BASE_URL" in release || "torModuleBaseUrl" in release, "the release build type must not know the override")

        val outside = buildScript.replace(debug, "")
        assertFalse("TOR_MODULE_BASE_URL" in outside, "TOR_MODULE_BASE_URL outside the debug build type")
        assertEquals(0, Regex("""\$\{?torModuleBaseUrl""").findAll(outside).count(), "the property's value may be used only inside the debug build type")
        assertEquals(0, Regex("""buildConfigField\([^)]*torModuleBaseUrl""").findAll(outside).count(), "no other build field may carry the override")
        assertTrue("providers.gradleProperty(\"torModuleBaseUrl\")" in buildScript, "the property is read through Gradle's provider API")
    }

    @Test
    fun noMainOrReleaseSourceReadsTheOverrideDirectly() {
        for (set in listOf("main", "release", "github", "play")) {
            for (f in kotlinFiles(set)) {
                val text = stripKotlinComments(f.readText())
                assertFalse("TOR_MODULE_BASE_URL" in text, "${f.name} reads the debug-only build field")
            }
        }
    }



    @Test
    fun theApkExcludesLibtorAndNeverDependsOnTheAar() {
        assertTrue(Regex("""jniLibs\s*\{[^}]*excludes\s*\+=\s*"\*\*/libtor\.so"""").containsMatchIn(buildScript), "packaging.jniLibs must exclude **/libtor.so")
        assertFalse("info.guardianproject" in buildScript, "the app must not depend on the tor-android artifact")
        assertFalse(Regex("""libs\.tor\.android""").containsMatchIn(buildScript), "the app must not use the tor-android catalog entry")
        assertTrue(Regex("""implementation\(project\(":android:tor-host"\)\)""").containsMatchIn(buildScript), "the verified loader, store and pins come from :android:tor-host")
    }

    @Test
    fun onlyTorHostEverLoadsALibraryAndTheAppNeverDoes() {
        for (set in listOf("main", "debug", "release", "github", "play")) {
            for (f in kotlinFiles(set)) {
                val text = stripKotlinComments(f.readText())
                assertFalse(Regex("""System\.(load|loadLibrary)\(|Runtime\.getRuntime\(\)\.load""").containsMatchIn(text), "${f.name} loads native code; only :android:tor-host may, after verification")
            }
        }
    }

    @Test
    fun theLocalFileImportIsDebugOnly() {
        assertTrue(kotlinFiles("debug").any { "tor-module-import" in it.readText() })
        for (set in listOf("main", "release", "github", "play")) {
            assertFalse(kotlinFiles(set).any { "TOR_MODULE_IMPORT_DIR" in it.readText() || "tor-module-import" in it.readText() }, "the local import must not exist in $set")
        }
    }

    private fun buildTypeBlock(name: String): String {
        val types = buildScript.indexOf("buildTypes")
        check(types >= 0) { "no buildTypes block" }
        val start = Regex("""\b$name\s*\{""").find(buildScript, types)?.range?.last ?: error("no $name build type")
        var depth = 1
        var i = start + 1
        while (depth > 0) {
            when (buildScript[i]) { '{' -> depth++; '}' -> depth-- }
            i++
        }
        return buildScript.substring(start, i)
    }
}
