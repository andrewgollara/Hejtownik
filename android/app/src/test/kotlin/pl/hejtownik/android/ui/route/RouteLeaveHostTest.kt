package pl.hejtownik.android.ui.route

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.route.FakeRoutePolicy
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.markdown.openExternalUrl
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class RouteLeaveHostTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose
    private val opened = mutableListOf<String>()
    private val shared = mutableListOf<String>()
    private val url = "https://example.org/film"

    private fun show(policy: RoutePolicy) {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) { opened += uri } }) {
                    RouteLeaveHost(policy) {
                        val handler = LocalUriHandler.current
                        val leave = LocalExternalLeave.current
                        Column {
                            Text("otwórz", modifier = Modifier.clickable { handler.openExternalUrl(url) })
                            Text("udostępnij", modifier = Modifier.clickable { leave.request(LeaveKind.Share) { shared += "post" } })
                        }
                    }
                }
            }
        }
    }

    private val tor = FakeRoutePolicy(RouteMode.Tor, RouteState.Ready)

    @Test
    fun inTorModeALinkAsksFirstAndOpensOnlyAfterOtworz() {
        show(tor)
        compose.onNodeWithText("otwórz").performClick()
        compose.onNodeWithText("Otworzy to przeglądarkę poza Torem; Twój adres IP będzie widoczny.").assertIsDisplayed()
        assertEquals(emptyList(), opened, "nothing has left the app yet")
        compose.onNodeWithText("Anuluj").performClick()
        compose.waitForIdle()
        assertEquals(emptyList(), opened)
        compose.onNodeWithText("Otworzy to przeglądarkę poza Torem; Twój adres IP będzie widoczny.").assertDoesNotExist()

        compose.onNodeWithText("otwórz").performClick()
        compose.onNodeWithText("Otwórz").performClick()
        compose.waitForIdle()
        assertEquals(listOf(url), opened)
    }

    @Test
    fun inTorModeTheShareSheetAsksToo() {
        show(tor)
        compose.onNodeWithText("udostępnij").performClick()
        compose.onNodeWithText("Udostępnianie otworzy inną aplikację poza Torem", substring = true).assertIsDisplayed()
        assertEquals(emptyList(), shared)
        compose.onNodeWithText("Udostępnij").performClick()
        compose.waitForIdle()
        assertEquals(listOf("post"), shared)
    }

    @Test
    fun withTorNotReadyTheQuestionIsStillAsked() {
        show(FakeRoutePolicy(RouteMode.Tor, RouteState.Blocked(pl.hejtownik.core.route.RouteBlock.Switching)))
        compose.onNodeWithText("otwórz").performClick()
        compose.onNodeWithText("Otworzy to przeglądarkę poza Torem", substring = true).assertIsDisplayed()
        assertEquals(emptyList(), opened)
    }

    private fun opensAtOnce(policy: RoutePolicy) {
        show(policy)
        compose.onNodeWithText("otwórz").performClick()
        compose.waitForIdle()
        assertEquals(listOf(url), opened, "${policy.mode}")
        compose.onNodeWithText("Otworzy to przeglądarkę poza Torem", substring = true).assertDoesNotExist()
    }

    @Test
    fun offOpensAtOnceAsBefore() = opensAtOnce(RoutePolicy.Off)

    @Test
    fun wireGuardOpensAtOnceAsBefore() = opensAtOnce(FakeRoutePolicy(RouteMode.WireGuard, RouteState.Ready))
}
