package pl.hejtownik.android.ui.route

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.stripKotlinComments
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteCheck
import pl.hejtownik.android.route.RouteSettingsUi
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.android.route.RouteView
import pl.hejtownik.android.route.wg.WgImportUi
import pl.hejtownik.android.route.wg.WgReject
import pl.hejtownik.android.route.wg.WgRejectKind
import pl.hejtownik.android.route.wg.WgSetup
import pl.hejtownik.android.route.wg.WgSummary
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class RouteSettingsWireGuardScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val summary = WgSummary(
        endpoint = "vpn.example.test:51820",
        publicKey = "cHVibGljLWtleS1mb3ItdGVzdHMtb25seS0wMDAwMDA=",
        dns = listOf("10.8.0.1"),
        allowedIps = listOf("0.0.0.0/0", "::/0"),
    )

    private fun ui(
        mode: RouteMode = RouteMode.Off,
        state: RouteState = RouteState.Off,
        setup: WgSetup = WgSetup.None,
        wgImport: WgImportUi? = null,
        check: RouteCheck? = null,
        wg: RouteAvailability = if (setup is WgSetup.Saved) RouteAvailability.Available else RouteAvailability.Unavailable(RouteUnavailable.NoConfig),
    ) = RouteSettingsUi(
        view = RouteView(mode, state),
        tor = RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion),
        wireGuard = wg,
        checkResult = check,
        wgSetup = setup,
        wgImport = wgImport,
    )

    private fun show(state: RouteSettingsUi, calls: MutableList<String> = mutableListOf()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            RouteSettingsContent(
                state = state,
                onSelect = { calls += "select:$it" },
                onDisable = { calls += "disable" },
                onRetry = { calls += "retry" },
                onCheck = { calls += "check" },
                onImportText = { calls += "import:$it" },
                onPickFile = { calls += "file" },
                onConfirmImport = { calls += "confirm" },
                onCancelImport = { calls += "cancel" },
                onDeleteConfig = { calls += "delete" },
                onConsent = { calls += "consent" },
            )
        }
    }

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))

    @Test
    fun withNothingImportedTheSectionExplainsAndOffersPasteAndFileAndWireGuardIsNotChoosable() {
        val calls = mutableListOf<String>()
        show(ui(), calls)
        compose.onNodeWithText("WireGuard").assertIsNotEnabled()
        compose.onNodeWithText("Najpierw zaimportuj konfigurację WireGuard (niżej).").assertIsDisplayed()
        scrollTo("Nie zaimportowano konfiguracji")
        compose.onNodeWithText("Nie zaimportowano konfiguracji", substring = true).assertIsDisplayed()
        scrollTo("Z pliku")
        compose.onNodeWithText("Wklej konfigurację").assertExists()
        compose.onNodeWithText("Z pliku").assertIsDisplayed().performClick()
        assertEquals(listOf("file"), calls)
        compose.onNodeWithText("Usuń konfigurację").assertDoesNotExist()
    }

    @Test
    fun theRequirementsAreStatedBeforeAnythingIsPasted() {
        show(ui())
        scrollTo("AllowedIPs z 0.0.0.0/0 i ::/0")
        compose.onNodeWithText("AllowedIPs z 0.0.0.0/0 i ::/0", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Skrypty (PreUp, PostUp, PreDown, PostDown) są odrzucane", substring = true).assertIsDisplayed()
    }

    @Test
    fun aSavedConfigurationShowsEndpointPublicKeyDnsAndAllowedIpsAndNeverAKeyOfTheOtherKind() {
        val calls = mutableListOf<String>()
        show(ui(setup = WgSetup.Saved(summary)), calls)
        scrollTo("Serwer: vpn.example.test:51820")
        compose.onNodeWithText("Serwer: vpn.example.test:51820").assertIsDisplayed()
        compose.onNodeWithText("Klucz publiczny serwera: ${summary.publicKey}").assertIsDisplayed()
        compose.onNodeWithText("DNS: 10.8.0.1").assertIsDisplayed()
        compose.onNodeWithText("AllowedIPs: 0.0.0.0/0, ::/0").assertIsDisplayed()
        scrollTo("Klucz prywatny jest zapisany")
        compose.onNodeWithText("Klucz prywatny jest zapisany", substring = true).assertIsDisplayed()
        scrollTo("Usuń konfigurację")
        compose.onNodeWithText("Usuń konfigurację").performClick()
        assertEquals(emptyList(), calls, "one tap only asks")
        compose.onNodeWithText("Usunąć konfigurację?").assertIsDisplayed()
        compose.onNodeWithText("Klucz prywatny zostanie usunięty z telefonu", substring = true).assertIsDisplayed()
        compose.onNodeWithText("WireGuard jest teraz włączony", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Usuń").performClick()
        assertEquals(listOf("delete"), calls)
        compose.onNodeWithText("Usunąć konfigurację?").assertDoesNotExist()
    }

    @Test
    fun cancellingTheDeleteQuestionDeletesNothing() {
        val calls = mutableListOf<String>()
        show(ui(setup = WgSetup.Saved(summary)), calls)
        scrollTo("Usuń konfigurację")
        compose.onNodeWithText("Usuń konfigurację").performClick()
        compose.onNodeWithText("Anuluj").performClick()
        assertEquals(emptyList(), calls)
        compose.onNodeWithText("Usunąć konfigurację?").assertDoesNotExist()
    }

    @Test
    fun theDeleteQuestionWhileWireGuardIsOnSaysItIsSwitchedOffFirst() {
        val calls = mutableListOf<String>()
        show(ui(mode = RouteMode.WireGuard, state = RouteState.Ready, setup = WgSetup.Saved(summary)), calls)
        scrollTo("Usuń konfigurację")
        compose.onNodeWithText("Usuń konfigurację").performClick()
        compose.onNodeWithText("WireGuard jest teraz włączony", substring = true).assertIsDisplayed()
        assertEquals(emptyList(), calls)
    }

    @Test
    fun theSectionSaysThatOneDnsQueryGoesIntoTheTunnelToStartTheHandshake() {
        show(ui())
        scrollTo("zapytanie DNS")
        compose.onNodeWithText("jedno zapytanie DNS", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Do tego czasu ruch aplikacji jest wstrzymany", substring = true).assertIsDisplayed()
    }



    @Test
    fun theHostHandsThePastedTextOverOnNextAndForgetsItWhenTheDialogEndsEitherWay() {
        val host = stripKotlinComments(File(checkNotNull(System.getProperty("user.dir")), "src/main/kotlin/pl/hejtownik/android/ui/route/RouteSettingsScreen.kt").readText())
        val start = host.indexOf("WireGuardDialogs(")
        val dialogs = host.substring(start, host.indexOf("onConfirmImport", start))
        val dismiss = dialogs.substring(dialogs.indexOf("onDismissPaste"), dialogs.indexOf("onNext"))
        assertTrue("pasting = false" in dismiss && "pasted = \"\"" in dismiss, "cancel closes the dialog and drops the text")
        val next = dialogs.substring(dialogs.indexOf("onNext"))
        assertTrue(next.indexOf("pasted = \"\"") in 0 until next.indexOf("onImportText(text)"), "the text is dropped from the host before it is handed over")

        val savedState = host.replace("import androidx.compose.runtime.saveable.rememberSaveable\n", "").replace("var consent by rememberSaveable { mutableStateOf(false) }", "")
        assertFalse("rememberSaveable" in savedState, "the pasted configuration is not saved with the instance state")
    }

    @Test
    fun thePreviewShowsTheSummaryAndSavesOrDrops() {
        val calls = mutableListOf<String>()
        show(ui(wgImport = WgImportUi.Preview(summary)), calls)
        compose.onNodeWithText("Sprawdź i zapisz").assertIsDisplayed()
        compose.onNodeWithText("Serwer: vpn.example.test:51820").assertIsDisplayed()
        compose.onNodeWithText("Klucz prywatny z konfiguracji zostanie zapisany, ale nie jest pokazywany.").assertIsDisplayed()
        compose.onNodeWithText("Zapisz").performClick()
        compose.onNodeWithText("Odrzuć").performClick()
        assertEquals(listOf("confirm", "cancel"), calls)
    }

    @Test
    fun aRefusalNamesTheRuleAndTheLineAndOffersOnlyToClose() {
        val calls = mutableListOf<String>()
        show(ui(wgImport = WgImportUi.Rejected(WgReject(WgRejectKind.Script, line = 5))), calls)
        compose.onNodeWithText("Konfiguracja odrzucona").assertIsDisplayed()
        compose.onNodeWithText("Konfiguracja zawiera skrypt", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Wiersz 5.").assertIsDisplayed()
        compose.onNodeWithText("Zapisz").assertDoesNotExist()
        compose.onNodeWithText("Zamknij").performClick()
        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun aRefusalWithoutALineShowsNoLine() {
        show(ui(wgImport = WgImportUi.Rejected(WgReject(WgRejectKind.NotFullTunnelV6))))
        compose.onNodeWithText("AllowedIPs musi zawierać ::/0", substring = true).assertIsDisplayed()
        compose.onNode(hasText("Wiersz", substring = true)).assertDoesNotExist()
    }

    @Test
    fun aConfigurationTheStoreDidNotKeepAndAFileThatCouldNotBeReadAreSaidSo() {
        show(ui(wgImport = WgImportUi.NotSaved))
        compose.onNodeWithText("Nie udało się zapisać konfiguracji w zabezpieczonym magazynie telefonu.").assertIsDisplayed()
    }

    @Test
    fun anUnreadableFileIsSaidSo() {
        show(ui(wgImport = WgImportUi.Unreadable))
        compose.onNodeWithText("Nie udało się odczytać pliku.").assertIsDisplayed()
    }

    @Test
    fun whenConsentIsNeededTheExplanationComesFirstAndThenTheButtonThatStartsTheSystemDialog() {
        val calls = mutableListOf<String>()
        show(ui(mode = RouteMode.WireGuard, state = RouteState.Blocked(RouteBlock.ConsentNeeded), setup = WgSetup.Saved(summary)), calls)
        scrollTo("Zgoda systemu na VPN")
        compose.onNodeWithText("Zgoda systemu na VPN").assertIsDisplayed()
        compose.onNodeWithText("WireGuard zastąpi inne VPN na telefonie", substring = true).assertIsDisplayed()
        scrollTo("Zezwól na VPN")
        compose.onNodeWithText("Zezwól na VPN").performClick()
        assertEquals(listOf("consent"), calls)
    }

    @Test
    fun theConsentBlockIsNotThereWhenConsentIsNotWhatIsMissing() {
        show(ui(mode = RouteMode.WireGuard, state = RouteState.Blocked(RouteBlock.TunnelDown), setup = WgSetup.Saved(summary)))
        compose.onNodeWithText("Zezwól na VPN").assertDoesNotExist()
    }

    @Test
    fun theCheckShowsTheHandshakeTheCountersAndThatNothingWasSent() {
        show(ui(mode = RouteMode.WireGuard, state = RouteState.Ready, setup = WgSetup.Saved(summary), check = RouteCheck.Handshake(5, 1024, 12)))
        scrollTo("Ostatni handshake")
        compose.onNodeWithText("Ostatni handshake z serwerem: 5 s temu.").assertIsDisplayed()
        compose.onNodeWithText("Odebrano 1,0 KB, wysłano 12 B.").assertIsDisplayed()
        compose.onNodeWithText("To sprawdzenie niczego nie wysyła do internetu.").assertIsDisplayed()
    }

    @Test
    fun theOneVpnAtATimeNoteIsThereNextToTheOperatorNote() {
        show(ui())
        scrollTo("Android pozwala na jedno VPN naraz")
        compose.onNodeWithText("Android pozwala na jedno VPN naraz", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Nazwę serwera telefon zamienia na adres poza tunelem", substring = true).assertIsDisplayed()
    }
}
