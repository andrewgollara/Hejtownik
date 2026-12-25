package pl.hejtownik.android.route

import pl.hejtownik.android.R
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TorModuleTextsTest {

    private val strings = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml").readText()

    private fun text(name: String) = Regex("""<string name="$name"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).find(strings)?.groupValues?.get(1) ?: error("no string $name")

    @Test
    fun everyStateHasALineOfItsOwnAndHiddenHasNone() {
        assertNull(moduleLine(TorModuleState.Hidden))
        val states = listOf(
            TorModuleState.Checking, TorModuleState.UnsupportedPhone, TorModuleState.NotInstalled(7_500_000), TorModuleState.Outdated(7_500_000),
            TorModuleState.Damaged(7_500_000), TorModuleState.Installed(7_500_000), TorModuleState.Downloading(1_000_000, 7_500_000),
        )
        val lines = states.map { checkNotNull(moduleLine(it)) }
        assertEquals(lines.size, lines.toSet().size, "two states share one line")
    }

    @Test
    fun theFailuresSayWhatHappenedAndAWrongFileIsSaidToBeRemoved() {
        assertEquals(RouteLine(R.string.route_module_fail_network), moduleLine(TorModuleState.Failed(TorInstallFailure.NetworkFailed, 1)))
        assertEquals(RouteLine(R.string.route_module_fail_bad), moduleLine(TorModuleState.Failed(TorInstallFailure.BadDigest, 1)))
        assertEquals(RouteLine(R.string.route_module_fail_bad), moduleLine(TorModuleState.Failed(TorInstallFailure.BadSize, 1)))
        assertNotEquals(moduleLine(TorModuleState.Failed(TorInstallFailure.NotPublished, 1)), moduleLine(TorModuleState.Failed(TorInstallFailure.NetworkFailed, 1)))
        assertNotEquals(moduleLine(TorModuleState.Failed(TorInstallFailure.AddressRefused, 1)), moduleLine(TorModuleState.Failed(TorInstallFailure.NetworkFailed, 1)))
        assertEquals("Pobrany moduł nie przeszedł sprawdzenia i został usunięty.", text("route_module_fail_bad"))
        assertEquals("Moduł Tora wymaga aktualizacji.", text("route_module_outdated"))
    }

    @Test
    fun sizesAreDrawnInMegabytesWithThePolishComma() {
        assertEquals("7,2 MB", formatMegabytes(7_508_592))
        assertEquals("0,0 MB", formatMegabytes(0))
        assertEquals(RouteLine(R.string.route_module_installed, listOf("7,2 MB")), moduleLine(TorModuleState.Installed(7_508_592)))
        assertEquals(RouteLine(R.string.route_module_downloading, listOf("1,0 MB", "7,2 MB")), moduleLine(TorModuleState.Downloading(1_048_576, 7_508_592)))
    }

    @Test
    fun theConsentNamesGithubAndThatItSeesThePhonesAddressAndPromisesOnlyWhatIsDone() {
        val consent = text("route_module_consent_text")
        assertTrue("GitHub" in consent && "adres IP tego telefonu" in consent, consent)
        assertTrue("sumę kontrolną" in consent, "the integrity check is the checksum")
        assertTrue("podpis" !in consent.lowercase(), "there is no signature: the text must not promise one")
        assertTrue("około %1\$s" in consent, "it names the size")
        assertTrue("zanim cokolwiek uruchomię" in consent)
    }

    @Test
    fun theRemovalQuestionIsTheSpecsAndTheDefaultAnswerIsRemove() {
        assertEquals("Usunąć też moduł Tora?", text("route_module_remove_title"))
        assertEquals("Usuń", text("route_module_remove_ok"))
        assertEquals("Zachowaj", text("route_module_remove_keep"))
    }
}
