package pl.hejtownik.android.ui.route

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteSettingsUi
import pl.hejtownik.android.route.RouteView
import pl.hejtownik.android.route.TorInstallFailure
import pl.hejtownik.android.route.TorModuleState
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class TorModuleBlockTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val size = 7_508_592L

    private fun ui(module: TorModuleState, mode: RouteMode = RouteMode.Off, ask: Boolean = false) =
        RouteSettingsUi(RouteView(mode, if (mode == RouteMode.Off) RouteState.Off else RouteState.Blocked(pl.hejtownik.core.route.RouteBlock.Switching)),
            RouteAvailability.Available, RouteAvailability.Available, module = module, askRemoval = ask)

    private fun show(state: RouteSettingsUi, calls: MutableList<String> = mutableListOf()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            RouteSettingsContent(
                state = state,
                onSelect = {},
                onDisable = {},
                onRetry = {},
                onCheck = {},
                onDownloadModule = { calls += "download" },
                onCancelDownload = { calls += "cancel" },
                onRemoveModule = { calls += "remove" },
                onKeepModule = { calls += "keep" },
            )
        }
    }

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))

    @Test
    fun aBuildWithoutTheInstallerShowsNoModuleRow() {
        show(ui(TorModuleState.Hidden))
        compose.onNodeWithText("Moduł Tora").assertDoesNotExist()
        compose.onNodeWithText("Pobierz Tora").assertDoesNotExist()
    }

    @Test
    fun theTapOnPobierzToraOnlyOpensTheConsentAndNothingIsRequestedBeforeItIsConfirmed() {
        val calls = mutableListOf<String>()
        show(ui(TorModuleState.NotInstalled(size)), calls)
        scrollTo("Moduł Tora: nie pobrano")
        compose.onNodeWithText("Moduł Tora: nie pobrano (około 7,2 MB).").assertIsDisplayed()
        compose.onNodeWithText("Pobierz Tora").assertIsEnabled().performClick()
        assertEquals(emptyList(), calls, "the tap alone downloads nothing")
        compose.onNodeWithText("Pobrać moduł Tora?").assertIsDisplayed()
        compose.onNodeWithText("GitHub zobaczy adres IP tego telefonu", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Pobiorę moduł Tora (około 7,2 MB) ze strony wydań projektu na GitHubie", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Pobierz").performClick()
        assertEquals(listOf("download"), calls)
        compose.onNodeWithText("Pobrać moduł Tora?").assertDoesNotExist()
    }

    @Test
    fun cancellingTheConsentDownloadsNothing() {
        val calls = mutableListOf<String>()
        show(ui(TorModuleState.NotInstalled(size)), calls)
        scrollTo("Pobierz Tora")
        compose.onNodeWithText("Pobierz Tora").performClick()
        compose.onNodeWithText("Anuluj").performClick()
        assertEquals(emptyList(), calls)
        compose.onNodeWithText("Pobrać moduł Tora?").assertDoesNotExist()
    }

    @Test
    fun theDownloadShowsProgressAndCancelCallsCancel() {
        val calls = mutableListOf<String>()
        show(ui(TorModuleState.Downloading(1_048_576, size)), calls)
        scrollTo("Pobieranie modułu Tora")
        compose.onNodeWithText("Pobieranie modułu Tora: 1,0 MB z 7,2 MB").assertIsDisplayed()
        compose.onNodeWithText("Anuluj").performClick()
        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun anInstalledModuleShowsItsSizeAndCanBeRemovedWhileTorIsNotInForce() {
        val calls = mutableListOf<String>()
        show(ui(TorModuleState.Installed(size)), calls)
        scrollTo("Moduł Tora: pobrano")
        compose.onNodeWithText("Moduł Tora: pobrano, 7,2 MB.").assertIsDisplayed()
        compose.onNodeWithText("Usuń moduł").assertIsEnabled().performClick()
        assertEquals(listOf("remove"), calls)
    }

    @Test
    fun theModuleCannotBeRemovedWhileTorIsInForce() {
        show(ui(TorModuleState.Installed(size), mode = RouteMode.Tor))
        scrollTo("Moduł Tora: pobrano")
        compose.onNodeWithText("Usuń moduł").assertIsNotEnabled()
        compose.onNodeWithText("Najpierw wyłącz Tora, żeby usunąć moduł.").assertIsDisplayed()
    }

    @Test
    fun downloadingIsRefusedWhileWireGuardCarriesTheApp() {
        show(ui(TorModuleState.NotInstalled(size), mode = RouteMode.WireGuard))
        scrollTo("Pobierz Tora")
        compose.onNodeWithText("Pobierz Tora").assertIsNotEnabled()
        compose.onNodeWithText("Przy włączonym WireGuardzie pobieranie jest zablokowane.", substring = true).assertIsDisplayed()
    }

    @Test
    fun anAppUpdateWithANewPinSaysTheModuleNeedsAnUpdateAndWaitsForTheTap() {
        val calls = mutableListOf<String>()
        show(ui(TorModuleState.Outdated(size)), calls)
        scrollTo("Moduł Tora wymaga aktualizacji.")
        compose.onNodeWithText("Moduł Tora wymaga aktualizacji.").assertIsDisplayed()
        assertEquals(emptyList(), calls, "nothing is downloaded by itself")
        compose.onAllNodesWithText("Pobierz")[0].performClick()
        compose.onNodeWithText("Pobrać moduł Tora?").assertIsDisplayed()
    }

    @Test
    fun aDamagedModuleCanBeDownloadedAgainOrRemoved() {
        show(ui(TorModuleState.Damaged(size)))
        scrollTo("uszkodzony")
        compose.onNodeWithText("Pobierz ponownie").assertIsEnabled()
        compose.onNodeWithText("Usuń moduł").assertIsEnabled()
    }

    @Test
    fun everyFailureHasItsOwnCalmLineAndAnotherTryOpensTheConsentAgain() {
        val lines = mapOf(
            TorInstallFailure.NetworkFailed to "Nie udało się pobrać modułu Tora.",
            TorInstallFailure.BadDigest to "Pobrany moduł nie przeszedł sprawdzenia i został usunięty.",
            TorInstallFailure.BadSize to "Pobrany moduł nie przeszedł sprawdzenia i został usunięty.",
            TorInstallFailure.NotPublished to "Nie udało się pobrać modułu Tora: tego pliku nie ma w wydaniu na GitHubie.",
            TorInstallFailure.AddressRefused to "Pobieranie przerwane: adres pobierania nie jest adresem GitHuba.",
        )
        var current by mutableStateOf(ui(TorModuleState.Failed(TorInstallFailure.NetworkFailed, size)))
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                RouteSettingsContent(state = current, onSelect = {}, onDisable = {}, onRetry = {}, onCheck = {})
            }
        }
        for ((why, line) in lines) {
            current = ui(TorModuleState.Failed(why, size))
            compose.waitForIdle()
            scrollTo(line)
            compose.onNodeWithText(line).assertIsDisplayed()
            compose.onNodeWithText("Spróbuj ponownie").performClick()
            compose.onNodeWithText("Pobrać moduł Tora?").assertIsDisplayed()
            compose.onNodeWithText("Anuluj").performClick()
            compose.waitForIdle()
        }
    }

    @Test
    fun anUnsupportedPhoneIsToldSoWithNoButton() {
        show(ui(TorModuleState.UnsupportedPhone))
        scrollTo("Ten telefon nie jest obsługiwany przez moduł Tora.")
        compose.onNodeWithText("Ten telefon nie jest obsługiwany przez moduł Tora.").assertIsDisplayed()
        compose.onNodeWithText("Pobierz Tora").assertDoesNotExist()
    }

    @Test
    fun theRemovalQuestionIsAskedWithRemoveAsTheConfirmingAnswer() {
        val calls = mutableListOf<String>()
        show(ui(TorModuleState.Installed(size), ask = true), calls)
        compose.onNodeWithText("Usunąć też moduł Tora?").assertIsDisplayed()
        compose.onNodeWithText("Moduł zajmuje około 7,2 MB.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Usuń").performClick()
        assertEquals(listOf("remove"), calls)
    }

    @Test
    fun keepingTheModuleAnswersTheQuestionWithoutRemoving() {
        val calls = mutableListOf<String>()
        show(ui(TorModuleState.Installed(size), ask = true), calls)
        compose.onNodeWithText("Zachowaj").performClick()
        assertEquals(listOf("keep"), calls)
    }
}
