package pl.hejtownik.android.ui.route

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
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
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteCheck
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.RouteSettingsUi
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.android.route.RouteView
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class RouteSettingsScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val notThere = RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion)

    private fun ui(mode: RouteMode = RouteMode.Off, state: RouteState = RouteState.Off, tor: RouteAvailability = notThere, wg: RouteAvailability = notThere, asked: Boolean = false) =
        RouteSettingsUi(RouteView(mode, state), tor, wg, if (asked) RouteCheck.NotAvailable else null)

    private fun show(state: RouteSettingsUi, calls: MutableList<String> = mutableListOf()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            RouteSettingsContent(
                state = state,
                onSelect = { calls += "select:$it" },
                onDisable = { calls += "disable" },
                onRetry = { calls += "retry" },
                onCheck = { calls += "check" },
            )
        }
    }

    private fun scrollTo(text: String, exact: Boolean = false) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = !exact))

    @Test
    fun theThreeModesAreRadiosAndOffIsTheSelectedOneByDefault() {
        show(ui())
        compose.onNodeWithText("Wyłączone").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Tor").assertIsDisplayed()
        compose.onNodeWithText("WireGuard").assertIsDisplayed()
    }

    @Test
    fun theIntroSaysHidesTheAddressAndNotAnonymous() {
        show(ui())
        compose.onNodeWithText("Ukrywa adres IP telefonu przed hejto.pl", substring = true).assertIsDisplayed()
        compose.onNodeWithText("To nie czyni Cię anonimowym", substring = true).assertIsDisplayed()
    }

    @Test
    fun eachModeHasItsOwnExplanation() {
        show(ui(tor = RouteAvailability.Available, wg = RouteAvailability.Available))
        scrollTo("Cały ruch aplikacji idzie przez sieć Tor")
        compose.onNodeWithText("Cały ruch aplikacji idzie przez sieć Tor", substring = true).assertIsDisplayed()
        scrollTo("Cały ruch aplikacji idzie przez Twój serwer WireGuard")
        compose.onNodeWithText("Operator serwera widzi ten ruch", substring = true).assertIsDisplayed()
    }

    @Test
    fun aModeThatIsNotAvailableIsSaidSoAndCannotBeChosen() {
        val calls = mutableListOf<String>()
        show(ui(), calls)
        compose.onNodeWithText("Tor").assertIsNotEnabled()
        compose.onNodeWithText("WireGuard").assertIsNotEnabled()
        compose.onNodeWithText("Tor").performClick()
        assertEquals(emptyList(), calls)

        assertEquals(2, compose.onAllNodes(hasText("Niedostępne w tej wersji aplikacji.", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun anAvailableModeCallsSelect() {
        val calls = mutableListOf<String>()
        show(ui(tor = RouteAvailability.Available, wg = RouteAvailability.Available), calls)
        compose.onNodeWithText("Tor").assertIsEnabled().performClick()
        compose.onNodeWithText("WireGuard").performClick()
        assertEquals(listOf("select:Tor", "select:WireGuard"), calls)
    }

    @Test
    fun theModeInForceIsSelectedAndOffIsAlwaysOffered() {
        val calls = mutableListOf<String>()
        show(ui(mode = RouteMode.Tor, state = RouteState.Blocked(RouteBlock.Failed(RouteFailure.NotAvailable))), calls)
        compose.onNodeWithText("Tor").assertIsSelected()
        compose.onNodeWithText("Wyłączone").assertIsEnabled().performClick()
        assertEquals(listOf("select:Off"), calls)
    }

    @Test
    fun theStatusRowSaysWhatIsHappening() {
        show(ui())
        compose.onNodeWithText("Wyłączone. Nic nie jest kierowane.").assertIsDisplayed()
    }

    @Test
    fun aBlockedModeShowsItsReasonRetryAndDisable() {
        val calls = mutableListOf<String>()
        show(ui(mode = RouteMode.Tor, state = RouteState.Blocked(RouteBlock.Failed(RouteFailure.NotAvailable))), calls)
        scrollTo("Spróbuj ponownie")
        compose.onNodeWithText("Tor nie jest jeszcze dostępny w tej wersji aplikacji").assertIsDisplayed()
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        compose.onNodeWithText("Wyłącz").performClick()
        assertEquals(listOf("retry", "disable"), calls)
    }

    @Test
    fun aReadyModeCanBeDisabledAndNeverShowsRetry() {
        show(ui(mode = RouteMode.Tor, state = RouteState.Ready, tor = RouteAvailability.Available))
        scrollTo("Wyłącz", exact = true)
        compose.onNodeWithText("Tor: gotowy").assertIsDisplayed()
        compose.onNodeWithText("Wyłącz").assertIsDisplayed()
        compose.onNodeWithText("Spróbuj ponownie").assertDoesNotExist()
    }

    @Test
    fun checkingTheConnectionIsAPlaceholderThatNeverClaimsSuccess() {
        val calls = mutableListOf<String>()
        show(ui(), calls)
        scrollTo("Sprawdź połączenie")
        compose.onNodeWithText("Sprawdź połączenie").assertIsNotEnabled()
        compose.onNodeWithText("Najpierw wybierz tryb kierowania ruchu.").assertIsDisplayed()
    }

    @Test
    fun checkingWithAModeOnSaysItIsNotAvailableYet() {
        val calls = mutableListOf<String>()
        show(ui(mode = RouteMode.Tor, state = RouteState.Blocked(RouteBlock.Failed(RouteFailure.NotAvailable)), asked = true), calls)
        scrollTo("Sprawdź połączenie")
        compose.onNodeWithText("Sprawdź połączenie").assertIsEnabled().performClick()
        assertEquals(listOf("check"), calls)
        compose.onNodeWithText("Sprawdzanie połączenia nie jest jeszcze dostępne w tej wersji aplikacji.").assertIsDisplayed()
    }

    @Test
    fun theHonestNotesAreAllThere() {
        show(ui())
        for (note in listOf("hejto.pl korzysta z Cloudflare", "Adres wyjściowy Tora zmienia się", "Linki otwierane w przeglądarce telefonu", "operator serwera widzi cały ruch", "Poza kontrolą aplikacji")) {
            scrollTo(note)
            compose.onNode(hasText(note, substring = true)).assertIsDisplayed()
        }
    }
}
