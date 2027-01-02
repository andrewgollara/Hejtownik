package pl.hejtownik.android.mute

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MuteGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val main = File(appDir, "src/main/kotlin/pl/hejtownik/android")

    private fun source(file: File) = stripKotlinComments(file.readText())

    @Test
    fun theMuteFileIsOutOfCloudBackupAndDeviceTransferAndBackupRules() {
        assertEquals("hejtownik_mute", DataStoreMuteList.FILE)
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val rules = File(appDir, "src/main/res/xml/$name").readText()
            assertTrue("datastore/hejtownik_mute.preferences_pb" in rules, "$name must exclude the mute list")
            assertTrue("datastore/hejtownik_mute.preferences_pb.tmp" in rules, "$name must exclude its .tmp sibling")
        }
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        val excludes = Regex("""<exclude\s+domain="file"\s+path="datastore/hejtownik_mute\.preferences_pb"\s*/>""")
        assertEquals(2, excludes.findAll(extraction).count(), "excluded from cloud-backup AND device-transfer")
    }

    @Test
    fun theMuteListIsNotInTheSettingsFileThatCouldBeBackedUp() {
        val settings = source(File(main, "settings/DataStoreLocalSettings.kt"))
        assertFalse("mute" in settings.lowercase(), "the mute list lives in a file of its own")
    }

    @Test
    fun theMutePackageHasNoNetworkAndNoLogging() {
        val files = File(main, "mute").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(files.isNotEmpty())
        val forbidden = listOf("okhttp", "io.ktor", "pl.hejtownik.core.api", "pl.hejtownik.core.repo", "android.util.Log", "Log.", "println", "Timber", "printStackTrace")
        for (file in files) {
            val text = source(file)
            for (word in forbidden) assertFalse(word in text, "${file.name} must not use $word")
        }
    }

    @Test
    fun nothingThatLogsOutOrResetsTheAccountKnowsTheList() {
        for (name in listOf("account", "root", "login")) {
            File(main, name).walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                assertFalse("MuteListStore" in source(file) || "DataStoreMuteList" in source(file), "${file.name}: a logout must not touch the mute list")
            }
        }
    }

    @Test
    fun onlyTheOptInOwnersPassTheListToTheLoader() {
        val owners = main.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { Regex("""PostListLoader\(""").containsMatchIn(source(it)) && Regex("""mute\s*=""").containsMatchIn(source(it)) }
            .map { it.name }.toSet()
        assertEquals(setOf("FeedViewModel.kt", "TagViewModel.kt", "CommunityPostsViewModel.kt"), owners)
    }

    @Test
    fun theHiddenPostsShareTheMuteFileAndNoOtherFileKnowsThem() {
        assertTrue("hidden_posts" in source(File(main, "mute/DataStoreMuteList.kt")))
        val others = main.walkTopDown().filter { it.isFile && it.extension == "kt" && it.parentFile.name != "mute" }
        for (file in others) assertFalse("hidden_posts" in source(file), "${file.name} must not store the hidden posts")
    }

    @Test
    fun theHiddenPostsAreNeverWrittenToALogOrSentAnywhere() {
        val loader = source(File(main, "feed/PostListLoader.kt"))
        for (word in listOf("android.util.Log", "Log.", "println", "Timber")) assertFalse(word in loader, "the loader must not use $word")
    }
}
