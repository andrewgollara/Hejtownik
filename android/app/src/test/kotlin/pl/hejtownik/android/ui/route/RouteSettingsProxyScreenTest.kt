package pl.hejtownik.android.ui.route

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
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
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.android.route.RouteView
import pl.hejtownik.android.route.proxyRejectRes
import pl.hejtownik.android.route.proxy.ProxyEditUi
import pl.hejtownik.android.route.proxy.ProxyEndpoint
import pl.hejtownik.android.route.proxy.ProxyRejectKind
import pl.hejtownik.android.route.proxy.ProxySetup
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class RouteSettingsProxyScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val notThere = RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion)

    private fun playUi(
        mode: RouteMode = RouteMode.Off,
        state: RouteState = RouteState.Off,
        setup: ProxySetup = ProxySetup.None,
        edit: ProxyEditUi = ProxyEditUi.None,
    ) = RouteSettingsUi(
        view = RouteView(mode, state),
        tor = notThere,
        wireGuard = notThere,
        proxy = if (setup is ProxySetup.Saved) RouteAvailability.Available else RouteAvailability.Unavailable(RouteUnavailable.NoProxy),
        proxySetup = setup,
        proxyEdit = edit,
        offersTor = false,
        offersWireGuard = false,
    )

    private fun show(state: RouteSettingsUi, calls: MutableList<String> = mutableListOf()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            RouteSettingsContent(
                state = state,
                onSelect = { calls += "select:$it" },
                onDisable = { calls += "disable" },
                onRetry = { calls += "retry" },
                onCheck = { calls += "check" },
                onSaveProxy = { calls += "save:$it" },
                onConfirmProxy = { calls += "confirm" },
                onCancelProxyEdit = { calls += "cancel" },
                onDeleteProxy = { calls += "delete" },
            )
        }
    }

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))

    @Test
    fun aBuildWithoutTorAndWireGuardOffersOnlyOffAndTheProxy() {
        show(playUi())
        compose.onNodeWithText("Wyłączone").assertIsDisplayed()
        compose.onNodeWithText("Serwer pośredniczący (SOCKS5)", useUnmergedTree = false).assertExists()
        assertEquals(0, compose.onAllNodes(hasText("Tor")).fetchSemanticsNodes().size, "no Tor row, no Tor text on the screen")
        for (text in listOf("przez sieć Tor", "adresów Tora", "Pobierz Tora", "moduł Tora")) {
            assertEquals(0, compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size, text)
        }
        assertEquals(0, compose.onAllNodes(hasText("WireGuard", substring = true)).fetchSemanticsNodes().size, "no WireGuard row, section or note")
        assertEquals(0, compose.onAllNodes(hasText("Cloudflare", substring = true)).fetchSemanticsNodes().size, "no Tor-only note")
    }

    @Test
    fun theProxyRowCannotBeChosenUntilAnAddressIsSaved() {
        val calls = mutableListOf<String>()
        show(playUi(), calls)
        compose.onNodeWithText("Serwer pośredniczący (SOCKS5)").assertIsNotEnabled()
        scrollTo("Najpierw wpisz adres")
        compose.onNodeWithText("Najpierw wpisz adres serwera (niżej).").assertIsDisplayed()
        compose.onNodeWithText("Serwer pośredniczący (SOCKS5)").performClick()
        assertEquals(emptyList(), calls, "a disabled row hands nothing over")
    }

    @Test
    fun aSavedProxyCanBeChosenAndItsAddressIsShown() {
        val calls = mutableListOf<String>()
        show(playUi(setup = ProxySetup.Saved(ProxyEndpoint("127.0.0.1", 9050))), calls)
        compose.onNodeWithText("Serwer pośredniczący (SOCKS5)").assertIsEnabled().performClick()
        assertEquals(listOf("select:Proxy"), calls)
        scrollTo("Zapisany adres: 127.0.0.1:9050")
        compose.onNodeWithText("Zapisany adres: 127.0.0.1:9050").assertIsDisplayed()
    }

    @Test
    fun typingAnAddressAndSavingHandsTheTextOverOnceAndClearsTheField() {
        val calls = mutableListOf<String>()
        show(playUi(), calls)
        scrollTo("Adres i port")
        compose.onNodeWithText("Zapisz adres").assertIsNotEnabled()
        compose.onNodeWithText("Adres i port (adres:port)").performTextInput("127.0.0.1:9050")
        compose.onNodeWithText("Zapisz adres").assertIsEnabled().performClick()
        assertEquals(listOf("save:127.0.0.1:9050"), calls)
        compose.onNodeWithText("127.0.0.1:9050").assertDoesNotExist()
        compose.onNodeWithText("Zapisz adres").assertIsNotEnabled()
    }

    @Test
    fun theRulesAndTheLimitsOfTheProxyAreStatedOnTheScreen() {
        show(playUi())
        scrollTo("Wpisz adres IPv4 i port")
        compose.onNodeWithText("Nazwy serwerów nie są przyjmowane", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Nazwa użytkownika i hasło serwera nie są obsługiwane", substring = true).assertIsDisplayed()
        scrollTo("nie sprawdza, czy to serwer SOCKS5")
        compose.onNodeWithText("nie sprawdza, czy to serwer SOCKS5", substring = true).assertIsDisplayed()
    }

    @Test
    fun aFarAddressIsKeptOnlyAfterTheQuestionIsAnswered() {
        val calls = mutableListOf<String>()
        show(playUi(edit = ProxyEditUi.Confirm(ProxyEndpoint("203.0.113.9", 1080))), calls)
        compose.onNodeWithText("Adres spoza telefonu i sieci domowej").assertIsDisplayed()
        compose.onNodeWithText("Adres 203.0.113.9:1080", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Anuluj").performClick()
        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun confirmingTheFarAddressCallsConfirm() {
        val calls = mutableListOf<String>()
        show(playUi(edit = ProxyEditUi.Confirm(ProxyEndpoint("203.0.113.9", 1080))), calls)
        compose.onNodeWithText("Tak, użyj tego adresu").performClick()
        assertEquals(listOf("confirm"), calls)
    }

    @Test
    fun aRefusedAddressSaysWhichRuleItBrokeWithoutRepeatingIt() {
        show(playUi(edit = ProxyEditUi.Rejected(ProxyRejectKind.Credentials)))
        compose.onNodeWithText("Adres odrzucony").assertIsDisplayed()
        compose.onNodeWithText("Wpisz sam adres i port.", substring = true).assertIsDisplayed()
    }

    @Test
    fun everyRefusalDialogNamesItsRuleAndClosingItCancelsTheEdit() {
        val calls = mutableListOf<String>()
        var shown by mutableStateOf<ProxyRejectKind?>(null)
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                shown?.let { ProxyDialogs(state = playUi(edit = ProxyEditUi.Rejected(it)), onConfirm = { calls += "confirm" }, onCancel = { calls += "cancel" }) }
            }
        }
        for (kind in ProxyRejectKind.entries) {
            calls.clear()
            val text = ApplicationProvider.getApplicationContext<Application>().getString(proxyRejectRes(kind))
            shown = kind
            compose.waitForIdle()
            compose.onNodeWithText("Adres odrzucony").assertIsDisplayed()
            compose.onNodeWithText(text, substring = true).assertIsDisplayed()
            compose.onNodeWithText("Zamknij").performClick()
            assertEquals(listOf("cancel"), calls, "$kind")
            shown = null
            compose.waitForIdle()
        }
    }

    @Test
    fun aStoreThatCouldNotKeepTheValueSaysSo() {
        val calls = mutableListOf<String>()
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ProxyDialogs(state = playUi(edit = ProxyEditUi.NotSaved), onConfirm = { calls += "confirm" }, onCancel = { calls += "cancel" })
            }
        }
        compose.onNodeWithText("Nie udało się zapisać adresu.").assertIsDisplayed()
        compose.onNodeWithText("Zamknij").performClick()
        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun aSavedValueThatCannotBeUsedAnymoreIsSaidSoAndOffersToDeleteIt() {
        val calls = mutableListOf<String>()
        show(playUi(setup = ProxySetup.Invalid), calls)
        scrollTo("Zapisany adres jest nieprawidłowy")
        compose.onNodeWithText("Zapisany adres jest nieprawidłowy", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Serwer pośredniczący (SOCKS5)").assertIsNotEnabled()
    }

    @Test
    fun aFailedProxyShowsTheReasonAndBothWaysOut() {
        val calls = mutableListOf<String>()
        show(playUi(mode = RouteMode.Proxy, state = RouteState.Blocked(RouteBlock.Failed(RouteFailure.ProxyUnreachable)), setup = ProxySetup.Saved(ProxyEndpoint("127.0.0.1", 9050))), calls)
        scrollTo("Spróbuj ponownie")
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        compose.onNodeWithText("Wyłącz").performClick()
        assertEquals(listOf("retry", "disable"), calls)
    }

    @Test
    fun theReadyLineClaimsNoMoreThanAnAnsweringAddress() {
        show(playUi(mode = RouteMode.Proxy, state = RouteState.Ready, setup = ProxySetup.Saved(ProxyEndpoint("127.0.0.1", 9050))))
        compose.onNodeWithText("adres odpowiada", substring = true).assertIsDisplayed()
        compose.onNodeWithText("nie sprawdzono, czy to serwer SOCKS5", substring = true).assertIsDisplayed()
    }

    @Test
    fun deletingAnAddressIsOfferedOnlyWhenOneIsSaved() {
        val calls = mutableListOf<String>()
        show(playUi(setup = ProxySetup.Saved(ProxyEndpoint("10.0.0.2", 1080))), calls)
        scrollTo("Usuń adres")
        compose.onNodeWithText("Usuń adres").performClick()
        assertEquals(listOf("delete"), calls)
    }

    @Test
    fun theGithubScreenKeepsAllItsRowsAndAddsTheProxy() {
        show(RouteSettingsUi(view = RouteView(RouteMode.Off, RouteState.Off), tor = RouteAvailability.Available, wireGuard = RouteAvailability.Available))
        compose.onNodeWithText("Tor").assertIsDisplayed()
        compose.onNodeWithText("WireGuard").assertIsDisplayed()
        compose.onNodeWithText("Serwer pośredniczący (SOCKS5)").assertIsDisplayed()
    }
}
