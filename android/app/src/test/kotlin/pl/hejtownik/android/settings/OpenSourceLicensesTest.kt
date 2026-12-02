package pl.hejtownik.android.settings

import pl.hejtownik.designsystem.markdown.safeExternalUrlOrNull
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpenSourceLicensesTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val repoRoot = checkNotNull(checkNotNull(appDir.parentFile).parentFile)

    @Test
    fun everyEntryNamesItsLicenceAndPointsToAnHttpsPage() {
        assertTrue(OpenSourceLicenses.isNotEmpty())
        for (entry in OpenSourceLicenses) {
            assertTrue(entry.name.isNotBlank() && entry.licence.isNotBlank(), "$entry")
            assertTrue(entry.url.startsWith("https://"), "${entry.name}: ${entry.url}")
            assertEquals(entry.url, safeExternalUrlOrNull(entry.url), "${entry.name}: the address must pass the same check every link goes through")
            assertTrue(entry.groups.all { it.isNotBlank() }, entry.name)
        }
    }

    @Test
    fun noLibraryIsListedTwiceAndEveryGroupBelongsToOneEntry() {
        assertEquals(OpenSourceLicenses.size, OpenSourceLicenses.map { it.name }.toSet().size, "a library listed twice")
        val groups = OpenSourceLicenses.flatMap { it.groups }
        assertEquals(groups.size, groups.toSet().size, "a Maven group claimed by two entries")
    }

    @Test
    fun theListIsSortedByNameSoThePersonCanFindOne() {
        val names = OpenSourceLicenses.map { it.name }
        assertEquals(names.sortedBy { it.lowercase() }, names)
    }

    private fun catalog(): Map<String, String> {
        val text = File(repoRoot, "gradle/libs.versions.toml").readText()
        val libraries = text.substringAfter("[libraries]").substringBefore("\n[")
        return Regex("""(?m)^([A-Za-z0-9_-]+)\s*=\s*\{[^}]*module\s*=\s*"([^"]+)"""").findAll(libraries)
            .associate { it.groupValues[1] to it.groupValues[2].substringBefore(':') }
    }

    private fun shippedAliases(buildFile: String): Set<String> =
        Regex("""(?m)^\s*(?:implementation|api)\(libs\.([A-Za-z0-9.]+)\)""").findAll(File(repoRoot, buildFile).readText())
            .map { it.groupValues[1].replace('.', '-') }.toSet()

    @Test
    fun everyLibraryTheAppShipsIsOnTheList() {
        val groupOf = catalog()
        assertTrue(groupOf.isNotEmpty(), "the version catalog was not read")
        val aliases = shippedAliases("android/app/build.gradle.kts") + shippedAliases("android/designsystem/build.gradle.kts") + shippedAliases("core/build.gradle.kts")
        assertTrue(aliases.size > 15, "the build files were not read: $aliases")
        val covered = OpenSourceLicenses.flatMap { it.groups }
        val missing = aliases.mapNotNull { alias -> groupOf[alias]?.takeIf { group -> covered.none { group == it || group.startsWith("$it.") } } }
        assertEquals(emptyList(), missing.distinct(), "a library the app ships is not on the licences screen: add it to OpenSourceLicenses.kt")
    }

    private fun rawFile(font: FontLicense): File = File(appDir, "src/main/res/raw/ofl_${font.name.lowercase().replace(' ', '_')}.txt")

    @Test
    fun everyBundledFontShowsItsCopyrightNoticeAndTheFullOflText() {
        assertEquals(listOf("Bricolage Grotesque", "Roboto Flex"), FontLicenses.map { it.name })
        for (font in FontLicenses) {
            assertTrue(font.copyright.startsWith("Copyright "), font.name)
            assertEquals("SIL Open Font License 1.1", font.licence)
            assertEquals(font.url, safeExternalUrlOrNull(font.url), "${font.name}: the address must pass the same check every link goes through")
            val file = rawFile(font)
            assertTrue(file.exists(), "${font.name}: the OFL text is missing at ${file.path}")
            val text = file.readText()
            assertTrue(text.startsWith(font.copyright), "${font.name}: the file begins with the upstream copyright line")
            assertTrue("SIL OPEN FONT LICENSE Version 1.1" in text && "PERMISSION & CONDITIONS" in text && "DISCLAIMER" in text, "${font.name}: the whole licence text")
        }
    }

    @Test
    fun theBundledFontFilesAreTheOnesTheNoticesAreFor() {
        val fonts = File(repoRoot, "android/designsystem/src/main/res/font").listFiles().orEmpty().map { it.name }.sorted()
        assertEquals(listOf("bricolage_grotesque_variable.ttf", "roboto_flex_variable.ttf"), fonts, "a font added to the design system needs its OFL text on the licences screen")
        assertTrue(File(repoRoot, "android/designsystem/src/main/res/font").listFiles().orEmpty().sumOf { it.length() } < 250_000, "the bundled fonts stay under 250 KB in total")
    }
}
